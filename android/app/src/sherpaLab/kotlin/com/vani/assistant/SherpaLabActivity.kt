package com.vani.assistant

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** Opt-in foreground lab with explicit phone or headset routing and Android's installed offline TTS. */
class SherpaLabActivity : ComponentActivity() {
    private val power get() = (application as VaniApplication).power
    private var powerObserver: AutoCloseable? = null
    private var waitingForMicrophone = false
    private val worker = Executors.newSingleThreadExecutor()
    private val connected by lazy { ConnectedSession(this) }
    private val connectedApps get() = (application as VaniApplication).connectedApps
    private val router = InformationRouter()
    private val tools = AndroidToolCoordinator()
    private val androidTools by lazy { AndroidActionExecutor(this) }
    private var proposed by mutableStateOf<ActionOffer?>(null)
    private var responseJob: Job? = null
    private var answerWatchdog: Job? = null
    private var answerStage by mutableStateOf<LocalAnswerStage?>(null)
    private var lastAnswerProgress = 0L
    private var responseVersion = 0L
    private var history = emptyList<AnswerTurn>()
    private var searchQuery by mutableStateOf<String?>(null)
    private lateinit var speech: OfflineSpeechOutput
    private lateinit var routes: AndroidCommunicationRoutes
    private lateinit var routeController: RouteController
    private val main = Handler(Looper.getMainLooper())
    private val routeTimeout = Runnable { routeController.selectionTimedOut() }
    private var headsets by mutableStateOf<List<CommunicationRoute>>(emptyList())
    private var routeState by mutableStateOf<RouteState>(RouteState.Idle)
    private var wiredInputs by mutableStateOf<List<Pair<Int, String>>>(emptyList())
    private var wiredInput by mutableStateOf<Pair<Int, String>?>(null)
    private var preferredHeadset by mutableStateOf<CommunicationRoute?>(null)
    private var recordWhenRouted = false
    private var recognizer: SherpaStreamingRecognizer? = null
    private var operation: AtomicBoolean? = null
    private var busy by mutableStateOf(false)
    private var status by mutableStateOf("Tap to ask a question through the selected microphone.")
    private var transcript by mutableStateOf("")
    private var answer by mutableStateOf("")
    private var memoryAnswer by mutableStateOf(false)
    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        val requested = waitingForMicrophone
        waitingForMicrophone = false
        if (requested && power.enabled) {
            if (it) requestRecording()
            else status = "Microphone access is needed for voice questions."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        waitingForMicrophone = savedInstanceState?.getBoolean("microphoneRequested") == true && power.enabled
        speech = OfflineSpeechOutput(this, communicationAudio = true)
        routes = AndroidCommunicationRoutes(
            this,
            onChanged = { routeController.routeChanged(it) },
            onDevicesChanged = ::refreshHeadsets,
            onCallMode = {
                cancel()
                routeController.routeLost()
                status = "Recording and playback stopped for the call."
            },
        )
        routeController = RouteController(routes, ::onRouteStateChanged)
        refreshHeadsets()
        val savedHeadsetId = savedInstanceState?.getInt("headsetId", -1)
        preferredHeadset = headsets.firstOrNull { it.id == savedHeadsetId }
        wiredInput = wiredInputs.firstOrNull { it.first == savedInstanceState?.getInt("wiredInput", -1) }
        powerObserver = power.observe { enabled ->
            if (!enabled) {
                waitingForMicrophone = false
                cancel()
                operation = null
                busy = false
                routeController.stop()
                transcript = ""
                answer = ""
                memoryAnswer = false
                history = emptyList()
                searchQuery = null
                status = "Tap to ask a question through the selected microphone."
            }
        }
        enableEdgeToEdge()
        setContent {
            VaniTheme {
                SideEffect {
                    if (memoryAnswer) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().fillMaxSize()) {
                        VaniHeader("Headset", "Hands-free questions", power, onBack = ::finish)
                        if (!power.enabled) {
                            PausedVani(power, Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
                            return@Column
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            VaniNotice(status)
                            if (answerStage == null) Button(
                                onClick = ::startOrCancel,
                                enabled = routeState !is RouteState.Selecting,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                VaniActionLabel(
                                    if (busy) R.drawable.ic_symbol_stop_circle else R.drawable.ic_symbol_mic,
                                    if (busy) "Cancel" else "Ask by voice",
                                )
                            }
                            VaniSection {
                                VaniSectionTitle("Microphone")
                                Text(when (val route = routeState) {
                                    is RouteState.Active -> "Headset: ${route.route.label}"
                                    is RouteState.Selecting -> "Connecting: ${route.route.label}"
                                    RouteState.PhoneFallbackRequired -> "Headset unavailable. Try again or select the phone microphone."
                                    RouteState.Idle -> preferredHeadset?.let { "Headset: ${it.label}" } ?: wiredInput?.second ?: "Phone microphone"
                                })
                                if (headsets.isEmpty() && wiredInputs.isEmpty()) Text("Plug in a wired microphone or connect a Bluetooth headset.")
                                wiredInputs.forEach { input ->
                                    OutlinedButton(onClick = {
                                        usePhone()
                                        wiredInput = input
                                    }, enabled = !busy && routeState !is RouteState.Selecting) {
                                        VaniActionLabel(R.drawable.ic_symbol_mic, "Use wired microphone · ${input.second}")
                                    }
                                }
                                headsets.forEach { headset ->
                                    OutlinedButton(
                                        onClick = { selectHeadset(headset.id) },
                                        enabled = !busy && routeState !is RouteState.Selecting,
                                    ) { VaniActionLabel(R.drawable.ic_symbol_bluetooth, "Use ${headset.label}") }
                                }
                                if (wiredInput != null || preferredHeadset != null || routeState != RouteState.Idle) {
                                    OutlinedButton(onClick = ::usePhone, enabled = !busy && routeState !is RouteState.Selecting) {
                                        VaniActionLabel(R.drawable.ic_symbol_phone_android, "Use phone microphone")
                                    }
                                }
                            }
                            ConnectedPanel(connected, connectedApps, ::present, openSettings = {
                                startActivity(android.content.Intent(this@SherpaLabActivity, MainActivity::class.java)
                                    .putExtra("connectedSetup", true))
                            })
                            searchQuery?.takeIf { connectedApps.isAllowed(ConnectedApp.Browser) }?.let { query ->
                                Button(onClick = {
                                    openApprovedApp(ConnectedApp.Browser, handoffUrl(AppHandoff(ConnectedApp.Browser, query)))
                                        ?.let { status = it }
                                }) { Text("Search in browser") }
                            }
                            if (transcript.isNotBlank()) VaniSection {
                                VaniSectionTitle("You said")
                                Text(transcript)
                                if (!busy && !memoryAnswer) OutlinedButton(onClick = {
                                    LocalToolsActivity.reviewConversation(this@SherpaLabActivity, transcript, answer)
                                }) { Text(if (answer.isBlank()) "Save voice input" else "Save conversation") }
                            }
                            answerStage?.let { stage ->
                                AnswerProgressPanel(stage, draft = answer, onStop = {
                                    cancel(keepDraft = true)
                                })
                            }
                            if (answer.isNotBlank()) VaniSection {
                                VaniSectionTitle(if (memoryAnswer) "Saved memories" else "Answer")
                                Text(answer, style = MaterialTheme.typography.bodyLarge)
                            }
                            ToolReview(proposed, ::clearProposal, ::confirmTool, onPause = { power.setEnabled(false) })
                        }
                    }
                }
            }
        }
    }

