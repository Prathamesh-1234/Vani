package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantPowerTest {
    @Test
    fun pauseIsSynchronousSharedAndOnlyNotifiedOnce() {
        val persisted = mutableListOf<Boolean>()
        val home = mutableListOf<Boolean>()
        val headset = mutableListOf<Boolean>()
        val power = AssistantPower(true) { persisted.add(it) }
        power.observe { home.add(it) }
        val registration = power.observe { headset.add(it) }

        power.setEnabled(false)
        power.setEnabled(false)
        assertFalse(power.enabled)
        assertEquals(listOf(false), persisted)
        assertEquals(listOf(false), home)
        assertEquals(listOf(false), headset)

        registration.close()
        power.setEnabled(true)
        assertTrue(power.enabled)
        assertEquals(listOf(false, true), persisted)
        assertEquals(listOf(false, true), home)
        assertEquals(listOf(false), headset)
    }
}
