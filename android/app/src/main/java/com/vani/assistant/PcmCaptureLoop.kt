package com.vani.assistant

interface PcmInput : AutoCloseable {
    val format: PcmFormat
    fun start()
    /** Blocking read into the supplied buffer. Negative values signal a device error. */
    fun read(samples: ShortArray): Int
}

/** Run on an audio worker. Frame callbacks consume data synchronously, keeping buffering bounded. */
class PcmCaptureLoop(private val samplesPerRead: Int) {
    init {
        require(samplesPerRead > 0)
    }

    fun capture(
        input: PcmInput,
        isActive: () -> Boolean,
        onFrame: (ShortArray, PcmFormat) -> Unit,
    ) {
        input.use { source ->
            if (!isActive()) return
            source.start()
            val buffer = ShortArray(samplesPerRead)
            while (isActive()) {
                val count = source.read(buffer)
                if (!isActive()) break
                check(count in 1..buffer.size) { "PCM read failed ($count)." }
                onFrame(buffer.copyOf(count), source.format)
            }
        }
    }
}
