package com.vani.assistant

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PcmCaptureLoopTest {
    @Test
    fun copiesOnlyReadSamplesAndReleasesCaptureWhenCanceled() {
        val input = FakeInput(listOf(2, 1))
        var active = true
        val frames = mutableListOf<ShortArray>()
        PcmCaptureLoop(4).capture(input, { active }) { samples, format ->
            frames.add(samples)
            assertEquals(PcmFormat(16_000, 1), format)
            if (frames.size == 2) active = false
        }
        assertArrayEquals(shortArrayOf(1, 2), frames[0])
        assertArrayEquals(shortArrayOf(3), frames[1])
        assertEquals(1, input.closed)
    }

    @Test
    fun releasesMicrophoneIfTheInputFails() {
        val input = FakeInput(listOf(-6))
        assertThrows(IllegalStateException::class.java) {
            PcmCaptureLoop(4).capture(input, { true }) { _, _ -> error("No frame expected") }
        }
        assertEquals(1, input.closed)
    }

    @Test
    fun silentInputStillAllowsCancellationAndReleasesTheMicrophone() {
        val input = FakeInput(listOf(0, 0))
        PcmCaptureLoop(4).capture(input, { input.numberOfReads < 2 }) { _, _ ->
            error("An empty read must not produce an audio frame")
        }
        assertEquals(2, input.numberOfReads)
        assertEquals(1, input.closed)
    }

    @Test
    fun dropsAudioReturnedAfterCancellation() {
        val input = FakeInput(listOf(2))
        var delivered = 0
        PcmCaptureLoop(4).capture(input, { input.numberOfReads == 0 }) { _, _ -> delivered++ }
        assertEquals(0, delivered)
        assertEquals(1, input.closed)
    }

    private class FakeInput(private val counts: List<Int>) : PcmInput {
        override val format = PcmFormat(16_000, 1)
        var closed = 0
        var numberOfReads = 0
        override fun start() = Unit
        override fun read(samples: ShortArray): Int {
            val count = counts[numberOfReads++]
            repeat(count.coerceAtLeast(0)) { samples[it] = ((numberOfReads - 1) * 2 + it + 1).toShort() }
            return count
        }
        override fun close() { closed++ }
    }
}
