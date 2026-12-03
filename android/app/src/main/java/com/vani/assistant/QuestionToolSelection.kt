package com.vani.assistant

import java.util.Locale

private val actionVerb = Regex(
    "\\b(?:add|book|call|choose|create|dial|draft|find|navigate|open|pick|remind|remember|save|schedule|send|set|show|start|take|text)\\b",
)
private val explanatoryQuestion = Regex(
    "^(?:explain|describe|tell me about|how (?:does|do|did|can|could|should)\\b|(?:what|why|where|when|who) (?:is|are|was|were|does|did)\\b)",
)
private val personalCalendarQuestion = Regex("\\b(?:my|personal) (?:calendar|schedule|appointments?)\\b")
private val navigationQuestion = Regex("^(?:how (?:do|can) i get to|where can i find) ")
private val organizerTerms = Regex("\\b(?:appointment|calendar|event|meeting|note|remember|schedule)\\b")
private val communicationTerms = Regex("\\b(?:call|contact|dial|message|sms|text)\\b")
private val navigationTerms = Regex("\\b(?:directions|map|maps|navigate|navigation|route)\\b")
private val deviceTerms = Regex("\\b(?:alarm|camera|clock|countdown|photo|settings|timer)\\b")

/** Long tool schemas are only attached to requests that plausibly need their delegate. */
internal fun androidToolsFor(question: String): List<DeviceCapability> {
    val normalized = question.trim().lowercase(Locale.ROOT)
    val calendarQuestion = personalCalendarQuestion.containsMatchIn(normalized)
    val directionsQuestion = navigationQuestion.containsMatchIn(normalized)
    if (explanatoryQuestion.containsMatchIn(normalized) && !calendarQuestion && !directionsQuestion) {
        return emptyList()
    }
    if (!actionVerb.containsMatchIn(normalized) && !calendarQuestion && !directionsQuestion) return emptyList()

    return DeviceCapability.entries.filter { tool ->
        when (tool.owner) {
            DeviceAgent.Organizer -> calendarQuestion || organizerTerms.containsMatchIn(normalized)
            DeviceAgent.Communication -> communicationTerms.containsMatchIn(normalized)
            DeviceAgent.Navigation -> directionsQuestion || navigationTerms.containsMatchIn(normalized)
            DeviceAgent.Device -> deviceTerms.containsMatchIn(normalized)
        }
    }
}
