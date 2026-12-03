package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EarlySpokenReplyTest {
    @Test
    fun queuesCompleteOpeningAndRemainingTextOnce() {
        val spoken = mutableListOf<String>()
        val reply = EarlySpokenReply { spoken.add(it) }
        reply.update("  Solar panels turn sunlight into electricity.")
        assertTrue(spoken.isEmpty())
        reply.update("  Solar panels turn sunlight into electricity. They")
        reply.update("  Solar panels turn sunlight into electricity. They use")
        assertEquals(listOf("Solar panels turn sunlight into electricity."), spoken)
        assertTrue(reply.finish("Solar panels turn sunlight into electricity. They use photovoltaic cells."))
        assertEquals(listOf("Solar panels turn sunlight into electricity.", "They use photovoltaic cells."), spoken)
    }

    @Test
    fun shortOrUnqueuedOpeningIsSpokenWithFinalAnswer() {
        val attempts = mutableListOf<String>()
        val reply = EarlySpokenReply { attempts.add(it); attempts.size > 1 }
        reply.update("Yes. Solar panels work.")
        assertTrue(attempts.isEmpty())
        reply.update("Solar panels turn sunlight into electricity. They")
        assertTrue(reply.finish("Solar panels turn sunlight into electricity. They use cells."))
        assertEquals(listOf("Solar panels turn sunlight into electricity.", "Solar panels turn sunlight into electricity. They use cells."), attempts)
    }
}
