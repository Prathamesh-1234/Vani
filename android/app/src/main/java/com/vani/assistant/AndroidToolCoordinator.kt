package com.vani.assistant

import java.time.ZoneId
import java.util.Locale

enum class DeviceAgent { Organizer, Communication, Navigation, Device }

enum class DeviceCapability(
    val owner: DeviceAgent,
    val description: String,
    vararg val parameters: Pair<String, String>,
) {
    CALENDAR_TODAY(DeviceAgent.Organizer, "Read today's calendar events. Requires user permission."),
    CALENDAR_DRAFT(DeviceAgent.Organizer, "Open an editable event draft. Ask if the date or time is ambiguous.",
        "title" to "Event title", "date" to "YYYY-MM-DD", "time" to "24-hour HH:MM"),
    SAVE_NOTE(DeviceAgent.Organizer, "Save a local note only when the user explicitly asks you to remember or save something.",
        "text" to "Exact note text"),
    PICK_CONTACT(DeviceAgent.Communication, "Open a system picker so the user can choose one contact number."),
    DIAL(DeviceAgent.Communication, "Open the dialer for an explicit phone number. Do not invent one.",
        "number" to "Phone number supplied by the user"),
    DRAFT_SMS(DeviceAgent.Communication, "Open an editable SMS draft without sending it.",
        "number" to "Phone number supplied by the user", "text" to "Message text"),
    DIRECTIONS(DeviceAgent.Navigation, "Open Maps directions to a user-requested destination.",
        "destination" to "Place or address"),
    SET_TIMER(DeviceAgent.Device, "Open the clock app for a countdown.",
        "seconds" to "Whole number of seconds, written as digits"),
    SET_ALARM(DeviceAgent.Device, "Open the clock app for an alarm time. Ask if the time is ambiguous.",
        "time" to "24-hour HH:MM"),
    OPEN_SETTINGS(DeviceAgent.Device, "Open a supported device settings page, without changing it.",
        "page" to "One of wifi, bluetooth, sound, display, accessibility, notification"),
    CAMERA(DeviceAgent.Device, "Open the phone camera so the user can take a photo.");

    val wireName: String get() = name.lowercase(Locale.ROOT)
}

sealed interface AndroidAction {
    data object CalendarToday : AndroidAction
    data class DraftEvent(val event: EventDraft) : AndroidAction
    data class Note(val text: String) : AndroidAction
    data object PickContact : AndroidAction
    data class Dial(val number: String) : AndroidAction
    data class Sms(val number: String, val text: String) : AndroidAction
    data class Directions(val destination: String) : AndroidAction
    data class Timer(val seconds: Int) : AndroidAction
    data class Alarm(val hour: Int, val minute: Int) : AndroidAction
    data class Settings(val page: String) : AndroidAction
    data object Camera : AndroidAction
}

data class ModelToolCall(val name: String, val arguments: Map<String, Any?>)
data class ModelReply(val text: String, val calls: List<ModelToolCall>)
data class ActionOffer(val id: Long, val agent: DeviceAgent, val action: AndroidAction)

class AndroidToolCoordinator(private val zone: ZoneId = ZoneId.systemDefault()) {
    private var pending: ActionOffer? = null
    private var sequence = 0L

    private var remaining = emptyList<ActionOffer>()

    fun nextAfterSave(): ActionOffer? {
        if (pending != null) return null
        val next = remaining.firstOrNull() ?: return null
        remaining = remaining.drop(1)
        pending = next
        return next
    }

    fun propose(calls: List<ModelToolCall>): ActionOffer? {
        clear()
        if (calls.size !in 1..3) return null
        val offers = calls.map { validate(it) ?: return null }
        // Only a committed local save can advance a plan. System handoffs are terminal.
        if (offers.dropLast(1).any { it.action !is AndroidAction.Note }) return null
        remaining = offers.drop(1)
        return offers.first().also { pending = it }
    }

    private fun validate(call: ModelToolCall): ActionOffer? {
        val tool = DeviceCapability.entries.firstOrNull { it.wireName == call.name } ?: return null
        if (call.arguments.keys != tool.parameters.map { it.first }.toSet()) return null
        val arguments = CheckedArguments(call.arguments)
        val action = when (tool.owner) {
            DeviceAgent.Organizer -> organizer(tool, arguments)
            DeviceAgent.Communication -> communication(tool, arguments)
            DeviceAgent.Navigation -> navigation(arguments)
            DeviceAgent.Device -> device(tool, arguments)
        } ?: return null
        return ActionOffer(++sequence, tool.owner, action)
    }

    fun confirm(offer: ActionOffer, unlocked: Boolean): AndroidAction? {
        if (pending != offer) return null
        pending = null
        if (!unlocked) clear()
        return offer.action.takeIf { unlocked }
    }

    fun clear() { pending = null; remaining = emptyList() }

