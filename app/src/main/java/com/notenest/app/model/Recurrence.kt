package com.notenest.app.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class RepeatType { NONE, DAILY, WEEKLY, MONTHLY, YEARLY }

enum class RepeatEnd { NEVER, AFTER_COUNT, UNTIL }

/**
 * How a reminder repeats.
 *
 * @param interval every how many days/weeks/months/years.
 * @param weekDays for [RepeatType.WEEKLY]: bit 0 = Monday … bit 6 = Sunday; 0 = the weekday of the start date.
 * @param count for [RepeatEnd.AFTER_COUNT]: total number of occurrences, the first one included.
 * @param until for [RepeatEnd.UNTIL]: last day (inclusive) an occurrence can fall on.
 */
data class Recurrence(
    val type: RepeatType = RepeatType.NONE,
    val interval: Int = 1,
    val weekDays: Int = 0,
    val end: RepeatEnd = RepeatEnd.NEVER,
    val count: Int = 1,
    val until: LocalDate? = null,
)

fun DayOfWeek.bit(): Int = 1 shl (value - 1)

object RecurrenceCalc {
    private const val MAX_STEPS = 200_000

    /** All occurrences in chronological order (possibly infinite), ignoring the end condition. */
    fun occurrences(start: LocalDateTime, rule: Recurrence): Sequence<LocalDateTime> {
        val step = rule.interval.coerceAtLeast(1).toLong()
        val time = start.toLocalTime()
        val date = start.toLocalDate()
        return when (rule.type) {
            RepeatType.NONE -> sequenceOf(start)
            RepeatType.DAILY -> generateSequence(0L) { it + 1 }.map { start.plusDays(it * step) }
            // Computed from the start date each time, so the 31st comes back after a short month.
            RepeatType.MONTHLY -> generateSequence(0L) { it + 1 }.map { date.plusMonths(it * step).atTime(time) }
            RepeatType.YEARLY -> generateSequence(0L) { it + 1 }.map { date.plusYears(it * step).atTime(time) }
            RepeatType.WEEKLY -> {
                val days = if (rule.weekDays != 0) rule.weekDays else date.dayOfWeek.bit()
                val firstMonday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                generateSequence(0L) { it + 1 }.flatMap { week ->
                    val monday = firstMonday.plusWeeks(week * step)
                    DayOfWeek.entries.asSequence()
                        .filter { days and it.bit() != 0 }
                        .map { monday.plusDays((it.value - 1).toLong()).atTime(time) }
                }.filter { !it.isBefore(start) }
            }
        }
    }

    /** Occurrences that respect the end condition (at most [limit] of them). */
    fun upcoming(start: LocalDateTime, rule: Recurrence, after: LocalDateTime, limit: Int): List<LocalDateTime> {
        val out = mutableListOf<LocalDateTime>()
        var index = 0
        for (occurrence in occurrences(start, rule)) {
            if (rule.end == RepeatEnd.AFTER_COUNT && index >= rule.count) break
            if (rule.end == RepeatEnd.UNTIL && rule.until != null && occurrence.toLocalDate().isAfter(rule.until)) break
            if (occurrence.isAfter(after)) {
                out += occurrence
                if (out.size >= limit) break
            }
            if (++index > MAX_STEPS) break
        }
        return out
    }

    /** The first occurrence strictly after [after] (epoch millis), or null when the reminder is over. */
    fun next(startAt: Long, rule: Recurrence, after: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        val start = Instant.ofEpochMilli(startAt).atZone(zone).toLocalDateTime()
        val afterLocal = Instant.ofEpochMilli(after).atZone(zone).toLocalDateTime()
        return upcoming(start, rule, afterLocal, 1).firstOrNull()?.atZone(zone)?.toInstant()?.toEpochMilli()
    }
}

/**
 * The same rule as an iCalendar RRULE (RFC 5545), for calendar events; null for a one-time reminder.
 * [start] is the first occurrence, in [zone]. For an [allDay] event, the end date is a plain date.
 */
fun Recurrence.toRRule(start: LocalDateTime, zone: ZoneId, allDay: Boolean = false): String? {
    if (type == RepeatType.NONE) return null
    val parts = mutableListOf<String>()
    val n = interval.coerceAtLeast(1)
    when (type) {
        RepeatType.DAILY -> parts += "FREQ=DAILY"
        RepeatType.WEEKLY -> {
            parts += "FREQ=WEEKLY"
            val days = if (weekDays != 0) weekDays else start.dayOfWeek.bit()
            parts += "WKST=MO"
            parts += "BYDAY=" + DayOfWeek.entries.filter { days and it.bit() != 0 }
                .joinToString(",") { it.name.take(2) }
        }
        RepeatType.MONTHLY -> {
            parts += "FREQ=MONTHLY"
            val day = start.dayOfMonth
            // Like the app: on the 29th-31st, months that are too short use their last day.
            parts += if (day <= 28) "BYMONTHDAY=$day" else "BYMONTHDAY=${(28..day).joinToString(",")};BYSETPOS=-1"
        }
        RepeatType.YEARLY -> {
            parts += "FREQ=YEARLY"
            if (start.monthValue == 2 && start.dayOfMonth == 29) parts += "BYMONTH=2;BYMONTHDAY=28,29;BYSETPOS=-1"
        }
        RepeatType.NONE -> Unit
    }
    if (n > 1) parts += "INTERVAL=$n"
    when (end) {
        RepeatEnd.NEVER -> Unit
        RepeatEnd.AFTER_COUNT -> parts += "COUNT=${count.coerceAtLeast(1)}"
        RepeatEnd.UNTIL -> until?.let { day ->
            if (allDay) {
                parts += "UNTIL=" + java.time.format.DateTimeFormatter.BASIC_ISO_DATE.format(day)
                return@let
            }
            val lastMoment = day.atTime(23, 59, 59).atZone(zone).withZoneSameInstant(java.time.ZoneOffset.UTC)
            parts += "UNTIL=" + java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").format(lastMoment)
        }
    }
    return parts.joinToString(";")
}
