package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecordedCommandTest {
    @Test
    fun endpointReleasesMicrophoneBeforeReturningFinalTranscript() {
        val source = FakeInput()
        val utterance = FakeUtterance { assertEquals(1, source.closes) }
        val result = RecordedCommand { utterance }.decode({ source }, { true })

        assertEquals(Transcript("six plus two", "en"), result)
        assertEquals(1, source.reads)
        assertEquals(1, source.closes)
        assertEquals(1, utterance.closes)
    }

    @Test
    fun cancellationDiscardsPartialAudioWithoutFinalizing() {
        val source = FakeInput()
        val utterance = FakeUtterance { error("Canceled audio must not be finalized.") }
        val result = RecordedCommand { utterance }.decode({ source }, { source.reads == 0 })

        assertNull(result)
        assertEquals(1, source.closes)
        assertEquals(1, utterance.closes)
    }

    private class FakeInput : PcmInput {
        override val format = PcmFormat(16_000, 1)
        var reads = 0
        var closes = 0
        override fun start() = Unit
        override fun read(samples: ShortArray): Int {
            reads++
            return 1
        }
        override fun close() { closes++ }
    }

    private class FakeUtterance(private val onFinish: () -> Unit) : StreamingUtterance {
        var closes = 0
        override var endpoint = false
            private set
        override fun accept(samples: ShortArray, format: PcmFormat) {
            endpoint = true
        }
        override fun finish(): Transcript {
            onFinish()
            return Transcript("six plus two", "en")
        }
        override fun close() { closes++ }
    }
}
