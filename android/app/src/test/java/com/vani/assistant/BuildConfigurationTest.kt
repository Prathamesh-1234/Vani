package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class BuildConfigurationTest {
    @Test
    fun applicationIdMatchesTheVaniNamespace() {
        assertEquals("com.vani.assistant", BuildConfig.APPLICATION_ID)
    }
}
