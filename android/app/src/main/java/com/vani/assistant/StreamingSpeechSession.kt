package com.vani.assistant

interface StreamingUtterance : AutoCloseable {
    fun accept(samples: ShortArray, format: PcmFormat)
    val endpoint: Boolean
    fun finish(): Transcript
}

fun interface StreamingRecognizer {
    fun open(): StreamingUtterance
}

/** Call on the same serialized audio dispatcher as the turn pipeline. */
class StreamingSpeechSession(
    private val recognizer: StreamingRecognizer,
    private val turns: VoiceTurnPipeline,
) : AutoCloseable {
    private data class Active(val token: Long, val utterance: StreamingUtterance)

    private var active: Active? = null

    fun start() = turns.start()

    /** Called for a user-speech onset, before forwarding its first PCM frame. */
    fun speechStarted() {
        discardUtterance()
        val token = turns.speechStarted() ?: return
        active = Active(token, recognizer.open())
    }

    fun accept(samples: ShortArray, format: PcmFormat) {
        val current = active ?: return
        try {
            current.utterance.accept(samples, format)
            if (current.utterance.endpoint) finishUtterance()
        } catch (failure: RuntimeException) {
            discardUtterance()
            throw failure
        }
    }

    fun finishUtterance() {
        val current = active ?: return
        active = null
        val transcript = current.utterance.use { it.finish() }
        turns.transcriptFinal(current.token, transcript)
    }

    override fun close() {
        try {
            discardUtterance()
        } finally {
            turns.stop()
        }
    }

    private fun discardUtterance() {
        val previous = active
        active = null
        previous?.utterance?.close()
    }
}
