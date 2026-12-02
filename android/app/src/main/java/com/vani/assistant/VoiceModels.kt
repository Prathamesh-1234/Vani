package com.vani.assistant

data class PcmFormat(val sampleRateHz: Int, val channels: Int)

data class Transcript(val text: String, val languageTag: String?)

interface SpeechRecognizer {
    suspend fun recognize(samples: ShortArray, format: PcmFormat): Transcript
}

interface LocalInference {
    suspend fun reply(transcript: Transcript): ToolResult
}

sealed interface SpeakerMatch {
    data class Enrolled(val profileId: String) : SpeakerMatch
    data object Unknown : SpeakerMatch
}

interface SpeakerMatcher {
    suspend fun match(samples: ShortArray, format: PcmFormat): SpeakerMatch
}