    private fun organizer(tool: DeviceCapability, arguments: CheckedArguments): AndroidAction? {
        return when (tool) {
            DeviceCapability.CALENDAR_TODAY -> AndroidAction.CalendarToday
            DeviceCapability.CALENDAR_DRAFT -> LocalToolsPolicy.calendarDraft(
                arguments.text("title", 200) ?: return null,
                arguments.text("date", 10) ?: return null,
                arguments.text("time", 5) ?: return null,
                zone,
            )?.let { AndroidAction.DraftEvent(it) }
            DeviceCapability.SAVE_NOTE -> arguments.text("text", 2_000)?.let { AndroidAction.Note(it) }
            else -> null
        }
    }

    private fun communication(tool: DeviceCapability, arguments: CheckedArguments): AndroidAction? {
        return when (tool) {
            DeviceCapability.PICK_CONTACT -> AndroidAction.PickContact
            DeviceCapability.DIAL -> arguments.phone()?.let { AndroidAction.Dial(it) }
            DeviceCapability.DRAFT_SMS -> AndroidAction.Sms(
                arguments.phone() ?: return null,
                arguments.text("text", 1_000) ?: return null,
            )
            else -> null
        }
    }

    private fun navigation(arguments: CheckedArguments): AndroidAction? =
        arguments.text("destination", 240)?.let(LocalToolsPolicy::destination)?.let { AndroidAction.Directions(it) }

    private fun device(tool: DeviceCapability, arguments: CheckedArguments): AndroidAction? {
        return when (tool) {
            DeviceCapability.SET_TIMER -> arguments.text("seconds", 5)?.toIntOrNull()?.takeIf { it in 1..86_400 }
                ?.let { AndroidAction.Timer(it) }
            DeviceCapability.SET_ALARM -> {
                val parts = arguments.text("time", 5)?.takeIf { it.matches(Regex("[0-9]{2}:[0-9]{2}")) }
                    ?.split(':') ?: return null
                val hour = parts[0].toInt()
                val minute = parts[1].toInt()
                AndroidAction.Alarm(hour, minute).takeIf { hour in 0..23 && minute in 0..59 }
            }
            DeviceCapability.OPEN_SETTINGS -> arguments.text("page", 25)
                ?.takeIf { it in setOf("wifi", "bluetooth", "sound", "display", "accessibility", "notification") }
                ?.let { AndroidAction.Settings(it) }
            DeviceCapability.CAMERA -> AndroidAction.Camera
            else -> null
        }
    }

    private class CheckedArguments(private val values: Map<String, Any?>) {
        fun text(key: String, max: Int): String? = (values[key] as? String)
            ?.trim()?.takeIf { it.length in 1..max && it.none(Char::isISOControl) }

        fun phone(): String? = text("number", 40)?.let(LocalToolsPolicy::dialNumber)
    }
}

/** Clear commands skip model generation and use the same validator as model proposals. */
internal fun explicitAndroidCall(question: String): ModelToolCall? {
    val normalized = question.trim().trimEnd('?', '.')
    val label = normalized.lowercase(Locale.ROOT)
    fun call(tool: DeviceCapability, vararg args: Pair<String, String>) = ModelToolCall(tool.wireName, args.toMap())
    if (label in setOf("what is on my calendar today", "what's on my calendar today", "show today's events", "today's events")) {
        return call(DeviceCapability.CALENDAR_TODAY)
    }
    if (label in setOf("choose a contact", "open contacts", "pick a contact")) return call(DeviceCapability.PICK_CONTACT)
    if (label in setOf("open camera", "open the camera")) return call(DeviceCapability.CAMERA)
    Regex("^(?:save a note|take a note|note|remember)[: ]+(.+)$", RegexOption.IGNORE_CASE)
        .matchEntire(question.trim())?.let { return call(DeviceCapability.SAVE_NOTE, "text" to it.groupValues[1]) }
    Regex("^(?:directions to|navigate to) (.+)$", RegexOption.IGNORE_CASE)
        .matchEntire(normalized)?.let { return call(DeviceCapability.DIRECTIONS, "destination" to it.groupValues[1]) }
    Regex("^(?:dial|call) ([+0-9 ().-]+)$", RegexOption.IGNORE_CASE)
        .matchEntire(normalized)?.let { return call(DeviceCapability.DIAL, "number" to it.groupValues[1]) }
    Regex("^open (wifi|bluetooth|sound|display|accessibility|notification) settings$", RegexOption.IGNORE_CASE)
        .matchEntire(normalized)?.let { return call(DeviceCapability.OPEN_SETTINGS, "page" to it.groupValues[1].lowercase(Locale.ROOT)) }
    Regex("^(?:set|start) (?:a )?timer for ([0-9]{1,5}) (seconds?|minutes?|hours?)$", RegexOption.IGNORE_CASE)
        .matchEntire(normalized)?.let {
            val unit = it.groupValues[2].lowercase(Locale.ROOT).first()
            val scale = when (unit) { 'h' -> 3_600; 'm' -> 60; else -> 1 }
            return call(DeviceCapability.SET_TIMER, "seconds" to (it.groupValues[1].toInt() * scale).toString())
        }
    Regex("^set (?:an )?alarm (?:for|at) ([0-9]{2}:[0-9]{2})$", RegexOption.IGNORE_CASE)
        .matchEntire(normalized)?.let { return call(DeviceCapability.SET_ALARM, "time" to it.groupValues[1]) }
    return null
}
