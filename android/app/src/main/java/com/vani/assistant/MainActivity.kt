package com.vani.assistant

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    private val router = InformationRouter()
    private val tools = AndroidToolCoordinator()
    private val androidTools by lazy { AndroidActionExecutor(this) }
    private var proposed by mutableStateOf<ActionOffer?>(null)
    private lateinit var recognizer: AndroidCommandRecognizer
    private lateinit var speech: OfflineSpeechOutput
    private lateinit var models: LocalModelFiles
    private lateinit var engine: LiteRtQuestionEngine
    private var installed by mutableStateOf<LocalModel?>(null)
    private var listening by mutableStateOf(false)
    private var busy by mutableStateOf(false)
    private var progress by mutableStateOf<Int?>(null)
    private var input by mutableStateOf("")
    private var status by mutableStateOf("")
    private var answer by mutableStateOf("")
    private var answerSource by mutableStateOf("")
    private var searchQuery by mutableStateOf<String?>(null)
    private var pendingQuestion: String? = null
    private var task: Job? = null
    private var answerWatchdog: Job? = null
    private var workId = 0L
    private var history = emptyList<AnswerTurn>()

    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoiceInput()
        else status = getString(R.string.microphone_denied)
    }
    private val modelPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) installModel { progressCallback -> models.importGemma(uri, progressCallback) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        recognizer = AndroidCommandRecognizer(this)
        speech = OfflineSpeechOutput(this)
        val vani = application as VaniApplication
        models = vani.modelFiles
        engine = vani.questions
        installed = models.installed()
        enableEdgeToEdge()
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    QuestionScreen()
                    ToolReview(proposed, ::clearProposal, ::confirmTool)
                }
            }
        }
    }

    @Composable
    private fun QuestionScreen() {
        val canAsk = !busy && !listening && input.isNotBlank()
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(getString(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(1_000); clearProposal() },
                    label = { Text("Ask Vani") },
                    placeholder = { Text("How do solar panels work?") },
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (canAsk) ask() }),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { ask() }, enabled = canAsk) { Text("Ask") }
                    Button(onClick = ::toggleVoiceInput, enabled = !busy) {
                        Text(if (listening) "Stop listening" else "Speak")
                    }
                    if (busy) TextButton(onClick = ::cancelWork) { Text("Cancel") }
                }
                if (status.isNotBlank()) {
                    Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                progress?.let { percent ->
                    LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                }
                if (answer.isNotBlank()) {
                    if (answerSource.isNotBlank()) Text(answerSource, style = MaterialTheme.typography.labelMedium)
                    Text(answer, modifier = Modifier.testTag("local-answer"), style = MaterialTheme.typography.bodyLarge)
                    if (!busy) TextButton(onClick = { speak(answer) }) { Text("Read aloud") }
                }
                searchQuery?.let { query ->
                    Button(onClick = { openSearch(query) }, enabled = !busy) { Text("Search in browser") }
                }
                if (!busy && !listening) {
                    Text(installed?.let { "Offline model · ${it.label}" } ?: "Set up offline answers")
                    if (!models.isInstalled(LocalModel.GEMMA_4)) {
                        Button(onClick = {
                            installModel(verifyReplacement = true) { callback -> models.download(LocalModel.GEMMA_4, callback) }
                        }) {
                            Text("Download Gemma 4 E2B (2.59 GB)")
                        }
                    } else if (installed != LocalModel.GEMMA_4) {
                        Button(onClick = { installModel(verifyReplacement = true) }) { Text("Verify Gemma 4 and switch") }
                    }
                    if (installed == null) {
                        TextButton(onClick = { modelPicker.launch(arrayOf("*/*")) }) { Text("Import Gemma 3 1B model") }
                        TextButton(onClick = ::openGemmaPage) { Text("Get the smaller Gemma model") }
                    }
                }
                if (history.isNotEmpty() && !busy && !listening) {
                    TextButton(onClick = ::newConversation) { Text("New conversation") }
                }
                TextButton(onClick = { startActivity(Intent(this@MainActivity, LocalToolsActivity::class.java)) }) {
                    Text("Android tools")
                }
                if (BuildConfig.SHERPA_LAB) {
                    TextButton(onClick = { startActivity(Intent().setClassName(this@MainActivity, "$packageName.SherpaLabActivity")) }) {
                        Text("Headset test lab")
                    }
                }
            }
        }
    }

    private fun ask(readAloud: Boolean = false) {
        if (busy || listening || input.isBlank()) return
        clearProposal()
        speech.stop()
        status = ""
        answer = ""
        answerSource = ""
        searchQuery = null
        pendingQuestion = null
        when (val route = router.route(input)) {
            is InformationRequest.Direct -> {
                answer = route.text
                answerSource = "Local tool"
                if (readAloud) speak(answer)
            }
            is InformationRequest.Live -> {
                status = "This question needs current sources."
                searchQuery = route.query
            }
            is InformationRequest.UseAndroid -> showProposal(listOf(route.call))
            is InformationRequest.Explain -> {
                val model = installed
                if (model == null) {
                    pendingQuestion = route.question
                    searchQuery = route.question
                    status = "Set up an offline model to answer this question."
                } else {
                    generate(model, route.question, readAloud)
                }
            }
        }
    }

    private fun generate(model: LocalModel, question: String, readAloud: Boolean) {
        status = LocalAnswerStage.Waiting.label
        searchQuery = question
        answerSource = model.label + " · On device"
        launchWork("Could not run this model on the phone.") { id ->
            val result = engine.answer(model, question, history, onStage = { stage ->
                withContext(Dispatchers.Main.immediate) {
                    if (id == workId) status = stage.label
                }
            }) { draft ->
                withContext(Dispatchers.Main.immediate) {
                    if (id == workId) {
                        status = ""
                        answer = draft
                    }
                }
            }
            if (id == workId) {
                if (result.calls.isNotEmpty()) {
                    showProposal(result.calls)
                } else {
                    answer = result.text
                    if (result.text.isBlank()) {
                        status = "The local model returned no answer."
                    } else {
                        history = recentAnswerContext(history + AnswerTurn(question, result.text))
                        if (readAloud) speak(result.text)
                    }
                }
            }
        }
        val id = workId
        answerWatchdog = lifecycleScope.launch {
            delay(LOCAL_ANSWER_TIMEOUT_MS)
            if (id == workId && busy) {
                cancelWork()
                status = "The local model timed out. Try again or search in the browser."
            }
        }
    }

    private fun showProposal(calls: List<ModelToolCall>) {
        answer = ""
        answerSource = ""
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
        launchWork("The Android action failed.") { id ->
            val result = androidTools.execute(action)
            if (id == workId) status = result
        }
    }

    private fun installModel(verifyReplacement: Boolean = false, action: (suspend ((Int) -> Unit) -> Unit)? = null) {
        if (busy) return
        status = "Installing the offline model."
        progress = if (action != null) 0 else null
        launchWork("Could not install the model. Check the file or connection and try again.") { id ->
            action?.invoke { percent ->
                runOnUiThread { if (id == workId && busy) progress = percent }
            }
            if (verifyReplacement) {
                progress = null
                status = "Checking that Gemma 4 can answer on this phone."
                val trial = withTimeoutOrNull(LOCAL_ANSWER_TIMEOUT_MS) {
                    engine.answer(LocalModel.GEMMA_4, "What is the capital of Japan? Reply with only the city name.", emptyList()) {}
                }
                if (trial?.text?.trim()?.trimEnd('.')?.equals("Tokyo", ignoreCase = true) != true || trial.calls.isNotEmpty()) {
                    status = "Gemma 4 did not pass the answer check. Try again from Offline model."
                    return@launchWork
                }
                models.removePreviousModels()
            }
            if (id == workId) {
                val previous = installed
                installed = models.installed()
                if (previous != installed) history = emptyList()
                status = "${installed?.label ?: "Model"} ready. Tap Ask to continue."
                if (pendingQuestion != null) input = pendingQuestion.orEmpty()
            }
        }
    }

    private fun launchWork(failureMessage: String, action: suspend (Long) -> Unit) {
        val id = ++workId
        busy = true
        task = lifecycleScope.launch {
            try {
                action(id)
            } catch (failure: CancellationException) {
                throw failure
            } catch (_: Exception) {
                if (id == workId) {
                    answer = ""
                    status = failureMessage
                }
            } catch (_: LinkageError) {
                if (id == workId) status = "The local model runtime is unavailable on this phone."
            } finally {
                if (id == workId) answerWatchdog?.cancel()
                if (id == workId) {
                    busy = false
                    progress = null
                }
            }
        }
    }

    private fun cancelWork() {
        if (!busy) return
        workId++
        answerWatchdog?.cancel()
        task?.cancel()
        busy = false
        progress = null
        answer = ""
        status = "Canceled."
    }

    private fun newConversation() {
        speech.stop()
        history = emptyList()
        input = ""
        answer = ""
        answerSource = ""
        status = ""
        searchQuery = null
        pendingQuestion = null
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
        status = ""
        listening = recognizer.listen(
            onTranscript = {
                listening = false
                input = it.take(1_000)
                ask(readAloud = true)
            },
            onFailure = {
                listening = false
                status = getString(R.string.recognition_failed)
            },
        )
        if (!listening) status = getString(R.string.offline_recognition_unavailable)
    }

    private fun speak(text: String) {
        if (!speech.speak(text)) status = getString(R.string.offline_voice_unavailable)
    }

    private fun openGemmaPage() {
        val page = android.net.Uri.parse(
            "https://huggingface.co/litert-community/Gemma3-1B-IT/blob/main/gemma3-1b-it-int4.litertlm",
        )
        try {
            startActivity(Intent(Intent.ACTION_VIEW, page))
        } catch (_: ActivityNotFoundException) {
            status = "No browser available."
        }
    }

    private fun openSearch(query: String) {
        try {
            startActivity(webSearchIntent(query))
        } catch (_: ActivityNotFoundException) {
            status = "No browser available."
        }
    }

    override fun onStop() {
        clearProposal()
        recognizer.stop()
        speech.stop()
        listening = false
        cancelWork()
        super.onStop()
    }

    override fun onDestroy() {
        speech.close()
        super.onDestroy()
    }
}
