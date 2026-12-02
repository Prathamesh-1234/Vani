package com.vani.assistant

/** Run one foreground command on the capture worker. Timeout and cancellation are caller-owned. */
class RecordedCommand(private val recognizer: StreamingRecognizer) {
    fun decode(openInput: () -> PcmInput, isActive: () -> Boolean): Transcript? =
        recognizer.open().use { utterance ->
            var endpoint = false
            PcmCaptureLoop(samplesPerRead = 320).capture(openInput(), { isActive() && !endpoint }) { samples, format ->
                utterance.accept(samples, format)
                endpoint = utterance.endpoint
            }
            if (isActive()) utterance.finish() else null
        }
}
