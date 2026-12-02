package com.vani.assistant

import kotlin.math.sqrt

data class SpeakerProfile(val id: String, val embedding: FloatArray)

/** Returns no embedding for insufficient or unsuitable input. */
fun interface SpeakerEmbeddingSource {
    suspend fun extract(samples: ShortArray, format: PcmFormat): FloatArray?
}

/**
 * Attribution only. The supplied profile list must be scoped to the active owner and include
 * only explicitly enrolled profiles built with the same model.
 */
class LocalSpeakerMatcher(
    private val source: SpeakerEmbeddingSource,
    private val profiles: suspend () -> List<SpeakerProfile>,
    private val threshold: Double,
    private val minimumMargin: Double,
) : SpeakerMatcher {
    init {
        require(threshold in 0.0..1.0)
        require(minimumMargin in 0.0..1.0)
    }

    override suspend fun match(samples: ShortArray, format: PcmFormat): SpeakerMatch {
        val enrolled = profiles()
        if (enrolled.isEmpty()) return SpeakerMatch.Unknown
        val input = source.extract(samples, format) ?: return SpeakerMatch.Unknown
        val ranked = enrolled.mapNotNull { profile ->
            cosine(input, profile.embedding)?.let { score -> profile.id to score }
        }.sortedByDescending { it.second }
        val (id, score) = ranked.firstOrNull() ?: return SpeakerMatch.Unknown
        val second = ranked.getOrNull(1)?.second
        return if (score >= threshold && (second == null || score - second > minimumMargin)) {
            SpeakerMatch.Enrolled(id)
        } else {
            SpeakerMatch.Unknown
        }
    }

    private fun cosine(left: FloatArray, right: FloatArray): Double? {
        if (left.size != right.size || left.isEmpty()) return null
        var dot = 0.0
        var leftSquares = 0.0
        var rightSquares = 0.0
        for (index in left.indices) {
            val a = left[index].toDouble()
            val b = right[index].toDouble()
            if (!a.isFinite() || !b.isFinite()) return null
            dot += a * b
            leftSquares += a * a
            rightSquares += b * b
        }
        if (leftSquares == 0.0 || rightSquares == 0.0) return null
        return (dot / sqrt(leftSquares * rightSquares)).coerceIn(-1.0, 1.0)
    }
}
