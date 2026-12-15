package com.notenest.app

import com.notenest.app.model.Recurrence
import com.notenest.app.model.RepeatEnd
import com.notenest.app.model.RepeatType
import com.notenest.app.model.UndoHistory
import com.notenest.app.model.bit
import com.notenest.app.model.toRRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class UndoAndCalendarRuleTest {

    @Test
    fun undoAndRedo() {
        val h = UndoHistory<String>()
        h.reset("a")
        assertFalse(h.canUndo)
        h.record("ab"); h.record("abc")
        assertFalse("an unchanged state is not a new step", h.record("abc"))
        assertEquals("ab", h.undo())
        assertEquals("a", h.undo())
        assertNull(h.undo())
        assertEquals("ab", h.redo())
        h.record("abX") // a new change drops what could be redone
        assertFalse(h.canRedo)
        assertEquals("ab", h.undo())
        assertTrue(h.canRedo)
    }

    @Test
    fun undoKeepsAtMostTheLimit() {
        val h = UndoHistory<Int>(limit = 3)
        h.reset(0)
        (1..10).forEach { h.record(it) }
        var steps = 0
        while (h.undo() != null) steps++
        assertEquals(3, steps)
    }

    private val rome = ZoneId.of("Europe/Rome")
    private fun start(s: String) = LocalDateTime.parse(s)

    @Test
    fun rrules() {
        assertNull(Recurrence().toRRule(start("2026-12-14T15:00"), rome))
        assertEquals(
            "FREQ=WEEKLY;WKST=MO;BYDAY=MO",
            Recurrence(RepeatType.WEEKLY, weekDays = DayOfWeek.MONDAY.bit()).toRRule(start("2026-12-14T15:00"), rome),
        )
        assertEquals(
            "FREQ=WEEKLY;WKST=MO;BYDAY=MO,TH;INTERVAL=2",
            Recurrence(RepeatType.WEEKLY, interval = 2, weekDays = DayOfWeek.MONDAY.bit() or DayOfWeek.THURSDAY.bit())
                .toRRule(start("2026-12-14T15:00"), rome),
        )
        assertEquals(
            "FREQ=MONTHLY;BYMONTHDAY=5;COUNT=3",
            Recurrence(RepeatType.MONTHLY, end = RepeatEnd.AFTER_COUNT, count = 3).toRRule(start("2027-01-05T10:00"), rome),
        )
        assertEquals(
            "FREQ=MONTHLY;BYMONTHDAY=28,29,30,31;BYSETPOS=-1",
            Recurrence(RepeatType.MONTHLY).toRRule(start("2027-01-31T10:00"), rome),
        )
        // Until the end of 20 December in Rome = 22:59:59 UTC.
        assertEquals(
            "FREQ=DAILY;INTERVAL=2;UNTIL=20261220T225959Z",
            Recurrence(RepeatType.DAILY, interval = 2, end = RepeatEnd.UNTIL, until = LocalDate.parse("2026-12-20"))
                .toRRule(start("2026-12-14T07:00"), rome),
        )
    }

    @Test
    fun allDayRruleEndsOnADate() {
        assertEquals(
            "FREQ=DAILY;UNTIL=20261220",
            Recurrence(RepeatType.DAILY, end = RepeatEnd.UNTIL, until = LocalDate.parse("2026-12-20"))
                .toRRule(start("2026-12-14T07:00"), rome, allDay = true),
        )
    }
}
