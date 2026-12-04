package com.vani.assistant

import android.net.Uri
import android.view.WindowManager
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineQuestionDeviceTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    private val vani get() = app.activity.application as VaniApplication
    private var originalPower = true

    @Before
    fun enable() = app.runOnIdle {
        originalPower = vani.power.enabled
        vani.power.setEnabled(true)
    }

    @After
    fun restore() = app.runOnIdle { vani.power.setEnabled(originalPower) }

    @Test
    fun answersGeneralQuestionAndFollowUpWithInstalledModel() {
        assumeTrue(
            "Opt in with -e vaniOfflineModel true after installing a model and going offline.",
            InstrumentationRegistry.getArguments().getString("vaniOfflineModel") == "true",
        )
        val model = LocalModelFiles(app.activity).installed()
            ?: throw AssertionError("Install a supported offline model in Vani before running this test.")
        val askButton = hasText("Ask") and hasClickAction()

        fun ask(question: String, vararg answerKeywords: String) {
            app.onNode(hasSetTextAction()).performTextReplacement(question)
            app.onNode(askButton).performClick()
            // MainActivity disables Ask during native generation. A JVM test cannot cover this path.
            app.waitUntil(timeoutMillis = 180_000) {
                app.onAllNodes(askButton and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            app.onNodeWithText("${model.label} · On device").assertExists()
            val answer = app.onNode(hasTestTag("local-answer")).fetchSemanticsNode()
            val text = answer.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString(" ")
            assertTrue(
                "Expected a local answer containing one of ${answerKeywords.toList()}, got: $text",
                answerKeywords.any { text.contains(it, ignoreCase = true) },
            )
        }

        ask("Which planet is known as the Red Planet? Reply with its name.", "Mars")
        ask("What is the name of one of its moons?", "Phobos", "Deimos")
    }

    @Test
    fun offlineDecisionPresentsTimerForConfirmationWithoutAnAnswerFromGemma() {
        app.onNode(hasSetTextAction()).performTextReplacement("Could you give me ten minutes?")
        app.onNode(hasText("Ask") and hasClickAction()).performClick()
        app.onNodeWithText("Open Clock for a 600-second timer.").assertExists()
        app.onNodeWithText("Open Clock").assertExists()
        app.onNode(hasTestTag("local-answer")).assertDoesNotExist()
        app.onNodeWithText("Cancel").performClick()
        app.onNodeWithText("Review Android action").assertDoesNotExist()
    }

    @Test
    fun reportOfflineIntentTiming() {
        val router = InformationRouter()
        val requests = listOf(
            "Give me ten minutes", "Put on a timer for forty seconds", "Could you take me to Pune Junction?",
            "How do I get to the Science Museum?", "Check my schedule for today", "Bring up the contacts",
            "Give me time to think", "How do I add a contact?", "Tell me a story", "How do solar panels work?",
            "Don't give me ten minutes", "Take me to Pune and then call Priya",
        )
        val supported = requests.take(6)
        assertTrue("Expected each supported phrase to propose a tool", supported.all {
            router.route(it) is InformationRequest.UseAndroid && explicitAndroidCall(it) == null
        })
        assertTrue("Expected all six out-of-scope phrases to stay with Gemma", requests.drop(6).all {
            router.route(it) is InformationRequest.Explain
        })
        repeat(10) { requests.forEach(router::route) }
        val timings = LongArray(1_200) { index ->
            val start = System.nanoTime()
            router.route(requests[index % requests.size])
            System.nanoTime() - start
        }.sorted()
        android.util.Log.i(
            "VaniIntentBenchmark",
            "samples=${timings.size} extra_gemma_bypasses=${supported.size} p50_us=${timings[599] / 1_000} p95_us=${timings[1139] / 1_000}",
        )
    }

    @Test
    fun attachedFileProtectsTheWindowUntilRemoved() {
        val secure = WindowManager.LayoutParams.FLAG_SECURE
        app.runOnIdle {
            ViewModelProvider(app.activity)[MainActivity.AttachmentDraft::class.java].file =
                ChatAttachment(Uri.parse("content://test.example/fixture"), "Fixture", "text/plain")
        }
        app.onNodeWithText("Fixture").assertExists()
        app.runOnIdle { assertTrue(app.activity.window.attributes.flags and secure != 0) }

        app.onNodeWithText("Remove file").performClick()
        app.onNodeWithText("Fixture").assertDoesNotExist()
        app.runOnIdle { assertTrue(app.activity.window.attributes.flags and secure == 0) }
    }

    @Test
    fun capturesFromAttachedWiredMicrophone() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("vaniWiredMic") == "true")
        val context = app.activity
        val audio = context.getSystemService(android.media.AudioManager::class.java)
        val input = audio.getDevices(android.media.AudioManager.GET_DEVICES_INPUTS).first { it.type in
            setOf(android.media.AudioDeviceInfo.TYPE_USB_HEADSET, android.media.AudioDeviceInfo.TYPE_USB_DEVICE,
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, android.media.AudioDeviceInfo.TYPE_USB_ACCESSORY) }
        AndroidPcmInput(context, input.id).use { mic ->
            mic.start()
            val pcm = ShortArray(320)
            val end = android.os.SystemClock.elapsedRealtime() + 3000
            var count = 0
            while (count < 1600 && android.os.SystemClock.elapsedRealtime() < end) {
                count += mic.read(pcm).coerceAtLeast(0)
                Thread.sleep(10)
            }
            assertTrue("Expected samples on selected wired route", count >= 1600)
        }
    }

    @Test
    fun confirmedNoteAdvancesToTimerReview() {
        val note = "Vani workflow fixture ${java.util.UUID.randomUUID()}"
        val repo = MemoryRepository.create(app.activity)
        try {
            app.onNode(hasSetTextAction()).performTextReplacement("Remember: $note then set a timer for 2 minutes")
            app.onNode(hasText("Ask") and hasClickAction()).performClick()
            app.onNodeWithText("Save note").performClick()
            app.waitUntil(10000) {
                app.onAllNodes(hasText("Open Clock")).fetchSemanticsNodes().isNotEmpty()
            }
            app.onNodeWithText("Cancel").performClick()
            assertTrue(kotlinx.coroutines.runBlocking { repo.recent().any { it.text == note } })
        } finally {
            kotlinx.coroutines.runBlocking { repo.recent().filter { it.text == note }.forEach { repo.delete(it.id) } }
        }
    }

    @Test
    fun savesSelectedConversationAndRemovesItFromMemory() {
        val number = (100000..999999).random()
        val question = "Calculate $number plus 2"
        val expected = "You: $question\n\nVani: ${number + 2}"
        val repo = MemoryRepository.create(app.activity)
        try {
            app.onNode(hasSetTextAction()).performTextReplacement(question)
            app.onNode(hasText("Ask") and hasClickAction()).performClick()
            app.onNodeWithText("Save conversation").performClick()
            app.onNodeWithText("Save note").performClick()
            app.waitUntil(10000) { kotlinx.coroutines.runBlocking { repo.recent().any { it.text == expected } } }
            app.onNode(hasText("Search memories") and hasSetTextAction()).performTextReplacement(question)
            app.onNodeWithText("Delete").performClick()
            app.onNodeWithText("Delete", useUnmergedTree = true).let {
                app.onAllNodes(hasText("Delete") and hasClickAction()).onLast().performClick()
            }
            app.waitUntil(10000) { kotlinx.coroutines.runBlocking { repo.recent().none { it.text == expected } } }
        } finally {
            kotlinx.coroutines.runBlocking { repo.recent().filter { it.text == expected }.forEach { repo.delete(it.id) } }
        }
    }

    @Test
    fun recallsAnEncryptedSavedNoteAfterRecreatingChat() {
        val note = "My Vani fixture coffee order is espresso."
        val repo = MemoryRepository.create(app.activity.applicationContext)
        val id = kotlinx.coroutines.runBlocking { repo.save(note) }
        try {
            app.activityRule.scenario.recreate()
            app.onNode(hasSetTextAction()).performTextReplacement("What do you remember about Vani fixture coffee?")
            app.onNode(hasText("Ask") and hasClickAction()).performClick()
            app.waitUntil(timeoutMillis = 10_000) {
                app.onAllNodes(hasText(note, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
            app.onNodeWithText("Saved memories · On device").assertExists()
            app.onNodeWithText("Search in browser").assertDoesNotExist()
        } finally {
            kotlinx.coroutines.runBlocking { repo.delete(id) }
        }
    }

    @Test
    fun anOpenRequestShowsTheDirectoryAndBackReturnsToChat() {
        app.onNode(hasSetTextAction()).performTextReplacement("Open Future QA Fixture")
        app.onNode(hasText("Ask") and hasClickAction()).performClick()
        app.onNodeWithText("Find an installed app").assertExists()
        app.onNodeWithText("Future QA Fixture").assertExists()
        app.onNodeWithText("Back to chat").performClick()
        app.onNodeWithText("Attach").assertExists()
        app.onNodeWithText("Back to home").performClick()
        app.onNodeWithText("How can I help?").assertExists()
    }

    @Test
    fun currentInformationOffersBrowserWithoutLeavingApp() {
        val apps = vani.connectedApps
        val previous = app.runOnIdle { apps.isAllowed(ConnectedApp.Browser) }
        try {
            app.runOnIdle { apps.setAllowed(ConnectedApp.Browser, false) }
            app.onNode(hasSetTextAction()).performTextReplacement("latest news for Pune")
            app.onNode(hasText("Ask") and hasClickAction()).performClick()
            app.onNodeWithText("This question needs current sources.").assertExists()
            app.onNodeWithText("Search in browser").assertDoesNotExist()
            app.onNodeWithText("Manage browser access").performClick()
            app.onNodeWithText("Connected apps").assertExists()
            app.runOnIdle { apps.setAllowed(ConnectedApp.Browser, true) }
            app.onNodeWithText("Back to chat").performClick()
            app.onNodeWithText("Search in browser").assertExists()
            app.onNode(hasTestTag("local-answer")).assertDoesNotExist()
        } finally {
            app.runOnIdle { apps.setAllowed(ConnectedApp.Browser, previous) }
        }
    }
}
