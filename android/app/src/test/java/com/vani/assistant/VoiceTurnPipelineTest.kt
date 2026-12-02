package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceTurnPipelineTest {
    @Test
    fun simulatedFollowUpStopsPlaybackAndIgnoresCanceledRecognitionAndModelResults() {
        val audio = FakeAudio()
        val replies = FakeReplies()
        val pipeline = VoiceTurnPipeline(audio, CalculatorRouter(), replies)
        assertNull(pipeline.speechStarted())
        pipeline.start()
        val first = requireNotNull(pipeline.speechStarted())
        pipeline.transcriptFinal(first, Transcript("Explain magnets", "en"))
        assertEquals(SessionState.Thinking, pipeline.state)

        val followUp = requireNotNull(pipeline.speechStarted())
        assertEquals(1, replies.cancellations)
        replies.complete?.invoke("stale generated answer")
        pipeline.transcriptFinal(first, Transcript("12 + 5", "en"))
        pipeline.transcriptFinal(followUp, Transcript("18 percent of 740", "en"))
        assertEquals(listOf("133.2"), audio.spoken)
        assertEquals(SessionState.Speaking, pipeline.state)

        val finish = audio.finished
        val interruption = requireNotNull(pipeline.speechStarted())
        pipeline.transcriptFinal(interruption, Transcript("6 / 0", "en"))
        finish?.invoke()
        assertEquals(SessionState.Speaking, pipeline.state)
        assertEquals(listOf("133.2", "Cannot divide by zero."), audio.spoken)
        assertEquals(2, audio.stops)
        assertEquals(1, replies.requests)

        pipeline.stop()
        audio.finished?.invoke()
        assertEquals(SessionState.Idle, pipeline.state)
        assertEquals(false, audio.capturing)
    }

    private class FakeReplies : ReplyEngine {
        var requests = 0
        var cancellations = 0
        var complete: ((String) -> Unit)? = null

        override fun request(transcript: Transcript, complete: (String) -> Unit): AutoCloseable {
            requests++
            this.complete = complete
            return AutoCloseable { cancellations++ }
        }
    }

    private class FakeAudio : SessionAudio {
        val spoken = mutableListOf<String>()
        var capturing = false
        var finished: (() -> Unit)? = null
        var stops = 0

        override fun startCapture() { capturing = true }
        override fun stopCapture() { capturing = false }
        override fun speak(text: String, onFinished: () -> Unit) {
            spoken.add(text)
            finished = onFinished
        }
        override fun stopPlayback() { stops++ }
    }
}
