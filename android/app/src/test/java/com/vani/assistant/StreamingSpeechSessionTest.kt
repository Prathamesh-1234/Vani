package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingSpeechSessionTest {
    @Test
    fun deliversFinalTranscriptFromChunkedAudioToCalculatorAndClosesStream() {
        val decoder = FakeUtterance()
        val spoken = mutableListOf<String>()
        val audio = object : SessionAudio {
            override fun startCapture() = Unit
            override fun stopCapture() = Unit
            override fun stopPlayback() = Unit
            override fun speak(text: String, onFinished: () -> Unit) {
                spoken.add(text)
                onFinished()
            }
        }
        val turns = VoiceTurnPipeline(audio, CalculatorRouter(), ReplyEngine { _, _ ->
            error("A calculator request must not call the model")
        })
        StreamingSpeechSession(StreamingRecognizer { decoder }, turns).use { session ->
            val format = PcmFormat(16_000, 1)
            session.start()
            session.accept(shortArrayOf(9), format)
            session.speechStarted()
            session.accept(shortArrayOf(1, 2), format)
            assertTrue(spoken.isEmpty())
            session.accept(shortArrayOf(3, 4), format)
            session.accept(shortArrayOf(9), format)
            assertEquals(listOf(1, 2, 3, 4), decoder.samples)
            assertEquals(listOf("133.2"), spoken)
            assertEquals(1, decoder.closes)
        }
        assertEquals(SessionState.Idle, turns.state)
    }

    private class FakeUtterance : StreamingUtterance {
        val samples = mutableListOf<Int>()
        var closes = 0
        override fun accept(samples: ShortArray, format: PcmFormat) {
            assertEquals(PcmFormat(16_000, 1), format)
            this.samples.addAll(samples.map(Short::toInt))
        }
        override val endpoint: Boolean get() = samples.size == 4
        override fun finish() = Transcript("WHAT IS EIGHTEEN PER CENT OF SEVEN HUNDRED AND FORTY", "en")
        override fun close() { closes++ }
    }
}
