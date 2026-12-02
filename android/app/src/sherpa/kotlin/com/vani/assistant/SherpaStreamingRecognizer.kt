package com.vani.assistant

import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.File

/** Use the recognizer and its streams on one worker. Close the session before the recognizer. */
class SherpaStreamingRecognizer(
    encoder: File,
    decoder: File,
    joiner: File,
    tokens: File,
    private val languageTag: String,
) : StreamingRecognizer, AutoCloseable {
    private val recognizer: OnlineRecognizer
    private var closed = false
    private var active: Utterance? = null

    init {
        require(listOf(encoder, decoder, joiner, tokens).all { it.isFile && it.canRead() }) {
            "The configured sherpa-onnx model files are missing or unreadable."
        }
        recognizer = OnlineRecognizer(
            config = OnlineRecognizerConfig(
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder.absolutePath,
                        decoder.absolutePath,
                        joiner.absolutePath,
                    ),
                    tokens = tokens.absolutePath,
                    numThreads = 2,
                    modelType = "zipformer2",
                ),
            ),
        )
    }

    override fun open(): StreamingUtterance {
        check(!closed && active == null)
        return Utterance(recognizer.createStream()).also { active = it }
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            active?.close()
        } finally {
            recognizer.release()
        }
    }

    private inner class Utterance(private val stream: OnlineStream) : StreamingUtterance {
        private var finished = false

        override fun accept(samples: ShortArray, format: PcmFormat) {
            check(active === this && !finished)
            require(format == PcmFormat(16_000, 1))
            stream.acceptWaveform(FloatArray(samples.size) { samples[it] / 32768f }, format.sampleRateHz)
            decodeAvailable()
        }

        override val endpoint: Boolean
            get() = active === this && !finished && recognizer.isEndpoint(stream)

        override fun finish(): Transcript {
            check(active === this && !finished)
            finished = true
            // Give the transducer trailing context for the last incomplete chunk.
            stream.acceptWaveform(FloatArray(4_800), 16_000)
            stream.inputFinished()
            decodeAvailable()
            return Transcript(recognizer.getResult(stream).text.trim(), languageTag)
        }

        override fun close() {
            if (active !== this) return
            active = null
            stream.release()
        }

        private fun decodeAvailable() {
            while (recognizer.isReady(stream)) recognizer.decode(stream)
        }
    }
}
