package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PcmPlaybackTest {
    @Test
    fun supportsPartialWritesAndDistinguishesQueuedFromPlayedAudio() {
        val output = FakeOutput(2, 0, 2)
        val playback = PcmPlayback()
        val token = playback.start(output)
        val frame = shortArrayOf(1, 2, 3, 4)
        assertEquals(2, playback.write(token, frame, 0))
        assertEquals(0, playback.write(token, frame, 2))
        assertEquals(2, playback.write(token, frame, 2))
        assertEquals(listOf(1, 2, 3, 4), output.queued)
        assertFalse(playback.isDrained(token))
        output.playedSamples = 4
        assertTrue(playback.isDrained(token))
        playback.close()
    }

    @Test
    fun discardsQueuedAudioAndRejectsLateWritesAfterInterruption() {
        val playback = PcmPlayback()
        val old = FakeOutput(1)
        val oldToken = playback.start(old)
        val frame = shortArrayOf(7)
        playback.write(oldToken, frame)
        playback.close()
        assertEquals(1, old.discards)
        assertEquals(1, old.closes)
        assertTrue(old.queued.isEmpty())

        val replacement = FakeOutput(1)
        val newToken = playback.start(replacement)
        assertNull(playback.write(oldToken, frame))
        assertFalse(playback.isDrained(oldToken))
        assertEquals(1, playback.write(newToken, frame))
        assertEquals(listOf(7), replacement.queued)
        playback.close()
    }

    @Test
    fun releasesAnOutputThatReportsAWriteFailure() {
        val playback = PcmPlayback()
        val output = FakeOutput(-6)
        val token = playback.start(output)
        assertThrows(IllegalStateException::class.java) {
            playback.write(token, shortArrayOf(1))
        }
        assertEquals(1, output.discards)
        assertEquals(1, output.closes)
        assertNull(playback.write(token, shortArrayOf(1)))
    }

    private class FakeOutput(vararg writes: Int) : PcmOutput {
        private val counts = writes.iterator()
        val queued = mutableListOf<Int>()
        var discards = 0
        var closes = 0
        override var playedSamples = 0L
        override fun start() = Unit
        override fun write(samples: ShortArray, offset: Int): Int {
            val size = counts.nextInt()
            repeat(size.coerceAtLeast(0)) { queued.add(samples[offset + it].toInt()) }
            return size
        }

        override fun discard() {
            discards++
            queued.clear()
        }

        override fun close() { closes++ }
    }
}
