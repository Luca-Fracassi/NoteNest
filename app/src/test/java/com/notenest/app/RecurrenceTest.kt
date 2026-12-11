package com.notenest.app

import com.notenest.app.model.Recurrence
import com.notenest.app.model.RecurrenceCalc
import com.notenest.app.model.RepeatEnd
import com.notenest.app.model.RepeatType
import com.notenest.app.model.bit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RecurrenceTest {
    private fun dt(s: String) = LocalDateTime.parse(s)
    private val farPast = dt("2000-01-01T00:00")

    @Test
    fun everyMondayAt15() {
        val rule = Recurrence(RepeatType.WEEKLY, weekDays = DayOfWeek.MONDAY.bit())
        val got = RecurrenceCalc.upcoming(dt("2026-12-09T15:00"), rule, farPast, 3) // a Wednesday
        assertEquals(listOf(dt("2026-12-14T15:00"), dt("2026-12-21T15:00"), dt("2026-12-28T15:00")), got)
    }

    @Test
    fun weeklyOnTwoDaysEveryOtherWeek() {
        val rule = Recurrence(RepeatType.WEEKLY, interval = 2, weekDays = DayOfWeek.MONDAY.bit() or DayOfWeek.THURSDAY.bit())
        val got = RecurrenceCalc.upcoming(dt("2026-12-14T09:30"), rule, farPast, 4)
        assertEquals(
            listOf(dt("2026-12-14T09:30"), dt("2026-12-17T09:30"), dt("2026-12-28T09:30"), dt("2026-12-31T09:30")),
            got,
        )
    }

    @Test
    fun day5OfTheMonthForThreeMonths() {
        val rule = Recurrence(RepeatType.MONTHLY, end = RepeatEnd.AFTER_COUNT, count = 3)
        val got = RecurrenceCalc.upcoming(dt("2027-01-05T10:00"), rule, farPast, 10)
        assertEquals(listOf(dt("2027-01-05T10:00"), dt("2027-02-05T10:00"), dt("2027-03-05T10:00")), got)
    }

    @Test
    fun countIncludesPastOccurrences() {
        val rule = Recurrence(RepeatType.MONTHLY, end = RepeatEnd.AFTER_COUNT, count = 3)
        val got = RecurrenceCalc.upcoming(dt("2027-01-05T10:00"), rule, dt("2027-02-10T00:00"), 10)
        assertEquals(listOf(dt("2027-03-05T10:00")), got)
    }

    @Test
    fun day31InShortMonths() {
        val got = RecurrenceCalc.upcoming(dt("2027-01-31T08:00"), Recurrence(RepeatType.MONTHLY), farPast, 4)
        assertEquals(listOf(dt("2027-01-31T08:00"), dt("2027-02-28T08:00"), dt("2027-03-31T08:00"), dt("2027-04-30T08:00")), got)
    }

    @Test
    fun everyTwoDaysUntilADate() {
        val rule = Recurrence(RepeatType.DAILY, interval = 2, end = RepeatEnd.UNTIL, until = LocalDate.parse("2026-12-20"))
        val got = RecurrenceCalc.upcoming(dt("2026-12-14T07:00"), rule, farPast, 10)
        assertEquals(listOf(dt("2026-12-14T07:00"), dt("2026-12-16T07:00"), dt("2026-12-18T07:00"), dt("2026-12-20T07:00")), got)
    }

    @Test
    fun yearlyOnFebruary29() {
        val got = RecurrenceCalc.upcoming(dt("2028-02-29T12:00"), Recurrence(RepeatType.YEARLY), farPast, 3)
        assertEquals(listOf(dt("2028-02-29T12:00"), dt("2029-02-28T12:00"), dt("2030-02-28T12:00")), got)
    }

    @Test
    fun oneTimeInThePastIsOver() {
        val zone = ZoneId.of("Europe/Rome")
        val start = dt("2026-12-01T10:00").atZone(zone).toInstant().toEpochMilli()
        val now = dt("2026-12-10T10:00").atZone(zone).toInstant().toEpochMilli()
        assertNull(RecurrenceCalc.next(start, Recurrence(), now, zone))
    }

    @Test
    fun nextKeepsLocalTimeAcrossDaylightSaving() {
        val zone = ZoneId.of("Europe/Rome")
        val start = dt("2027-03-27T15:00").atZone(zone).toInstant().toEpochMilli() // DST starts on 28 March
        val next = RecurrenceCalc.next(start, Recurrence(RepeatType.DAILY), start, zone)!!
        assertEquals(dt("2027-03-28T15:00"), java.time.Instant.ofEpochMilli(next).atZone(zone).toLocalDateTime())
    }
}
