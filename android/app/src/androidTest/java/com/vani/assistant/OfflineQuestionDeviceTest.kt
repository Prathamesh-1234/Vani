package com.vani.assistant

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineQuestionDeviceTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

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
    fun currentInformationOffersBrowserWithoutLeavingApp() {
        app.onNode(hasSetTextAction()).performTextReplacement("weather forecast for Pune")
        app.onNode(hasText("Ask") and hasClickAction()).performClick()
        app.onNodeWithText("This question needs current sources.").assertExists()
        app.onNodeWithText("Search in browser").assertExists()
        app.onNode(hasTestTag("local-answer")).assertDoesNotExist()
    }
}
