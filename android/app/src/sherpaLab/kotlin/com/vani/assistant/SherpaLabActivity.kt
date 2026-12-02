package com.vani.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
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

/** Opt-in foreground lab using the phone microphone and Android's installed offline TTS. */
class SherpaLabActivity : ComponentActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val calculator = CalculatorRouter()
    private lateinit var speech: OfflineSpeechOutput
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
        speech = OfflineSpeechOutput(this)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.safeDrawingPadding().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text("Streaming calculator", style = MaterialTheme.typography.headlineLarge)
                        Text(status)
                        Button(onClick = ::startOrCancel) {
                            Text(if (busy) "Cancel" else "Speak a calculation")
                        }
                        if (transcript.isNotBlank()) Text(transcript)
                        if (answer.isNotBlank()) Text(answer, style = MaterialTheme.typography.headlineMedium)
                    }
                }
            }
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
        if (busy) return
        speech.stop()
        transcript = ""
        answer = ""
        status = "Preparing offline recognition."
        busy = true
        val request = AtomicBoolean(true)
        operation = request
        worker.execute {
            val result = runCatching { decode(request) }
            runOnUiThread {
                if (isDestroyed || operation !== request) return@runOnUiThread
                operation = null
                busy = false
                if (!request.get()) {
                    status = "Canceled."
                    return@runOnUiThread
                }
                result.fold(::showResult) { status = "Offline capture failed. Check microphone access and try again." }
            }
        }
    }

    private fun decode(request: AtomicBoolean): Transcript? {
        val engine = recognizer ?: SherpaStreamingRecognizer(
            assets,
            encoder = "zipformer/encoder-epoch-99-avg-1-chunk-16-left-128.int8.onnx",
            decoder = "zipformer/decoder-epoch-99-avg-1-chunk-16-left-128.onnx",
            joiner = "zipformer/joiner-epoch-99-avg-1-chunk-16-left-128.int8.onnx",
            tokens = "zipformer/tokens.txt",
            languageTag = "en",
        ).also { recognizer = it }
        if (!request.get()) return null
        val mic = getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_INPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
            ?: error("No built-in microphone.")
        runOnUiThread {
            if (operation === request && request.get()) status = "Listening on the phone microphone."
        }
        val deadline = SystemClock.elapsedRealtime() + 12_000
        return RecordedCommand(engine).decode(
            openInput = { AndroidPcmInput(applicationContext, mic.id) },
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
        super.onStop()
    }

    override fun onDestroy() {
        speech.close()
        worker.execute { recognizer?.close() }
        worker.shutdown()
        super.onDestroy()
    }
}
