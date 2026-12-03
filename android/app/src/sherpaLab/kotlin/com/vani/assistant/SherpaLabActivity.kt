package com.vani.assistant

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
    private val worker = Executors.newSingleThreadExecutor()
    private val router = InformationRouter()
    private val tools = AndroidToolCoordinator()
    private val androidTools by lazy { AndroidActionExecutor(this) }
    private var proposed by mutableStateOf<ActionOffer?>(null)
    private var responseJob: Job? = null
    private var answerWatchdog: Job? = null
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
    private var recognizer: SherpaStreamingRecognizer? = null
    private var operation: AtomicBoolean? = null
    private var busy by mutableStateOf(false)
    private var status by mutableStateOf("Tap to ask a question through the selected microphone.")
    private var transcript by mutableStateOf("")
    private var answer by mutableStateOf("")
    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) record()
        else status = "Microphone permission is needed for a spoken calculation."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text("Headset assistant", style = MaterialTheme.typography.headlineLarge)
                        Text(status)
                        Text(
                            when (val route = routeState) {
                                is RouteState.Active -> "Headset: ${route.route.label}"
                                is RouteState.Selecting -> "Connecting: ${route.route.label}"
                                RouteState.PhoneFallbackRequired -> "Headset unavailable. Choose an input."
                                RouteState.Idle -> "Input: phone microphone"
                            },
                        )
                        headsets.forEach { headset ->
                            Button(onClick = { selectHeadset(headset.id) }, enabled = !busy) {
                                Text("Use ${headset.label}")
                            }
                        }
                        if (routeState != RouteState.Idle) {
                            Button(onClick = ::usePhone, enabled = !busy) {
                                Text("Use phone microphone")
                            }
                        }
                        Button(
                            onClick = ::startOrCancel,
                            enabled = busy || (routeState !is RouteState.Selecting &&
                                routeState != RouteState.PhoneFallbackRequired),
                        ) {
                            Text(if (busy) "Cancel" else "Ask by voice")
                        }
                        searchQuery?.let { query ->
                            Button(onClick = {
                                try {
                                    startActivity(webSearchIntent(query))
                                } catch (_: ActivityNotFoundException) {
                                    status = "No browser available."
                                }
                            }) { Text("Search in browser") }
                        }
                        if (transcript.isNotBlank()) Text(transcript)
                        if (answer.isNotBlank()) Text(answer, style = MaterialTheme.typography.headlineMedium)
                        ToolReview(proposed, ::clearProposal, ::confirmTool)
                    }
                }
            }
        }
    }

    private fun refreshHeadsets() {
        headsets = routes.available().filter { it.isHeadset }
    }

    private fun selectHeadset(id: Int) {
        cancel()
        routeController.selectHeadset(id)
        routeController.routeChanged(routes.currentRouteId)
    }

    private fun usePhone() {
        cancel()
        routeController.stop()
        status = "Tap to ask a question through the selected microphone."
    }

    private fun onRouteStateChanged(state: RouteState) {
        routeState = state
        main.removeCallbacks(routeTimeout)
        when (state) {
            is RouteState.Selecting -> main.postDelayed(routeTimeout, 15_000)
            RouteState.PhoneFallbackRequired -> {
                cancel()
                status = "The headset route was lost or could not connect."
            }
            else -> Unit
        }
    }

    private fun startOrCancel() {
        if (busy) {
            cancel()
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            record()
        } else {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun record() {
        if (busy || routes.isInCall) return
        val route = routeState
        val inputId = when (route) {
            is RouteState.Active -> routes.headsetInputId(route.route.id)
            RouteState.Idle -> routes.phoneInputId()
            else -> return
        }
        if (inputId == null) {
            routeController.routeLost()
            status = "The selected microphone is unavailable."
            return
        }
        speech.stop()
        transcript = ""
        searchQuery = null
        answer = ""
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
                status = if (headset) "Listening through the headset." else "Listening on the phone microphone."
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
            is InformationRequest.Live -> {
                status = "This question needs current sources."
                searchQuery = request.query
            }
            is InformationRequest.UseAndroid -> showProposal(listOf(request.call))
            is InformationRequest.Explain -> answerOnDevice(request.question)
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
        status = LocalAnswerStage.Waiting.label
        responseJob = lifecycleScope.launch {
            try {
                val result = app.questions.answer(model, question, history, onStage = { stage ->
                    withContext(Dispatchers.Main.immediate) {
                        if (version == responseVersion) status = stage.label
                    }
                }) { chunk ->
                    withContext(Dispatchers.Main.immediate) {
                        if (version == responseVersion) {
                            status = ""
                            answer = chunk
                            spokenReply?.update(chunk)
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
                    busy = false
                }
            }
        }
        answerWatchdog = lifecycleScope.launch {
            delay(LOCAL_ANSWER_TIMEOUT_MS)
            if (version == responseVersion && busy) {
                cancel()
                status = "The local model timed out."
                searchQuery = question
            }
        }
    }

    private fun present(result: String) {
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
                if (version == responseVersion) status = result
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

    private fun cancel() {
        clearProposal()
        operation?.set(false)
        if (responseJob?.isActive == true) {
            answerWatchdog?.cancel()
            responseVersion++
            responseJob?.cancel()
            responseJob = null
            busy = false
            answer = ""
            status = "Canceled."
        }
        speech.stop()
    }

    override fun onStop() {
        cancel()
        routeController.stop()
        super.onStop()
    }

    override fun onDestroy() {
        main.removeCallbacks(routeTimeout)
        routes.close()
        speech.close()
        worker.execute { recognizer?.close() }
        worker.shutdown()
        super.onDestroy()
    }
}
