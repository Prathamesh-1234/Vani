package com.vani.assistant

import java.util.Locale
import kotlin.math.sqrt

/** Scores fixed intents locally. A score is similarity, not a probability or permission. */
internal object OfflineIntentRouter {
    private enum class Intent { Timer, Directions, CalendarToday, Contacts, Other }

    private val actionConflict = Regex("\\b(?:do not|don't|never|instead|and then|or else|before you|after you|and (?:open|call|dial|send|text|set|start|navigate|show|check))\\b")
    private val politePrefix = Regex("^(?:please |(?:can|could|would) you )+", RegexOption.IGNORE_CASE)
    private val politeSuffix = Regex("(?:,? please)$", RegexOption.IGNORE_CASE)
    private val timerCommand = Regex(
        "(?:start|set|run|put on) (?:me )?(?:(?:a|the) )?(?:timer|countdown)(?: (?:for )?(.+))?",
    )
    private val implicitTimer = Regex("(?:give me|count down from|count down for) (.+)")
    private val duration = Regex("([0-9]{1,5}|[a-z]+(?:[ -][a-z]+)?) (seconds?|minutes?|hours?)")
    private val directions = Regex("(?:take me|how do i get|show me the way|show me directions|give me directions) to(?: (.+))?", RegexOption.IGNORE_CASE)
    private val ambiguousDestination = Regex("\\bor\\b", RegexOption.IGNORE_CASE)
    private val calendar = Regex(
        "(?:show|read|check|tell) (?:me )?(?:what(?:'s| is) on )?(?:my |the )?(?:calendar|schedule|agenda) (?:for )?today" +
            "|(?:what(?:'s| is) on|what do i have on) (?:my |the )?(?:calendar|schedule|agenda) (?:for )?today" +
            "|(?:show|read|check|tell) (?:me )?today's (?:calendar|schedule|agenda)",
    )
    private val contacts = Regex(
        "(?:(?:bring up|show|display) (?:me )?(?:my |the )?contacts|help me (?:pick|choose|select) a contact)",
    )
    private val whitespace = Regex("\\s+")
    private val digits = Regex("[0-9]+")
    private val smallNumbers = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen"
        .split(' ').withIndex().associate { it.value to it.index }
    private val tens = "twenty thirty forty fifty sixty seventy eighty ninety"
        .split(' ').withIndex().associate { it.value to (it.index + 2) * 10 }

    private val weights by lazy {
        mapOf(
            Intent.Timer to listOf(
                "start a countdown for five minutes", "start me a timer for two minutes", "set a timer",
                "put on a timer for eight seconds", "run a countdown", "give me ten minutes",
                "count down for three minutes", "count down from sixty seconds",
            ),
            Intent.Directions to listOf(
                "take me to a station", "how do i get to the airport", "show me the way to the park",
                "give me directions to the library", "show me directions to a museum", "take me to",
            ),
            Intent.CalendarToday to listOf(
                "show me my schedule for today", "read my calendar for today", "check my agenda today",
                "what do i have on my calendar today", "tell me today's schedule", "what is on my schedule today",
            ),
            Intent.Contacts to listOf(
                "bring up my contacts", "show my contacts", "display the contacts", "help me select a contact",
                "help me pick a contact", "help me choose a contact",
            ),
            Intent.Other to listOf(
                "what is a timer", "explain how a countdown works", "give me ten minutes to think",
                "how can i plan a holiday", "why is my calendar empty", "how do i add a contact",
                "show me how contacts work", "what is the weather forecast", "what is the capital of japan",
            ),
        ).mapValues { (_, examples) ->
            buildMap<String, Double> {
                for (example in examples) {
                    val features = ngrams(example)
                    val weight = 1.0 / (sqrt(features.size.toDouble()) * examples.size)
                    for (feature in features) this[feature] = (this[feature] ?: 0.0) + weight
                }
            }
        }
    }

    fun route(input: String): InformationRequest? {
        if (input.length !in 5..240 || input.any(Char::isISOControl)) return null
        val raw = input.trim().trimEnd('.', '?', '!').replace(whitespace, " ")
        val original = raw.replace(politePrefix, "").replace(politeSuffix, "")
        val text = original.lowercase(Locale.ROOT).replace('’', '\'')
        if (text.isBlank() || actionConflict.containsMatchIn(text)) return null

        return when (classify(text)) {
            Intent.Timer -> timerCommand.matchEntire(text)?.let { timer(it.groupValues[1]) }
                ?: implicitTimer.matchEntire(text)?.let {
                    it.groupValues[1].takeIf(duration::matches)?.let(::timer)
                }
            Intent.Directions -> directions.matchEntire(original)?.let {
                val destination = it.groupValues[1].trim()
                if (destination.isEmpty()) {
                    InformationRequest.Direct("Where would you like to go? Say the full directions request with a destination.")
                } else if (ambiguousDestination.containsMatchIn(destination)) {
                    InformationRequest.Direct("Which destination should I use? Say one destination in the full directions request.")
                } else if (LocalToolsPolicy.destination(destination) != null) {
                    tool(DeviceCapability.DIRECTIONS, "destination" to destination)
                } else {
                    null
                }
            }
            Intent.CalendarToday -> tool(DeviceCapability.CALENDAR_TODAY).takeIf { calendar.matches(text) }
            Intent.Contacts -> tool(DeviceCapability.PICK_CONTACT).takeIf { contacts.matches(text) }
            Intent.Other -> null
        }
    }

    private fun classify(text: String): Intent {
        val features = ngrams(text)
        val norm = sqrt(features.size.toDouble())
        val ranked = weights.entries.map { (intent, model) ->
            intent to features.sumOf { model[it] ?: 0.0 } / norm
        }.sortedByDescending { it.second }
        val (intent, score) = ranked.first()
        return intent.takeIf { score >= 0.20 && score - ranked[1].second >= 0.035 } ?: Intent.Other
    }

    private fun ngrams(text: String): Set<String> {
        val padded = " ^${text.replace(digits, " number ")}$ "
        return buildSet { for (size in 2..4) addAll(padded.windowed(size)) }
    }

    private fun timer(argument: String): InformationRequest {
        val fields = duration.matchEntire(argument)
        val quantity = fields?.groupValues?.get(1)?.let(::number)
        val scale = when (fields?.groupValues?.get(2)?.first()) {
            'h' -> 3600
            'm' -> 60
            else -> 1
        }
        val seconds = quantity?.times(scale)?.takeIf { it in 1..86_400 }
        return seconds?.let { tool(DeviceCapability.SET_TIMER, "seconds" to it.toString()) }
            ?: InformationRequest.Direct("How long should the timer run? Say the full command with a duration between one second and 24 hours.")
    }

    private fun number(value: String): Int? {
        value.toIntOrNull()?.let { return it }
        smallNumbers[value]?.let { return it }
        val parts = value.split(' ', '-')
        val base = tens[parts.first()] ?: return null
        if (parts.size == 1) return base
        return smallNumbers[parts[1]]?.takeIf { it in 1..9 }?.plus(base)
    }

    private fun tool(capability: DeviceCapability, vararg arguments: Pair<String, String>) =
        InformationRequest.UseAndroid(ModelToolCall(capability.wireName, arguments.toMap()))
}
