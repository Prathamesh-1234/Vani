package com.vani.assistant

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class AnswerStallWatchdogTest {
    @Test
    fun stopsAfterOneFullIntervalWithNoProgress() = runBlocking {
        var elapsedMs = 0L
        val waits = mutableListOf<Long>()
        awaitLocalAnswerStall(
            now = { elapsedMs },
            pause = { waits.add(it); elapsedMs += it },
            lastProgress = { 0L },
        )
        assertEquals(listOf(LOCAL_ANSWER_TIMEOUT_MS), waits)
    }

    @Test
    fun freshChunksExtendTheWatchdog() = runBlocking {
        var elapsedMs = 0L
        var lastChunkMs = 0L
        val waits = mutableListOf<Long>()
        awaitLocalAnswerStall(
            now = { elapsedMs },
            pause = {
                waits.add(it)
                if (waits.size == 1) lastChunkMs = 60_000L
                elapsedMs += it
            },
            lastProgress = { lastChunkMs },
        )
        assertEquals(listOf(LOCAL_ANSWER_TIMEOUT_MS, 60_000L), waits)
        assertEquals(LOCAL_ANSWER_TIMEOUT_MS + lastChunkMs, elapsedMs)
    }
}
