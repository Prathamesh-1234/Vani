package com.vani.assistant

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CalculatorDeviceTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    @Test
    fun displaysResultAndInvalidInputFeedback() {
        val field = app.onNode(hasSetTextAction())
        field.performTextReplacement("18% of 740")
        app.onNodeWithText("Calculate").performClick()
        app.onNodeWithText("133.2").assertIsDisplayed()
        field.performTextReplacement("6 / 0")
        app.onNodeWithText("Calculate").performClick()
        app.onNodeWithText("Cannot divide by zero.").assertIsDisplayed()
    }
}
