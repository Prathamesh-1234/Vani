package com.vani.assistant

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

data class EventDraft(val title: String, val startMillis: Long, val endMillis: Long)

object LocalToolsPolicy {
    fun calendarDraft(title: String, date: String, time: String, zone: ZoneId): EventDraft? {
        val name = title.trim().takeIf { it.isNotEmpty() && it.length <= 200 } ?: return null
        val local = try {
            LocalDateTime.of(LocalDate.parse(date.trim()), LocalTime.parse(time.trim()))
        } catch (_: DateTimeParseException) {
            return null
        }
        val offset = zone.rules.getValidOffsets(local).singleOrNull() ?: return null
        val start = local.toInstant(offset).toEpochMilli()
        return EventDraft(name, start, start + 1_800_000)
    }

    fun dialNumber(raw: String): String? {
        if (raw.length > 40 || !raw.matches(Regex("[+0-9 ().-]+"))) return null
        val cleaned = raw.filter { it in '0'..'9' || it == '+' }
        return cleaned.takeIf { it.matches(Regex("\\+?[0-9]{3,15}")) }
    }

    fun destination(raw: String): String? =
        raw.trim().takeIf { it.isNotEmpty() && it.length <= 240 && it.none(Char::isISOControl) }
}
