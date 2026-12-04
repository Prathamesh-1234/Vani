package com.vani.assistant

import android.Manifest
import android.os.Build
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.PersistableBundle
import android.view.WindowManager
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.annotation.DrawableRes
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
class MainActivity : ComponentActivity() {
    private val power get() = (application as VaniApplication).power
    private var powerObserver: AutoCloseable? = null
    private var waitingForMicrophone = false
    private var waitingForModel = false
    private var waitingForAttachment = false
    internal class AttachmentDraft : ViewModel() {
        var file by mutableStateOf<ChatAttachment?>(null)
    }
    private val attachmentDraft by lazy { ViewModelProvider(this)[AttachmentDraft::class.java] }
    private val connected by lazy { ConnectedSession(this) }
    private val connectedApps get() = (application as VaniApplication).connectedApps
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
    private var submittedQuestion by mutableStateOf("")
    private var input by mutableStateOf("")
    private var status by mutableStateOf("")
    private var answer by mutableStateOf("")
    private var answerSource by mutableStateOf("")
    private var memoryAnswer by mutableStateOf(false)
    private var searchQuery by mutableStateOf<String?>(null)
    private var pendingQuestion: String? = null
    private var showSetup by mutableStateOf(false)
    private var settingsSection by mutableStateOf(SettingsSection.Connected)
    private enum class SettingsSection(val label: String, @get:DrawableRes val icon: Int) {
        Connected("Apps", R.drawable.ic_symbol_apps),
        Offline("Offline model", R.drawable.ic_symbol_download),
    }

    private var task: Job? = null
    private var answerWatchdog: Job? = null
    private var answerStage by mutableStateOf<LocalAnswerStage?>(null)
    private var lastAnswerProgress = 0L
    private var workId = 0L
    private var history = emptyList<AnswerTurn>()

