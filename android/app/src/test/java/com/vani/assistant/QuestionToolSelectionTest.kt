package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionToolSelectionTest {
    @Test
    fun factualQuestionsCarryNoAndroidToolSchemas() {
        assertTrue(androidToolsFor("What is the capital of Japan? Give just the city name.").isEmpty())
        assertTrue(androidToolsFor("How does a camera work?").isEmpty())
        assertTrue(androidToolsFor("Explain how people schedule meetings efficiently").isEmpty())
    }

    @Test
    fun actionsAdvertiseOnlyTheRelevantDelegates() {
        assertEquals(listOf(DeviceCapability.DIRECTIONS), androidToolsFor("Please open directions to Delhi Station"))
        assertTrue(DeviceCapability.SET_TIMER in androidToolsFor("Could you start a countdown for ninety seconds?"))
        assertTrue(DeviceCapability.CALENDAR_TODAY in androidToolsFor("What is on my calendar?"))
        assertTrue(DeviceCapability.DRAFT_SMS in androidToolsFor("Draft a message to 1234567"))
        assertEquals(listOf(DeviceCapability.DIRECTIONS), androidToolsFor("How do I get to Delhi Station?"))
    }
}