    private fun refreshHeadsets() {
        wiredInputs = routes.wiredInputs()
        if (wiredInput != null && wiredInput !in wiredInputs) {
            cancel()
            status = "Wired microphone disconnected. Select a microphone to continue."
        }
        headsets = routes.available().filter { it.isHeadset }
    }

    private fun selectHeadset(id: Int) {
        if (!power.enabled) return
        cancel()
        routeController.stop()
        wiredInput = null
        preferredHeadset = headsets.firstOrNull { it.id == id }
        status = if (preferredHeadset == null) "The selected headset is unavailable."
            else "Tap Ask by voice to connect the headset microphone."
    }

    private fun usePhone() {
        cancel()
        wiredInput = null
        preferredHeadset = null
        routeController.stop()
        status = "Tap to ask a question through the selected microphone."
    }

    private fun onRouteStateChanged(state: RouteState) {
        routeState = state
        main.removeCallbacks(routeTimeout)
        when (state) {
            is RouteState.Selecting -> {
                status = "Connecting the headset microphone."
                main.postDelayed(routeTimeout, 15_000)
            }
            is RouteState.Active -> {
                if (recordWhenRouted) {
                    recordWhenRouted = false
                    record()
                }
            }
            RouteState.PhoneFallbackRequired -> {
                cancel()
                status = "The headset route was lost or could not connect."
            }
            else -> Unit
        }
    }

