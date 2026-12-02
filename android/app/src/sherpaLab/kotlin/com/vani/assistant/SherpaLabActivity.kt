package com.vani.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import java.util.concurrent.atomic.AtomicBoolean

/** Opt-in foreground lab with explicit phone or headset routing and Android's installed offline TTS. */
class SherpaLabActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val calculator = CalculatorRouter()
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
    private var status by mutableStateOf("Tap to speak an English calculation.")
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
                        Text("Streaming calculator", style = MaterialTheme.typography.headlineLarge)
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
                            Text(if (busy) "Cancel" else "Speak a calculation")
                        }
                        if (transcript.isNotBlank()) Text(transcript)
                        if (answer.isNotBlank()) Text(answer, style = MaterialTheme.typography.headlineMedium)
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
        status = "Tap to speak an English calculation."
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
            status = "No complete calculation heard. Try again."
            return
        }
        transcript = result.text
        when (val calculated = calculator.answer(result.text)) {
            is ToolResult.Answer -> {
                answer = calculated.display
                status = if (speech.speak(calculated.spoken)) "Result" else "Result. Offline voice unavailable."
            }
            is ToolResult.Rejected -> status = calculated.reason
            ToolResult.ConfirmationRequired -> error("Calculator does not require confirmation.")
        }
    }

    private fun cancel() {
        operation?.set(false)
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