    private val microphonePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val requested = waitingForMicrophone
        waitingForMicrophone = false
        if (requested && power.enabled) {
            if (granted) startVoiceInput()
            else status = getString(R.string.microphone_denied)
        }
    }
    private val modelPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val requested = waitingForModel
        waitingForModel = false
        if (requested && uri != null) installModel { progressCallback -> models.importGemma(uri, progressCallback) }
    }

    private val attachmentPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val requested = waitingForAttachment
        waitingForAttachment = false
        if (requested && power.enabled && uri != null) {
            launchWork("Could not attach this file. Try another file.") { id ->
                val file = inspectAttachment(contentResolver, uri)
                if (id == workId) {
                    removeAttachment()
                    attachmentDraft.file = file
                    status = ""
                    searchQuery = null
                    connected.clear()
                    clearProposal()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        recognizer = AndroidCommandRecognizer(this)
        speech = OfflineSpeechOutput(this)
        waitingForMicrophone = savedInstanceState?.getBoolean("microphoneRequested") == true && power.enabled
        waitingForModel = savedInstanceState?.getBoolean("modelRequested") == true && power.enabled
        waitingForAttachment = savedInstanceState?.getBoolean("attachmentRequested") == true && power.enabled
        showSetup = savedInstanceState?.getBoolean("showSetup") == true ||
            intent.getBooleanExtra("connectedSetup", false)
        settingsSection = SettingsSection.entries.firstOrNull { it.name == savedInstanceState?.getString("settingsSection") }
            ?: SettingsSection.Connected
        intent.removeExtra("connectedSetup")
        val vani = application as VaniApplication
        models = vani.modelFiles
        engine = vani.questions
        installed = models.installed()
        powerObserver = power.observe { enabled ->
            if (!enabled) {
                waitingForMicrophone = false
                waitingForModel = false
                waitingForAttachment = false
                if (attachmentDraft.file != null || memoryAnswer) newConversation()
                stopActiveWork()
            } else {
                installed = models.installed()
            }
        }
        enableEdgeToEdge()
        setContent {
            VaniTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    QuestionScreen()
                    ToolReview(proposed, ::clearProposal, ::confirmTool, onPause = { power.setEnabled(false) })
                }
            }
        }
    }

    @Composable
    private fun QuestionScreen() {
        val attachment = attachmentDraft.file
        SideEffect {
            if (attachment != null || memoryAnswer) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        val canAsk = power.enabled && !busy && !listening && input.isNotBlank() && attachment?.canReadAsText != false
        val canGoBack = showSetup || busy || listening || submittedQuestion.isNotBlank() ||
            attachment != null
        val focus = LocalFocusManager.current
        val submit = { focus.clearFocus(); ask() }

        val scroll = rememberScrollState()
        BackHandler(enabled = showSetup || (power.enabled && canGoBack)) { navigateBack() }
        LaunchedEffect(submittedQuestion, showSetup, settingsSection) { scroll.scrollTo(0) }
        LaunchedEffect(power.enabled) { if (!power.enabled) focus.clearFocus() }

        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxSize()) {
                VaniHeader(
                    title = if (showSetup) "Settings" else getString(R.string.app_name),
                    subtitle = if (showSetup) "Apps and offline answers" else if (installed != null) "Offline answers ready" else "Your phone assistant",
                    power = power,
                    onBack = if (showSetup || (power.enabled && canGoBack)) ::navigateBack else null,
                    backLabel = if (showSetup) "Back to chat" else "Back to home",
                )
                if (!power.enabled) {
                    PausedVani(power, Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
                    return@Column
                }
                if (!showSetup) {
                    val canNavigate = !busy && !listening
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VaniDestination(R.drawable.ic_symbol_build, "Tools", canNavigate, ::openTools, Modifier.weight(1f))
                        VaniDestination(R.drawable.ic_symbol_apps, "Apps", canNavigate, { openApps() }, Modifier.weight(1f))
                        if (BuildConfig.SHERPA_LAB) {
                            VaniDestination(R.drawable.ic_symbol_headphones, "Headset", canNavigate, ::openHeadset, Modifier.weight(1f))
                        }
                        VaniDestination(
                            R.drawable.ic_symbol_settings, "Settings", canNavigate,
                            { focus.clearFocus(); openSettings(SettingsSection.Connected) }, Modifier.weight(1f),
                        )
                    }
                }
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VaniNotice(status)
                    if (listening) VaniNotice("Listening. Say your question now.")
                    progress?.let { percent ->
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("$percent% complete", style = MaterialTheme.typography.labelMedium)
                    }
                    if (busy && answerStage == null) TextButton(onClick = { cancelWork() }) { Text("Cancel") }
                    if (showSetup) {
                        SettingsScreen()
                    } else {
                        if (submittedQuestion.isBlank() && attachment == null) {
                            Text("How can I help?", style = MaterialTheme.typography.headlineMedium)
                            VaniSectionTitle("Try asking")
                            VaniListGroup {
                                StarterPrompt(R.drawable.ic_symbol_calculate, "What is 18% of 740?", submit)
                                HorizontalDivider(Modifier.padding(start = 50.dp))
                                StarterPrompt(R.drawable.ic_symbol_timer, "Give me ten minutes", submit)
                                HorizontalDivider(Modifier.padding(start = 50.dp))
                                StarterPrompt(R.drawable.ic_symbol_cloud, "Weather in Pune", submit)
                                HorizontalDivider(Modifier.padding(start = 50.dp))
                                StarterPrompt(R.drawable.ic_symbol_lightbulb, "How do solar panels work?", submit)
                            }
                        } else if (submittedQuestion.isNotBlank()) {
                            Surface(
                                modifier = Modifier.align(Alignment.End).widthIn(max = 420.dp),
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(submittedQuestion, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                        answerStage?.let { stage ->
                            AnswerProgressPanel(stage, draft = answer, onStop = { cancelWork() })
                        }
                        if (answer.isNotBlank()) AnswerContent()
                        if (submittedQuestion.isNotBlank() && !busy && !memoryAnswer) {
                            TextButton(onClick = { LocalToolsActivity.reviewConversation(this@MainActivity, submittedQuestion, answer) }) {
                                VaniActionLabel(R.drawable.ic_symbol_note_alt, if (answer.isBlank()) "Save input" else "Save conversation")
                            }
                        }
                        ConnectedPanel(connected, connectedApps, ::speak, openSettings = { openSettings(SettingsSection.Connected) })
                        searchQuery?.let { query ->
                            if (!busy && connectedApps.isAllowed(ConnectedApp.Browser)) TextButton(onClick = { openSearch(query) }) { Text("Search in browser") }
                        }
                        if (pendingQuestion != null && installed == null && !busy) {
                            Button(onClick = { openSettings(SettingsSection.Offline) }) { Text("Set up offline answers") }
                        }
                        if (submittedQuestion.isNotBlank() && !busy && !listening) {
                            TextButton(onClick = ::newConversation) { VaniActionLabel(R.drawable.ic_symbol_add_comment, "New conversation") }
                        }
                    }
                }
                if (!showSetup) {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Column {
                            HorizontalDivider()
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                attachment?.let { file ->
                                    VaniSection {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            VaniSymbol(R.drawable.ic_symbol_description)
                                            Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                                        }
                                        if (!file.canReadAsText) Text("Share this file to an app that supports it.")
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            TextButton(onClick = { shareAttachment(file) }, enabled = !busy && !listening) { VaniActionLabel(R.drawable.ic_symbol_share, "Share file") }
                                            TextButton(onClick = ::removeAttachment, enabled = !busy && !listening) { VaniActionLabel(R.drawable.ic_symbol_close, "Remove file") }
                                        }
                                    }
                                }
                                OutlinedTextField(
                                    value = input,
                                    readOnly = busy || listening,
                                    onValueChange = { input = it.take(1_000); clearProposal() },
                                    label = { Text("Ask Vani") },
                                    placeholder = { Text("Type your question…") },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    maxLines = 3,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(onSend = { if (canAsk) submit() }),
                                )
                                FlowRow(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { focus.clearFocus(); toggleVoiceInput() },
                                        enabled = !busy,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        VaniActionLabel(
                                            if (listening) R.drawable.ic_symbol_stop_circle else R.drawable.ic_symbol_mic,
                                            if (listening) "Stop listening" else "Speak",
                                        )
                                    }
                                    TextButton(
                                        onClick = ::pickAttachment,
                                        enabled = !busy && !listening,
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) { VaniActionLabel(R.drawable.ic_symbol_attach_file, if (attachment == null) "Attach" else "Replace") }
                                    Button(onClick = submit, enabled = canAsk, modifier = Modifier.heightIn(min = 48.dp)) { VaniActionLabel(R.drawable.ic_symbol_send, "Ask") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun StarterPrompt(@DrawableRes icon: Int, prompt: String, submit: () -> Unit) {
        Surface(
            onClick = { input = prompt; submit() },
            enabled = !busy && !listening,
            modifier = Modifier.fillMaxWidth(),
            color = androidx.compose.ui.graphics.Color.Transparent,
        ) {
            Row(
                Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VaniSymbol(icon, 22.dp)
                Text(prompt, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    @Composable
    private fun AnswerContent() {
        VaniSection {
            if (answerSource.isNotBlank()) {
                Text(answerSource, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(answer, modifier = Modifier.testTag("local-answer"), style = MaterialTheme.typography.bodyLarge)
            if (!busy) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { speak(answer) }) { VaniActionLabel(R.drawable.ic_symbol_volume_up, "Read aloud") }
                    TextButton(onClick = {
                        val clip = ClipData.newPlainText("Vani answer", answer).apply {
                            description.extras = PersistableBundle().apply {
                                putBoolean("android.content.extra.IS_SENSITIVE", true)
                            }
                        }
                        getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
                        if (android.os.Build.VERSION.SDK_INT < 33) status = "Answer copied."
                    }) { VaniActionLabel(R.drawable.ic_symbol_content_copy, "Copy") }
                }
            }
        }
    }

    @Composable
    private fun SettingsScreen() {
        val canManage = !busy && !listening
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SettingsSection.entries.forEach { section ->
                FilterChip(
                    selected = settingsSection == section,
                    onClick = { settingsSection = section },
                    label = { Text(section.label) },
                    leadingIcon = { VaniSymbol(section.icon, 18.dp) },
                    enabled = canManage,
                )
            }
        }
        VaniSection {
            when (settingsSection) {
                SettingsSection.Connected -> ConnectedAppSettings(connectedApps, canManage)
                SettingsSection.Offline -> OfflineSetup(canManage)
            }
        }
    }

    @Composable
    private fun OfflineSetup(canManage: Boolean) {
        VaniSectionTitle("Offline answers")
        Text(installed?.let { "${it.label} is ready on this phone." } ?: "Install a model for general questions without internet.")
        if (!models.isInstalled(LocalModel.GEMMA_4)) {
            Text("Download size: 2.59 GB", style = MaterialTheme.typography.bodySmall)
            Button(enabled = canManage, onClick = {
                installModel(verifyReplacement = true) { callback -> models.download(LocalModel.GEMMA_4, callback) }
            }) { VaniActionLabel(R.drawable.ic_symbol_download, "Download Gemma 4 E2B") }
        } else if (installed != LocalModel.GEMMA_4) {
            Button(enabled = canManage, onClick = { installModel(verifyReplacement = true) }) {
                Text("Verify Gemma 4 and switch")
            }
        }
        if (installed == null) {
            TextButton(enabled = canManage, onClick = {
                waitingForModel = true
                modelPicker.launch(arrayOf("*/*"))
            }) { VaniActionLabel(R.drawable.ic_symbol_folder_open, "Import Gemma 3 1B model") }
            TextButton(enabled = canManage, onClick = ::openGemmaPage) { Text("Get the smaller Gemma model") }
        }
    }

    private fun openSettings(section: SettingsSection) {
        settingsSection = section
        showSetup = true
    }

    private fun navigateBack() {
        if (showSetup) {
            showSetup = false
            return
        }
        if (busy) cancelWork(keepDraft = false)
        if (listening) toggleVoiceInput()
        newConversation()
    }

    private fun removeAttachment() {
        if (attachmentDraft.file == null) return
        attachmentDraft.file = null
        submittedQuestion = ""
        answer = ""
        answerSource = ""
        status = ""
        pendingQuestion = null
        speech.stop()
    }

    private fun pickAttachment() {
        if (!power.enabled || busy || listening || waitingForAttachment) return
        try {
            waitingForAttachment = true
            attachmentPicker.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            waitingForAttachment = false
            status = "Android could not open the file picker."
        }
    }

    private fun shareAttachment(file: ChatAttachment) {
        if (!power.enabled || busy || !androidTools.unlocked) return
        val share = Intent(Intent.ACTION_SEND).apply {
            type = file.type
            putExtra(Intent.EXTRA_STREAM, file.uri)
            clipData = ClipData.newRawUri(file.name, file.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(share, "Share file"))
        } catch (_: ActivityNotFoundException) {
            status = "Android could not open the share menu."
        } catch (_: SecurityException) {
            status = "Android no longer grants access to this file. Attach it again."
        }
    }

    private fun openApps(name: String = "") {
        if (!power.enabled || busy || listening || !androidTools.unlocked) return
        startActivity(Intent(this, InstalledAppsActivity::class.java).putExtra(InstalledAppsActivity.EXTRA_NAME, name))
    }

    private fun openTools() {
        if (!power.enabled || busy || listening) return
        startActivity(Intent(this, LocalToolsActivity::class.java))
    }

    private fun openHeadset() {
        if (!power.enabled || busy || listening) return
        startActivity(Intent().setClassName(this, "$packageName.SherpaLabActivity"))
    }

    private fun ask(readAloud: Boolean = false) {
        if (!power.enabled || busy || listening || input.isBlank()) return
        submittedQuestion = input.trim()
        memoryAnswer = false
        connected.clear()
        clearProposal()
        speech.stop()
        status = ""
        answer = ""
        answerSource = ""
        searchQuery = null
        pendingQuestion = null
        val file = attachmentDraft.file
        if (file != null) {
            if (!file.canReadAsText) status = "Use Share file to open this format in another app."
            else if (installed == null) {
                pendingQuestion = input.trim()
                status = "Set up offline answers to ask about this file."
            } else {
                installed?.let { generate(it, input.trim(), readAloud, file) }
            }
            return
        }
        when (val route = router.route(input)) {
            is InformationRequest.Direct -> {
                answer = route.text
                answerSource = "Local tool"
                if (readAloud) speak(answer)
            }
            is InformationRequest.Weather, is InformationRequest.OpenApp,
            is InformationRequest.Live -> connected.show(route)
            is InformationRequest.Workflow -> showProposal(route.calls)
            is InformationRequest.UseAndroid -> showProposal(listOf(route.call))
            is InformationRequest.FindInstalledApp -> openApps(route.name)
            is InformationRequest.Recall -> recall(route, readAloud)
            is InformationRequest.Explain -> explain(route.question, readAloud)
        }
    }

    private fun explain(question: String, readAloud: Boolean) {
        val model = installed
        if (model == null) {
            pendingQuestion = question
            searchQuery = question
            status = "Set up an offline model to answer this question."
        } else generate(model, question, readAloud)
    }

    private fun recall(request: InformationRequest.Recall, readAloud: Boolean) {
        if (!androidTools.unlocked) {
            status = "Unlock the phone to read saved memories."
            return
        }
        launchWork("Saved memories could not be read.") { id ->
            val matches = withContext(Dispatchers.IO) {
                recalledMemories(
                    MemoryRepository.create(applicationContext).recent(),
                    request.topic, personal = request.fallbackQuestion != null,
                )
            }
            if (id == workId && power.enabled && androidTools.unlocked) {
                val fallback = request.fallbackQuestion
                if (matches.isEmpty() && fallback != null) {
                    explain(fallback, readAloud)
                } else {
                    memoryAnswer = matches.isNotEmpty()
                    answerSource = "Saved memories · On device"
                    answer = formatMemories(matches)
                    if (readAloud) speak(answer)
                }
            }
        }
    }

    private fun generate(
        model: LocalModel,
        question: String,
        readAloud: Boolean,
        file: ChatAttachment? = null,
    ) {
        status = ""
        answerStage = LocalAnswerStage.Waiting
        lastAnswerProgress = SystemClock.elapsedRealtime()
        searchQuery = question.takeIf { file == null }
        answerSource = model.label + " · On device"
        val failure = if (file == null) "Could not run this model on the phone."
            else "Could not read or answer about this file. Try a plain-text file."
        launchWork(failure) { id ->
            val document = file?.let { readAttachment(contentResolver, it) }
            val result = engine.answer(model, question, history, attachmentText = document?.text, onStage = { stage ->
                withContext(Dispatchers.Main.immediate) {
                    if (id == workId && answerStage != stage) {
                        answerStage = stage
                        lastAnswerProgress = SystemClock.elapsedRealtime()
                    }
                }
            }) { draft ->
                withContext(Dispatchers.Main.immediate) {
                    if (id == workId && answer != draft) {
                        answer = draft
                        lastAnswerProgress = SystemClock.elapsedRealtime()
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
                        if (file == null) history = recentAnswerContext(history + AnswerTurn(question, result.text))
                        if (document?.excerpt == true) status = "The answer uses the first 1,800 characters of the file."
                        if (readAloud) speak(result.text)
                    }
                }
            }
        }
        val id = workId
        answerWatchdog = lifecycleScope.launch {
            awaitLocalAnswerStall { lastAnswerProgress }
            if (id == workId && busy) {
                cancelWork(timedOut = true)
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
        if (!power.enabled) return clearProposal()
        val action = tools.confirm(offer, androidTools.unlocked)
        proposed = null
        if (action == null) {
            status = "Open the unlocked app and ask again."
            return
        }
        launchWork("The Android action failed.") { id ->
            val result = androidTools.execute(action)
            if (id == workId) {
                    status = result
                    if (action is AndroidAction.Note && power.enabled && androidTools.unlocked) proposed = tools.nextAfterSave()
                }
        }
    }

    private fun installModel(verifyReplacement: Boolean = false, action: (suspend ((Int) -> Unit) -> Unit)? = null) {
        if (!power.enabled || busy) return
        status = "Installing the offline model."
        progress = if (action != null) 0 else null
        launchWork("Could not install the model. Check the file or connection and try again.") { id ->
            action?.invoke { percent ->
                runOnUiThread { if (id == workId && busy) progress = percent }
            }
            if (verifyReplacement) {
                progress = null
                status = "Checking that Gemma 4 can answer on this phone."
                val verificationWatchdog = lifecycleScope.launch {
                    delay(LOCAL_ANSWER_TIMEOUT_MS)
                    if (id == workId && busy) {
                        cancelWork()
                        status = "Gemma 4 verification timed out. Retry from Settings → Offline model."
                    }
                }
                val trial = try {
                    engine.answer(LocalModel.GEMMA_4, "What is the capital of Japan? Reply with only the city name.", emptyList()) {}
                } finally {
                    verificationWatchdog.cancel()
                }
                if (!trial.text.trim().trimEnd('.').equals("Tokyo", ignoreCase = true) || trial.calls.isNotEmpty()) {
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
        if (!power.enabled) return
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
                    answerStage = null
                    progress = null
                }
            }
        }
    }

    private fun cancelWork(timedOut: Boolean = false, keepDraft: Boolean = true) {
        if (!busy) return
        val wasAnswering = answerStage != null
        val hasPartial = wasAnswering && keepDraft && answer.isNotBlank()
        workId++
        answerWatchdog?.cancel()
        task?.cancel()
        busy = false
        progress = null
        answerStage = null
        if (!hasPartial) answer = ""
        status = when {
            timedOut && hasPartial -> "Answer timed out. Partial answer below. Tap Ask to retry."
            timedOut -> "No answer yet. Tap Ask to retry or search in your browser."
            hasPartial -> "Answer stopped. Partial answer below."
            wasAnswering -> "Answer stopped. Tap Ask to try again."
            else -> "Canceled."
        }
    }

    private fun newConversation() {
        memoryAnswer = false
        attachmentDraft.file = null
        connected.clear()
        clearProposal()
        submittedQuestion = ""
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
        if (!power.enabled || busy || waitingForMicrophone) return
        if (listening) {
            recognizer.stop()
            listening = false
        } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startVoiceInput()
        } else {
            waitingForMicrophone = true
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startVoiceInput() {
        if (!power.enabled || busy || listening) return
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
        if (power.enabled && !speech.speak(text)) status = getString(R.string.offline_voice_unavailable)
    }

    private fun openGemmaPage() {
        val page = android.net.Uri.parse(
            "https://huggingface.co/litert-community/Gemma3-1B-IT/blob/main/gemma3-1b-it-int4.litertlm",
        )
        try {
            openApprovedApp(ConnectedApp.Browser, page.toString())?.let { status = it }
        } catch (_: ActivityNotFoundException) {
            status = "No browser available."
        }
    }

    private fun openSearch(query: String) {
        if (!power.enabled) return
        openApprovedApp(ConnectedApp.Browser, handoffUrl(AppHandoff(ConnectedApp.Browser, query)))?.let { status = it }
    }

    private fun stopActiveWork(background: Boolean = false) {
        if (background) connected.stopForBackground() else connected.clear()
        clearProposal()
        recognizer.stop()
        speech.stop()
        listening = false
        cancelWork(keepDraft = false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("microphoneRequested", waitingForMicrophone)
        outState.putBoolean("modelRequested", waitingForModel)
        outState.putBoolean("attachmentRequested", waitingForAttachment)
        outState.putBoolean("showSetup", showSetup)
        outState.putString("settingsSection", settingsSection.name)
    }

    override fun onStop() {
        stopActiveWork(background = true)
        super.onStop()
    }

    override fun onDestroy() {
        powerObserver?.close()
        speech.close()
        super.onDestroy()
    }
}
