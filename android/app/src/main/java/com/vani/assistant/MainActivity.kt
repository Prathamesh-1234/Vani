package com.vani.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.SpeechRecognizer
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val router = CalculatorRouter()
    private lateinit var recognizer: AndroidCommandRecognizer
    private lateinit var speech: OfflineSpeechOutput
    private var listening by mutableStateOf(false)
    private var spokenInput by mutableStateOf<String?>(null)
    private var voiceMessage by mutableStateOf<String?>(null)

    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoiceInput()
        else voiceMessage = getString(R.string.microphone_denied)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        recognizer = AndroidCommandRecognizer(this)
        speech = OfflineSpeechOutput(this)
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    CalculatorScreen(
                        calculate = router::answer,
                        openLocalTools = { startActivity(Intent(this, LocalToolsActivity::class.java)) },
                        openStreamingLab = if (BuildConfig.SHERPA_LAB) {
                            { startActivity(Intent().setClassName(this, "$packageName.SherpaLabActivity")) }
                        } else null,
                        listening = listening,
                        voiceMessage = voiceMessage,
                        spokenInput = spokenInput,
                        onVoiceInputConsumed = { spokenInput = null },
                        onMicrophoneClick = ::toggleVoiceInput,
                        onSpeak = { text ->
                            voiceMessage = if (speech.speak(text)) null else getString(R.string.offline_voice_unavailable)
                        },
                    )
                }
            }
        }
    }

    private fun toggleVoiceInput() {
        if (listening) {
            recognizer.stop()
            listening = false
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startVoiceInput()
        } else {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startVoiceInput() {
        speech.stop()
        voiceMessage = null
        listening = recognizer.listen(
            onTranscript = {
                listening = false
                spokenInput = it
            },
            onFailure = { error ->
                listening = false
                voiceMessage = getString(
                    when (error) {
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> R.string.offline_recognition_unavailable
                        else -> R.string.recognition_failed
                    },
                )
            },
        )
        if (!listening) voiceMessage = getString(R.string.offline_recognition_unavailable)
    }

    override fun onStop() {
        recognizer.stop()
        speech.stop()
        listening = false
        super.onStop()
    }

    override fun onDestroy() {
        speech.close()
        super.onDestroy()
    }
}

@Composable
private fun CalculatorScreen(
    calculate: (String) -> ToolResult,
    openLocalTools: () -> Unit,
    openStreamingLab: (() -> Unit)?,
    listening: Boolean,
    voiceMessage: String?,
    spokenInput: String?,
    onVoiceInputConsumed: () -> Unit,
    onMicrophoneClick: () -> Unit,
    onSpeak: (String) -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var isError by rememberSaveable { mutableStateOf(false) }
    fun submit(readAloud: Boolean = false) {
        when (val result = calculate(input)) {
            is ToolResult.Answer -> {
                message = result.display
                if (readAloud) onSpeak(result.spoken)
                isError = false
            }
            is ToolResult.Rejected -> {
                message = result.reason
                isError = true
            }
            ToolResult.ConfirmationRequired -> Unit
        }
    }

    LaunchedEffect(spokenInput) {
        if (spokenInput != null) {
            input = spokenInput
            submit(readAloud = true)
            onVoiceInputConsumed()
        }
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    message = ""
                    isError = false
                },
                label = { Text(stringResource(R.string.calculation)) },
                placeholder = { Text(stringResource(R.string.calculation_example)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                isError = isError,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
            )
            Button(onClick = { submit() }, enabled = input.isNotBlank() && !listening) {
                Text(stringResource(R.string.calculate))
            }
            Button(onClick = onMicrophoneClick) {
                Text(stringResource(if (listening) R.string.stop_listening else R.string.speak_calculation))
            }
            Button(onClick = openLocalTools) {
                Text("Android tools")
            }
            if (openStreamingLab != null) {
                Button(onClick = openStreamingLab) {
                    Text("Streaming calculator")
                }
            }
            if (voiceMessage != null) Text(voiceMessage)
            if (message.isNotEmpty()) {
                Text(
                    text = message,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    style = if (isError) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.headlineMedium,
                )
            }
        }
    }
}
