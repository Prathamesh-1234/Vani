package com.vani.assistant

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class ConnectedApp(val title: String, val packageName: String?, val defaultAllowed: Boolean) {
    Browser("Browser", null, true),
    Maps("Google Maps", "com.google.android.apps.maps", true),
    YouTube("YouTube", "com.google.android.youtube", false),
    PlayStore("Google Play Store", "com.android.vending", false),
}

data class AppHandoff(val app: ConnectedApp, val query: String)

private val weatherQuery = Regex(
    """^(?:(?:what is|what['’]s|show me) (?:the )?)?(?:weather(?: forecast)?|forecast)(?: (?:today|now))?(?: (?:for|in) (.+))?$""",
    RegexOption.IGNORE_CASE,
)
private val handoffPatterns = listOf(
    ConnectedApp.YouTube to Regex("""^(?:search (?:on )?youtube for|find a video (?:on|about)) (.+)$""", RegexOption.IGNORE_CASE),
    ConnectedApp.PlayStore to Regex("""^(?:search (?:the )?(?:google )?play store for|find an app for) (.+)$""", RegexOption.IGNORE_CASE),
    ConnectedApp.Maps to Regex("""^(?:find|search for) (.+?) (?:on (?:google )?maps)$|^find (.+ near .+)$""", RegexOption.IGNORE_CASE),
)
private val cityShape = Regex("""[\p{L}\p{M}][\p{L}\p{M} .,'’\-]{1,79}""")
private val cityModifier = Regex("""\b(?:tomorrow|yesterday|tonight|next week|next month)\b""", RegexOption.IGNORE_CASE)

internal fun connectedRequest(input: String): InformationRequest? {
    val text = input.trimEnd('?', '.', '!')
    weatherQuery.matchEntire(text)?.let {
        val raw = it.groupValues[1].trim()
        val city = if (raw.endsWith(" today", ignoreCase = true)) raw.dropLast(6).trimEnd() else raw
        if (city.isEmpty()) return InformationRequest.Direct("Which city? Try “weather in Pune”.")
        if (city.matches(cityShape) && !cityModifier.containsMatchIn(city)) return InformationRequest.Weather(city)
        return InformationRequest.Live(input)
    }
    handoffPatterns.forEach { (app, pattern) ->
        val match = pattern.matchEntire(text) ?: return@forEach
        val query = match.groupValues.drop(1).firstOrNull(String::isNotBlank)?.trim()
        if (query != null && query.length <= 160 && query.none(Char::isISOControl)) {
            return InformationRequest.OpenApp(AppHandoff(app, query))
        }
    }
    return null
}

internal fun webParameter(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
internal fun handoffUrl(action: AppHandoff): String {
    val query = webParameter(action.query)
    return when (action.app) {
        ConnectedApp.Browser -> "https://www.google.com/search?q=$query"
        ConnectedApp.Maps -> "https://www.google.com/maps/search/?api=1&query=$query"
        ConnectedApp.YouTube -> "https://www.youtube.com/results?search_query=$query"
        ConnectedApp.PlayStore -> "https://play.google.com/store/search?c=apps&q=$query"
    }
}

internal fun nativeSearchUrl(action: AppHandoff): String =
    if (action.app == ConnectedApp.Maps) {
        "geo:0,0?q=${webParameter(action.query).replace("+", "%20")}"
    } else {
        handoffUrl(action)
    }

internal fun mapsDirectionsUrl(destination: String): String =
    "https://www.google.com/maps/dir/?api=1&destination=${webParameter(destination)}"
