package com.daypilot

import com.daypilot.data.db.TaskEntity
import com.daypilot.domain.AlarmTime
import com.daypilot.domain.DayMask
import com.daypilot.domain.DayTime
import com.daypilot.domain.Recurrence
import com.daypilot.domain.RepeatRule
import com.daypilot.domain.TaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class RecurrenceAndTimeTest {
    private val monday = LocalDate.of(2026, 12, 21)
    private fun master(rule: RepeatRule, days: Int = 0) =
        TaskEntity(id = 7, title = "Gym", epochDay = monday.toEpochDay(), startMinute = 360, durationMinutes = 60, repeat = rule, repeatDays = days)

    @Test fun weekdaysRule() {
        val m = master(RepeatRule.WEEKDAYS)
        assertTrue(Recurrence.occursOn(m, monday.plusDays(4).toEpochDay()))   // Fri
        assertFalse(Recurrence.occursOn(m, monday.plusDays(5).toEpochDay()))  // Sat
        assertFalse(Recurrence.occursOn(m, monday.minusDays(1).toEpochDay())) // before start
    }

    @Test fun customDaysAndMonthly() {
        val m = master(RepeatRule.CUSTOM_DAYS, DayMask.bit(2) or DayMask.bit(7))
        assertTrue(Recurrence.occursOn(m, monday.plusDays(1).toEpochDay()))  // Tue
        assertTrue(Recurrence.occursOn(m, monday.plusDays(6).toEpochDay()))  // Sun
        assertFalse(Recurrence.occursOn(m, monday.plusDays(2).toEpochDay())) // Wed
        val monthly = master(RepeatRule.MONTHLY)
        assertTrue(Recurrence.occursOn(monthly, LocalDate.of(2027, 1, 21).toEpochDay()))
        assertFalse(Recurrence.occursOn(monthly, LocalDate.of(2027, 1, 22).toEpochDay()))
    }

    @Test fun missingDaysRespectsExistingAndDeleted() {
        val m = master(RepeatRule.DAILY)
        val from = monday.toEpochDay(); val to = from + 6
        val days = Recurrence.missingDays(m, from, to, existing = setOf(from + 2), exceptions = setOf(from + 3))
        assertEquals(listOf(from + 1, from + 4, from + 5, from + 6), days)
    }

    @Test fun instanceIsIndependentCopy() {
        val m = master(RepeatRule.DAILY).copy(state = TaskState.COMPLETED, focusMinutes = 30)
        val i = Recurrence.instanceFor(m, m.epochDay + 1)
        assertEquals(0L, i.id); assertEquals(m.id, i.seriesId); assertEquals(RepeatRule.NONE, i.repeat)
        assertEquals(TaskState.PENDING, i.state); assertEquals(0, i.focusMinutes)
    }

    @Test fun alarmNextTriggerRespectsDays() {
        val zone = ZoneId.of("Asia/Kolkata")
        val now = ZonedDateTime.of(2026, 12, 25, 7, 0, 0, 0, zone) // Friday 07:00
        assertEquals(ZonedDateTime.of(2026, 12, 26, 6, 0, 0, 0, zone), AlarmTime.next(6, 0, 0, now)) // one-off: tomorrow
        assertEquals(ZonedDateTime.of(2026, 12, 28, 6, 0, 0, 0, zone), AlarmTime.next(6, 0, DayMask.WEEKDAYS, now)) // Monday
        assertEquals(ZonedDateTime.of(2026, 12, 26, 8, 0, 0, 0, zone), AlarmTime.next(8, 0, DayMask.WEEKENDS, now))
        assertEquals(ZonedDateTime.of(2026, 12, 25, 7, 30, 0, 0, zone), AlarmTime.next(7, 30, DayMask.ALL, now))
    }

    @Test fun alarmInDstGapShiftsForward() {
        val zone = ZoneId.of("Europe/Berlin")
        val now = ZonedDateTime.of(2027, 3, 27, 22, 0, 0, 0, zone)
        val next = AlarmTime.next(2, 30, DayMask.ALL, now) // 02:30 does not exist on 2027-03-28
        assertEquals(3, next.hour)
        assertEquals(28, next.dayOfMonth)
    }

    @Test fun alarmAcrossDstFallBackKeepsWallClock() {
        val zone = ZoneId.of("America/New_York")
        val now = ZonedDateTime.of(2026, 10, 31, 23, 0, 0, 0, zone)
        val next = AlarmTime.next(7, 0, DayMask.ALL, now)
        assertEquals(7, next.hour); assertEquals(1, next.dayOfMonth)
    }

    @Test fun toMillisHandlesMinutesPastMidnight() {
        val zone = ZoneId.of("UTC")
        val day = monday.toEpochDay()
        assertEquals(DayTime.toMillis(day + 1, 60, zone), DayTime.toMillis(day, 1500, zone))
    }

    @Test fun formatting() {
        assertEquals("08:00 AM", DayTime.formatMinute(480, false))
        assertEquals("12:30 PM", DayTime.formatMinute(750, false))
        assertEquals("12:00 AM", DayTime.formatMinute(0, false))
        assertEquals("01:00 AM", DayTime.formatMinute(1500, false))
        assertEquals("20:15", DayTime.formatMinute(1215, true))
        assertEquals("1h 30m", DayTime.formatDuration(90))
        assertEquals("45m", DayTime.formatDuration(45))
        assertEquals("2h", DayTime.formatDuration(120))
    }

    @Test fun quietHoursWindowWrapsMidnight() {
        assertTrue(DayTime.inWindow(23 * 60 + 30, 23 * 60, 6 * 60))
        assertTrue(DayTime.inWindow(5 * 60, 23 * 60, 6 * 60))
        assertFalse(DayTime.inWindow(12 * 60, 23 * 60, 6 * 60))
        assertTrue(DayTime.inWindow(13 * 60, 12 * 60, 14 * 60))
    }

    @Test fun sleepNormalisation() {
        assertEquals(1380, DayTime.normalizedSleep(360, 1380))
        assertEquals(1470, DayTime.normalizedSleep(360, 30))
    }
}
