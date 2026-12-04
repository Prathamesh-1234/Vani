package com.vani.assistant

interface PcmInput : AutoCloseable {
    val format: PcmFormat
    fun start()
    /** Reads samples into the buffer. Zero means no samples yet. Negative values signal a device error. */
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
                check(count in 0..buffer.size) { "PCM read failed ($count)." }
                if (count == 0) {
                    Thread.sleep(10)
                } else {
                    onFrame(buffer.copyOf(count), source.format)
                }
            }
        }
    }
}
