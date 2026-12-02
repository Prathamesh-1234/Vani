package com.vani.assistant

import android.content.res.AssetManager
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig

/** Use on one background worker. Model provisioning is separate from the ASR lab. */
class SherpaSpeakerEmbeddingSource(
    assets: AssetManager,
    modelAsset: String,
) : SpeakerEmbeddingSource, AutoCloseable {
    private val extractor = SpeakerEmbeddingExtractor(
        assets,
        SpeakerEmbeddingExtractorConfig(model = modelAsset, numThreads = 2, provider = "cpu"),
    )
    private var closed = false

    override suspend fun extract(samples: ShortArray, format: PcmFormat): FloatArray? {
        check(!closed)
        if (format != PcmFormat(16_000, 1) || samples.isEmpty()) return null
        val stream = extractor.createStream()
        try {
            stream.acceptWaveform(FloatArray(samples.size) { samples[it] / 32768f }, format.sampleRateHz)
            stream.inputFinished()
            if (!extractor.isReady(stream)) return null
            return extractor.compute(stream)
        } finally {
            stream.release()
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        extractor.release()
    }
}
