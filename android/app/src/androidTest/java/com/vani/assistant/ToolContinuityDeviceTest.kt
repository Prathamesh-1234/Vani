package com.vani.assistant

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ToolContinuityDeviceTest {
    @get:Rule val app = createAndroidComposeRule<LocalToolsActivity>()
    private var originalPower = true

    @Before
    fun enable() = app.runOnIdle {
        val power = (app.activity.application as VaniApplication).power
        originalPower = power.enabled
        power.setEnabled(true)
    }

    @After
    fun restore() = app.runOnIdle {
        (app.activity.application as VaniApplication).power.setEnabled(originalPower)
    }

    @Test
    fun noteDraftSurvivesBackgroundAndRecreationButClearsOnPause() {
        val note = app.onNode(hasSetTextAction() and hasText("Note"))
        note.performTextReplacement("Unsaved continuity fixture")
        app.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        app.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        app.onNodeWithText("Unsaved continuity fixture").assertExists()
        app.activityRule.scenario.recreate()
        app.onNodeWithText("Unsaved continuity fixture").assertExists()
        val power = (app.activity.application as VaniApplication).power
        app.runOnIdle { power.setEnabled(false); power.setEnabled(true) }
        app.onNodeWithText("Unsaved continuity fixture").assertDoesNotExist()
    }

    @Test
    fun calendarDraftSurvivesRecreation() {
        app.onNode(hasText("Calendar") and hasClickAction()).performClick()
        app.onNode(hasSetTextAction() and hasText("Event title")).performTextReplacement("Calendar continuity fixture")
        app.activityRule.scenario.recreate()
        app.onNodeWithText("Calendar continuity fixture").assertExists()
        app.onNodeWithText("Review in Calendar").assertExists()
    }
}
