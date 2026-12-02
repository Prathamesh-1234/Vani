package com.vani.assistant

enum class SessionState { Idle, Listening, Thinking, Speaking }

interface SessionAudio {
    fun startCapture()
    fun stopCapture()
    fun speak(text: String, onFinished: () -> Unit)
    fun stopPlayback()
}

/** Call on one serialized dispatcher, including audio and inference callbacks. */
class SessionController(
    private val audio: SessionAudio,
    private val onStateChanged: (SessionState) -> Unit = {},
) {
    var state = SessionState.Idle
        private set
    private var turn = 0L

    fun start() {
        if (state != SessionState.Idle) return
        audio.startCapture()
        update(SessionState.Listening)
    }

    fun beginTurn(): Long {
        check(state == SessionState.Listening)
        update(SessionState.Thinking)
        return ++turn
    }

    fun respond(turnId: Long, text: String) {
        if (turnId != turn || state != SessionState.Thinking) return
        update(SessionState.Speaking)
        audio.speak(text) {
            if (turnId == turn && state == SessionState.Speaking) update(SessionState.Listening)
        }
    }

    fun interrupt() {
        if (state != SessionState.Thinking && state != SessionState.Speaking) return
        turn++
        audio.stopPlayback()
        update(SessionState.Listening)
    }

    fun stop() {
        if (state == SessionState.Idle) return
        turn++
        audio.stopPlayback()
        audio.stopCapture()
        update(SessionState.Idle)
    }

    private fun update(next: SessionState) {
        state = next
        onStateChanged(next)
    }
}
