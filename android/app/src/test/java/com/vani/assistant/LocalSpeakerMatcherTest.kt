package com.vani.assistant

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class LocalSpeakerMatcherTest {
    private val format = PcmFormat(16_000, 1)
    private val samples = shortArrayOf(100)
    private val first = SpeakerProfile("first", floatArrayOf(1f, 0f))
    private val second = SpeakerProfile("second", floatArrayOf(0f, 1f))

    @Test
    fun recognizesOnlyConfidentAndDistinctAttribution() = runBlocking {
        assertEquals(SpeakerMatch.Enrolled("first"), matcher(floatArrayOf(8f, 0.1f), first, second).match(samples, format))
        assertEquals(SpeakerMatch.Unknown, matcher(floatArrayOf(-1f, -1f), first, second).match(samples, format))
        assertEquals(SpeakerMatch.Unknown, matcher(floatArrayOf(1f, 0f), first, first.copy(id = "close")).match(samples, format))
    }

    @Test
    fun missingOrInvalidProfilesDoNotProduceIdentity() = runBlocking {
        val none = LocalSpeakerMatcher(SpeakerEmbeddingSource { _, _ -> error("Should not extract") }, { emptyList() }, 0.8, 0.1)
        assertEquals(SpeakerMatch.Unknown, none.match(samples, format))
        assertEquals(SpeakerMatch.Unknown, matcher(null, first).match(samples, format))
        assertEquals(SpeakerMatch.Unknown, matcher(floatArrayOf(Float.NaN, 0f), first).match(samples, format))
        assertEquals(SpeakerMatch.Unknown, matcher(floatArrayOf(1f), first).match(samples, format))
    }

    private fun matcher(input: FloatArray?, vararg enrolled: SpeakerProfile): LocalSpeakerMatcher =
        LocalSpeakerMatcher(SpeakerEmbeddingSource { _, _ -> input }, { enrolled.toList() }, 0.8, 0.1)
}
