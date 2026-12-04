package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class MemoryRecallTest {
    private val coffee = SavedMemory("coffee", "My coffee order is espresso.", Instant.EPOCH)
    private val passport = SavedMemory("passport", "My passport is in the blue drawer.", Instant.EPOCH)

    @Test
    fun recallCommandsRouteLocallyAndKeepSaveCommandsSeparate() {
        val router = InformationRouter()
        assertEquals(InformationRequest.Recall("coffee"), router.route("What do you remember about coffee?"))
        assertEquals(InformationRequest.Recall(null), router.route("Show my saved memories"))
        assertTrue(router.route("Remember: My coffee order is espresso") is InformationRequest.UseAndroid)
        assertNull(memoryRequest("What is the capital of Japan?"))
    }

    @Test
    fun personalQuestionsRecallMatchingNotesAndKeepUnrelatedNotesOut() {
        val location = "Where did I put my passport?"
        assertEquals(InformationRequest.Recall("passport", location), InformationRouter().route(location))
        val question = "What is my coffee order?"
        assertEquals(InformationRequest.Recall("coffee order", question), memoryRequest(question))
        assertEquals(listOf(coffee), recalledMemories(listOf(passport, coffee), "coffee order", personal = true))
        assertEquals(listOf(passport), recalledMemories(listOf(coffee, passport), "passport", personal = true))
        assertTrue(recalledMemories(listOf(passport), "coffee order", personal = true).isEmpty())
    }
}
