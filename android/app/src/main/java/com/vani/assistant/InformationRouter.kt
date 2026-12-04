package com.vani.assistant

import java.time.Clock
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

sealed interface InformationRequest {
    data class Direct(val text: String) : InformationRequest
    data class Explain(val question: String) : InformationRequest
    data class Weather(val city: String) : InformationRequest
    data class OpenApp(val handoff: AppHandoff) : InformationRequest
    data class FindInstalledApp(val name: String) : InformationRequest
    data class Recall(val topic: String?, val fallbackQuestion: String? = null) : InformationRequest
    data class Live(val query: String) : InformationRequest
    data class Workflow(val calls: List<ModelToolCall>) : InformationRequest
    data class UseAndroid(val call: ModelToolCall) : InformationRequest
}

class InformationRouter(
    private val calculator: CalculatorRouter = CalculatorRouter(),
    private val clock: Clock = Clock.systemDefaultZone(),
    private val locale: Locale = Locale.getDefault(),
) {
    private val installedAppRequest = Regex("""^open (?:the )?([\p{L}\p{N}][\p{L}\p{N} &+._'â€™\-]{0,89}?)(?: app)?[.!]?$""", RegexOption.IGNORE_CASE)
    private val liveRequest = Regex(
        "^(?:search(?: the web)? for|look up|find online)\\s+|\\b(?:latest news|stock price|weather forecast|flight status|who won today|current exchange rate)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun route(input: String): InformationRequest {
        val question = input.trim()
        if (question.isEmpty()) return InformationRequest.Direct("Ask a question to get started.")
        nativeAnswer(question)?.let { return InformationRequest.Direct(it) }
        compoundAnswer(question)?.let { return it }
        explicitAndroidCall(question)?.let { return InformationRequest.UseAndroid(it) }
        connectedRequest(question)?.let { return it }
        if (liveRequest.containsMatchIn(question)) {
            val query = question.replace(Regex("^(?:search(?: the web)? for|look up|find online)\\s+", RegexOption.IGNORE_CASE), "")
            return InformationRequest.Live(query)
        }
        OfflineIntentRouter.route(question)?.let { return it }
        installedAppRequest.matchEntire(question)?.let { return InformationRequest.FindInstalledApp(it.groupValues[1].trim()) }
        return memoryRequest(question) ?: InformationRequest.Explain(question)
    }

    private fun compoundAnswer(question: String): InformationRequest? {
        val clauses = question.split(Regex("""(?i)\s+(?:and then|and|then)\s+"""))
        if (clauses.size !in 2..4) return null
        // Keep free-form note bodies intact unless the user explicitly sequences an action.
        val steps = question.split(Regex("""(?i)\s+(?:and then|then)\s+"""))
        if (steps.size in 2..3) {
            val calls = steps.map { explicitAndroidCall(it) }
            if (calls.all { it != null } && calls.dropLast(1).all { it?.name == DeviceCapability.SAVE_NOTE.wireName })
                return InformationRequest.Workflow(calls.filterNotNull())
        }
        val save = clauses.last().trimEnd('.', '?').lowercase(Locale.ROOT) in
            setOf("save it", "save the result", "remember the result")
        val reads = if (save) clauses.dropLast(1) else clauses
        val answers = reads.map { part -> nativeAnswer(part)?.let { "$part — $it" } }
        if (answers.first() == null) return null
        if (answers.any { it == null }) return InformationRequest.Direct(
            "I can answer the first part: ${answers.first()}. Please ask separately for the remaining action."
        )
        val result = answers.filterNotNull().joinToString("\n")
        return if (save) InformationRequest.UseAndroid(
            ModelToolCall(DeviceCapability.SAVE_NOTE.wireName, mapOf("text" to answers.filterNotNull().joinToString(". ")))
        ) else InformationRequest.Direct(result)
    }

    private fun nativeAnswer(question: String): String? {
        when (val exact = calculator.tryAnswer(question)) {
            is ToolResult.Answer -> return exact.display
            is ToolResult.Rejected -> return exact.reason
            else -> Unit
        }
        val now = ZonedDateTime.now(clock)
        when (question.lowercase(Locale.ROOT).trimEnd('?', '.')) {
            "what time is it", "what's the time", "what is the time", "current time" ->
                return DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(now)
            "what's today's date", "what is today's date", "what is the date", "today's date" ->
                return DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(now)
        }
        return null
    }
}

data class AnswerTurn(val question: String, val answer: String)

internal fun recentAnswerContext(turns: List<AnswerTurn>): List<AnswerTurn> =
    turns.takeLast(2).map { AnswerTurn(it.question.take(350), it.answer.take(500)) }
