package com.vani.assistant

interface PcmOutput : AutoCloseable {
    fun start()
    /** Returns the number of samples queued, zero for backpressure, or a negative error code. */
    fun write(samples: ShortArray, offset: Int): Int
    fun discard()
    val playedSamples: Long
}

/** Own all operations on one playback dispatcher. Callers retry partial writes without buffering here. */
class PcmPlayback : AutoCloseable {
    private var generation = 0L
    private var output: PcmOutput? = null
    private var queuedSamples = 0L

    fun start(next: PcmOutput): Long {
        try {
            close()
            next.start()
        } catch (failure: RuntimeException) {
            next.close()
            throw failure
        }
        output = next
        queuedSamples = 0
        return generation
    }

    /** Returns null when the caller's utterance has already been canceled or replaced. */
    fun write(token: Long, samples: ShortArray, offset: Int = 0): Int? {
        val active = output ?: return null
        if (token != generation) return null
        require(offset in 0..samples.size)
        if (offset == samples.size) return 0
        val written = active.write(samples, offset)
        if (written !in 0..samples.size - offset) {
            close()
            error("PCM output write failed ($written).")
        }
        queuedSamples += written
        return written
    }

    fun isDrained(token: Long): Boolean =
        token == generation && output?.let { it.playedSamples >= queuedSamples } == true

    override fun close() {
        generation++
        val previous = output ?: return
        output = null
        try {
            previous.discard()
        } finally {
            previous.close()
        }
    }
}
