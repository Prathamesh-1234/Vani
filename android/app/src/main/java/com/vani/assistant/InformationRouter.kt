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
    data class Live(val query: String) : InformationRequest
    data class UseAndroid(val call: ModelToolCall) : InformationRequest
}

class InformationRouter(
    private val calculator: CalculatorRouter = CalculatorRouter(),
    private val clock: Clock = Clock.systemDefaultZone(),
    private val locale: Locale = Locale.getDefault(),
) {
    private val installedAppRequest = Regex("""^open (?:the )?([\p{L}\p{N}][\p{L}\p{N} &+._'’\-]{0,89}?)(?: app)?[.!]?$""", RegexOption.IGNORE_CASE)
    private val liveRequest = Regex(
        "^(?:search(?: the web)? for|look up|find online)\\s+|\\b(?:latest news|stock price|weather forecast|flight status|who won today|current exchange rate)\\b",
        RegexOption.IGNORE_CASE,
    )

    fun route(input: String): InformationRequest {
        val question = input.trim()
        if (question.isEmpty()) return InformationRequest.Direct("Ask a question to get started.")
        when (val exact = calculator.tryAnswer(question)) {
            is ToolResult.Answer -> return InformationRequest.Direct(exact.display)
            is ToolResult.Rejected -> return InformationRequest.Direct(exact.reason)
            else -> Unit
        }
        val now = ZonedDateTime.now(clock)
        when (question.lowercase(Locale.ROOT).trimEnd('?', '.')) {
            "what time is it", "what's the time", "what is the time", "current time" ->
                return InformationRequest.Direct(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(now))
            "what's today's date", "what is today's date", "what is the date", "today's date" ->
                return InformationRequest.Direct(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(now))
        }
        explicitAndroidCall(question)?.let { return InformationRequest.UseAndroid(it) }
        connectedRequest(question)?.let { return it }
        if (liveRequest.containsMatchIn(question)) {
            val query = question.replace(Regex("^(?:search(?: the web)? for|look up|find online)\\s+", RegexOption.IGNORE_CASE), "")
            return InformationRequest.Live(query)
        }
        OfflineIntentRouter.route(question)?.let { return it }
        installedAppRequest.matchEntire(question)?.let { return InformationRequest.FindInstalledApp(it.groupValues[1].trim()) }
        return InformationRequest.Explain(question)
    }
}

data class AnswerTurn(val question: String, val answer: String)

internal fun recentAnswerContext(turns: List<AnswerTurn>): List<AnswerTurn> =
    turns.takeLast(2).map { AnswerTurn(it.question.take(350), it.answer.take(500)) }
