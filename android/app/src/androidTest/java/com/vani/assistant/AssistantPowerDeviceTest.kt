package com.vani.assistant

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssistantPowerDeviceTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val toggle = hasTestTag("vani-master-toggle")
    private var originalPower = true

    @Before
    fun enableForTest() = app.runOnIdle {
        val power = (app.activity.application as VaniApplication).power
        originalPower = power.enabled
        power.setEnabled(true)
    }

    @After
    fun restorePower() = app.runOnIdle {
        (app.activity.application as VaniApplication).power.setEnabled(originalPower)
    }

    @Test
    fun toolsOpenFromChatAndResumeWorksFromThePausedCard() {
        app.onNodeWithText("Tools").performClick()
        app.onNodeWithText("Write a note").assertExists()
        app.onNode(toggle).performClick()
        app.onNodeWithText("Resume Vani").performClick()
        app.onNodeWithText("Write a note").assertExists()
        app.onNodeWithText("Back to chat").performClick()
        app.onNodeWithText("Settings").performClick()
        app.onNodeWithText("Connected apps").assertExists()
        app.onNodeWithText("Quick settings").assertDoesNotExist()
        app.onNodeWithText("Offline model").performClick()
        app.onNodeWithText("Offline answers").assertExists()
        app.onNodeWithText("Back to chat").performClick()
        app.onNode(hasText("Ask") and hasClickAction()).assertExists()
    }

    @Test
    fun pausingHidesCommandControlsAndSurvivesRecreation() {
        app.onNode(toggle).performClick()
        app.onNodeWithText("Vani is paused").assertExists()
        app.onNode(hasText("Ask") and hasClickAction()).assertDoesNotExist()
        app.onNodeWithText("Speak").assertDoesNotExist()
        app.activityRule.scenario.recreate()
        app.onNodeWithText("Vani is paused").assertExists()

        app.onNode(toggle).performClick()
        app.onNode(hasSetTextAction()).performTextReplacement("What is 18% of 740?")
        app.onNode(hasText("Ask") and hasClickAction()).performClick()
        app.onNode(hasTestTag("local-answer")).assertExists()
        app.onNodeWithText("133.2").assertExists()
    }

    @Test
    fun pauseDuringLocalGenerationDiscardsTheTurn() {
        org.junit.Assume.assumeTrue(
            androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("vaniOfflineModel") == "true",
        )
        org.junit.Assume.assumeTrue(LocalModelFiles(app.activity).installed() != null)
        app.onNode(hasSetTextAction()).performTextReplacement(
            "Explain how solar panels generate electricity in six sentences.",
        )
        app.onNode(hasText("Ask") and hasClickAction()).performClick()
        app.onNode(hasTestTag("answer-progress")).assertExists()
        app.onNode(toggle).performClick()
        app.onNodeWithText("Vani is paused").assertExists()

        app.onNode(toggle).performClick()
        app.onNode(hasTestTag("answer-progress")).assertDoesNotExist()
        app.onNode(hasTestTag("local-answer")).assertDoesNotExist()
        app.onNode(hasSetTextAction()).performTextReplacement("What is 18% of 740?")
        app.onNode(hasText("Ask") and hasClickAction()).performClick()
        app.onNodeWithText("133.2").assertExists()
    }

    @Test
    fun switchingOffInHeadsetAlsoPausesTheHomeScreen() {
        org.junit.Assume.assumeTrue(BuildConfig.SHERPA_LAB)
        app.onNodeWithText("Headset").performClick()
        app.onNodeWithText("Ask by voice").assertExists()
        app.onNode(toggle).performClick()
        app.onNodeWithText("Vani is paused").assertExists()
        app.onNodeWithText("Ask by voice").assertDoesNotExist()
        androidx.test.espresso.Espresso.pressBack()
        app.onNodeWithText("Vani is paused").assertExists()
    }

    @Test
    fun canPauseInsideAReviewAndNeverResurrectTheOffer() {
        app.onNode(hasSetTextAction()).performTextReplacement("Could you give me ten minutes?")
        app.onNode(hasText("Ask") and hasClickAction()).performClick()
        app.onNodeWithText("Open Clock for a 600-second timer.").assertExists()
        app.onNodeWithText("Pause Vani").performClick()
        app.onNodeWithText("Vani is paused").assertExists()
        app.onNodeWithText("Review Android action").assertDoesNotExist()

        app.onNode(toggle).performClick()
        app.onNodeWithText("Review Android action").assertDoesNotExist()
    }
}
