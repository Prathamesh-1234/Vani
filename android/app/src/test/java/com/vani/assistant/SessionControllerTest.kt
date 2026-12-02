package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionControllerTest {
    @Test
    fun interruptedTurnsAndLateCallbacksCannotSpeakOrChangeTheNewTurn() {
        val audio = FakeAudio()
        val session = SessionController(audio)
        session.start()
        val canceled = session.beginTurn()
        session.interrupt()
        val first = session.beginTurn()
        session.respond(canceled, "stale")
        session.respond(first, "first")
        val oldFinish = audio.finished
        session.interrupt()
        val second = session.beginTurn()
        session.respond(second, "second")
        oldFinish?.invoke()
        assertEquals(SessionState.Speaking, session.state)
        assertEquals(listOf("first", "second"), audio.spoken)
        audio.finished?.invoke()
        assertEquals(SessionState.Listening, session.state)
        session.stop()
        assertEquals(SessionState.Idle, session.state)
        assertEquals(false, audio.capturing)
        assertEquals(3, audio.playbackStops)
    }

    private class FakeAudio : SessionAudio {
        var capturing = false
        var playbackStops = 0
        val spoken = mutableListOf<String>()
        var finished: (() -> Unit)? = null

        override fun startCapture() { capturing = true }
        override fun stopCapture() { capturing = false }
        override fun speak(text: String, onFinished: () -> Unit) {
            spoken.add(text)
            finished = onFinished
        }
        override fun stopPlayback() { playbackStops++ }
    }
}