    private fun startOrCancel() {
        if (!power.enabled || waitingForMicrophone) return
        if (busy) {
            cancel()
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            requestRecording()
        } else {
            waitingForMicrophone = true
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun requestRecording() {
        if (!power.enabled || busy || routes.isInCall || recordWhenRouted) return
        val headset = preferredHeadset
        if (headset == null || (routeState is RouteState.Active && routes.currentRouteId == headset.id)) {
            record()
            return
        }
        recordWhenRouted = true
        routeController.selectHeadset(headset.id)
        routeController.routeChanged(routes.currentRouteId)
    }

    private fun record() {
        if (!power.enabled || busy || routes.isInCall) return
        val route = routeState
        val inputId = when (route) {
            is RouteState.Active -> routes.headsetInputId(route.route.id)
            RouteState.Idle -> if (wiredInput == null) routes.phoneInputId()
                else routes.wiredInputs().firstOrNull { it == wiredInput }?.first
            else -> return
        }
        if (inputId == null) {
            routeController.routeLost()
            status = "The selected microphone is unavailable."
            return
        }
        connected.clear()
        speech.stop()
        transcript = ""
        searchQuery = null
        answer = ""
        memoryAnswer = false
        status = "Preparing offline recognition."
        busy = true
        val request = AtomicBoolean(true)
        operation = request
        worker.execute {
            val result = runCatching { decode(request, inputId, route is RouteState.Active) }
            runOnUiThread {
                if (isDestroyed || operation !== request) return@runOnUiThread
                operation = null
                busy = false
                if (!request.get()) {
                    if (route == routeState && !routes.isInCall) status = "Canceled."
                    return@runOnUiThread
                }
                if (route != routeState || routes.isInCall) return@runOnUiThread
                if (route is RouteState.Active && routes.currentRouteId != route.route.id) {
                    routeController.routeLost()
                    return@runOnUiThread
                }
                result.fold(::showResult) { status = "Offline capture failed. Check microphone access and try again." }
            }
        }
    }

    private fun decode(request: AtomicBoolean, inputId: Int, headset: Boolean): Transcript? {
        val engine = recognizer ?: SherpaStreamingRecognizer(
            assets,
            encoder = "zipformer/encoder-epoch-99-avg-1-chunk-16-left-128.int8.onnx",
            decoder = "zipformer/decoder-epoch-99-avg-1-chunk-16-left-128.onnx",
            joiner = "zipformer/joiner-epoch-99-avg-1-chunk-16-left-128.int8.onnx",
            tokens = "zipformer/tokens.txt",
            languageTag = "en",
        ).also { recognizer = it }
        if (!request.get()) return null
        runOnUiThread {
            if (operation === request && request.get()) {
                status = if (wiredInput != null) "Listening through the wired microphone." else if (headset) "Listening through the headset." else "Listening on the phone microphone."
            }
        }
        val deadline = SystemClock.elapsedRealtime() + 12_000
        return RecordedCommand(engine).decode(
            openInput = { AndroidPcmInput(applicationContext, inputId) },
            isActive = { request.get() && SystemClock.elapsedRealtime() < deadline },
        )
    }

    private fun showResult(result: Transcript?) {
        if (result == null || result.text.isBlank()) {
            status = "No complete question heard. Try again."
            return
        }
        transcript = result.text
        when (val request = router.route(result.text)) {
            is InformationRequest.Direct -> present(request.text)
            is InformationRequest.Weather, is InformationRequest.OpenApp,
            is InformationRequest.Live -> connected.show(request)
            is InformationRequest.Workflow -> showProposal(request.calls)
            is InformationRequest.UseAndroid -> showProposal(listOf(request.call))
            is InformationRequest.FindInstalledApp -> {
                startActivity(android.content.Intent(this, InstalledAppsActivity::class.java)
                    .putExtra(InstalledAppsActivity.EXTRA_NAME, request.name))
            }
            is InformationRequest.Recall -> recall(request)
            is InformationRequest.Explain -> answerOnDevice(request.question)
        }
    }

    private fun recall(request: InformationRequest.Recall) {
        if (!androidTools.unlocked) {
            status = "Unlock the phone to read saved memories."
            return
        }
        val version = ++responseVersion
        busy = true
        status = ""
        responseJob = lifecycleScope.launch {
            try {
                val matches = withContext(Dispatchers.IO) {
                    recalledMemories(
                        MemoryRepository.create(applicationContext).recent(),
                        request.topic, personal = request.fallbackQuestion != null,
                    )
                }
                if (version == responseVersion && power.enabled && androidTools.unlocked && !routes.isInCall) {
                    val fallback = request.fallbackQuestion
                    if (matches.isEmpty() && fallback != null) {
                        answerOnDevice(fallback)
                    } else {
                        memoryAnswer = matches.isNotEmpty()
                        present(formatMemories(matches))
                    }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                if (version == responseVersion) status = "Saved memories could not be read."
            } finally {
                if (version == responseVersion) {
                    responseJob = null
                    busy = false
                }
            }
        }
    }

    private fun answerOnDevice(question: String) {
        val app = application as VaniApplication
        val model = app.modelFiles.installed()
        if (model == null) {
            status = "Set up an offline model on Vani’s main screen to ask general questions."
            return
        }
        val route = routeState
        val version = ++responseVersion
        val spokenReply = if (androidToolsFor(question).isEmpty()) EarlySpokenReply { text ->
            version == responseVersion && route == routeState && !routes.isInCall &&
                (route !is RouteState.Active || routes.currentRouteId == route.route.id) &&
                speech.enqueue(text)
        } else null
        busy = true
        status = ""
        answerStage = LocalAnswerStage.Waiting
        lastAnswerProgress = SystemClock.elapsedRealtime()
        responseJob = lifecycleScope.launch {
            try {
                val result = app.questions.answer(model, question, history, onStage = { stage ->
                    withContext(Dispatchers.Main.immediate) {
                        if (version == responseVersion && answerStage != stage) {
                            answerStage = stage
                            lastAnswerProgress = SystemClock.elapsedRealtime()
                        }
                    }
                }) { chunk ->
                    withContext(Dispatchers.Main.immediate) {
                        if (version == responseVersion && answer != chunk) {
                            answer = chunk
                            spokenReply?.update(chunk)
                            lastAnswerProgress = SystemClock.elapsedRealtime()
                        }
                    }
                }
                if (version == responseVersion && route == routeState && !routes.isInCall) {
                    if (result.calls.isNotEmpty()) {
                        speech.stop()
                        showProposal(result.calls)
                    } else if (result.text.isBlank()) {
                        status = "The local model returned no answer."
                    } else {
                        history = recentAnswerContext(history + AnswerTurn(question, result.text))
                        if (spokenReply == null) {
                            present(result.text)
                        } else {
                            answer = result.text
                            if (route is RouteState.Active && routes.currentRouteId != route.route.id) {
                                routeController.routeLost()
                            } else {
                                status = if (spokenReply.finish(result.text)) "Answer" else "Answer. Offline voice unavailable."
                            }
                        }
                    }
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                if (version == responseVersion) {
                    speech.stop()
                    status = "The offline model could not answer."
                }
            } catch (_: LinkageError) {
                if (version == responseVersion) {
                    speech.stop()
                    status = "The offline model runtime is unavailable on this phone."
                }
            } finally {
                if (version == responseVersion) {
                    answerWatchdog?.cancel()
                    responseJob = null
                    answerStage = null
                    busy = false
                }
            }
        }
        answerWatchdog = lifecycleScope.launch {
            awaitLocalAnswerStall { lastAnswerProgress }
            if (version == responseVersion && busy) {
                cancel(keepDraft = true, timedOut = true)
                searchQuery = question
            }
        }
    }

    private fun present(result: String) {
        if (!power.enabled) return
        answer = result
        if (routeState is RouteState.Active && routes.currentRouteId != (routeState as RouteState.Active).route.id) {
            routeController.routeLost()
            return
        }
        status = if (speech.speak(result)) "Answer" else "Answer. Offline voice unavailable."
    }

    private fun showProposal(calls: List<ModelToolCall>) {
        answer = ""
        searchQuery = null
        proposed = tools.propose(calls)
        status = if (proposed == null) "I couldn't verify that action. Ask for one specific action." else ""
    }

    private fun clearProposal() {
        tools.clear()
        proposed = null
    }

    private fun confirmTool(offer: ActionOffer) {
        if (!power.enabled) return clearProposal()
        val action = tools.confirm(offer, androidTools.unlocked)
        proposed = null
        if (action == null) {
            status = "Open the unlocked app and ask again."
            return
        }
        busy = true
        val version = ++responseVersion
        responseJob = lifecycleScope.launch {
            try {
                val result = androidTools.execute(action)
                if (version == responseVersion) {
                    status = result
                    if (action is AndroidAction.Note && power.enabled && androidTools.unlocked) proposed = tools.nextAfterSave()
                }
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                if (version == responseVersion) status = "The Android action failed."
            } finally {
                if (version == responseVersion) {
                    answerWatchdog?.cancel()
                    responseJob = null
                    busy = false
                }
            }
        }
    }

    private fun cancel(keepDraft: Boolean = false, timedOut: Boolean = false, background: Boolean = false) {
        recordWhenRouted = false
        if (background) connected.stopForBackground() else connected.clear()
        clearProposal()
        operation?.set(false)
        if (responseJob?.isActive == true) {
            answerWatchdog?.cancel()
            responseVersion++
            responseJob?.cancel()
            responseJob = null
            busy = false
            val wasAnswering = answerStage != null
            val hasPartial = wasAnswering && keepDraft && answer.isNotBlank()
            answerStage = null
            if (!hasPartial) answer = ""
            status = when {
                timedOut && hasPartial -> "Answer timed out. Partial answer below. Ask by voice to retry."
                timedOut -> "No answer yet. Ask by voice to retry or search in your browser."
                hasPartial -> "Answer stopped. Partial answer below."
                wasAnswering -> "Answer stopped. Ask by voice to try again."
                else -> "Canceled."
            }
        }
        speech.stop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("microphoneRequested", waitingForMicrophone)
        wiredInput?.let { outState.putInt("wiredInput", it.first) }
        preferredHeadset?.let { outState.putInt("headsetId", it.id) }
    }

    override fun onStop() {
        cancel(background = true)
        routeController.stop()
        super.onStop()
    }

    override fun onDestroy() {
        powerObserver?.close()
        main.removeCallbacks(routeTimeout)
        routes.close()
        speech.close()
        worker.execute { recognizer?.close() }
        worker.shutdown()
        super.onDestroy()
    }
}
