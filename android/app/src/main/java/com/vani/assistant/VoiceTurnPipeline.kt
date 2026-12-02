package com.vani.assistant

/** Recognition and reply callbacks must be dispatched on the same thread as the session. */
fun interface ReplyEngine {
    fun request(transcript: Transcript, complete: (String) -> Unit): AutoCloseable
}

class VoiceTurnPipeline(
    audio: SessionAudio,
    private val calculator: CalculatorRouter,
    private val replies: ReplyEngine,
    onStateChanged: (SessionState) -> Unit = {},
) {
    private val session = SessionController(audio, onStateChanged)
    private var nextUtterance = 0L
    private var currentUtterance: Long? = null
    private var pendingReply: AutoCloseable? = null

    val state: SessionState get() = session.state

    fun start() = session.start()

    /** Called for detected user speech, after echo filtering. */
    fun speechStarted(): Long? {
        if (state == SessionState.Idle) return null
        val token = ++nextUtterance
        currentUtterance = token
        session.interrupt()
        cancelReply()
        return token
    }

    fun transcriptFinal(token: Long, transcript: Transcript) {
        if (token != currentUtterance || state != SessionState.Listening) return
        currentUtterance = null
        if (transcript.text.isBlank()) return
        val turn = session.beginTurn()
        val calculation = calculator.tryAnswer(transcript.text)
        if (calculation != null) {
            val speech = when (calculation) {
                is ToolResult.Answer -> calculation.spoken
                is ToolResult.Rejected -> calculation.reason
                ToolResult.ConfirmationRequired -> error("Calculator never requires confirmation")
            }
            session.respond(turn, speech)
            return
        }

        val request = replies.request(transcript) { response ->
            session.respond(turn, response)
        }
        // The engine may finish synchronously.
        if (state == SessionState.Thinking) pendingReply = request else request.close()
    }

    fun stop() {
        currentUtterance = null
        session.stop()
        cancelReply()
    }

    private fun cancelReply() {
        val previous = pendingReply
        pendingReply = null
        previous?.close()
    }
}
