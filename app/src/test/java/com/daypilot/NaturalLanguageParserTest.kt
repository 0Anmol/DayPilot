package com.daypilot

import com.daypilot.domain.DayMask
import com.daypilot.domain.NaturalLanguageParser
import com.daypilot.domain.Priority
import com.daypilot.domain.RepeatRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class NaturalLanguageParserTest {
    private val cats = listOf("Study", "Coding", "Work", "Exercise", "Personal", "Health", "Meals", "Meetings", "Entertainment", "Sleep", "Other")
    private val parser = NaturalLanguageParser(cats)
    private val today = LocalDate.of(2026, 12, 21) // a Monday

    @Test fun specExample() {
        val p = parser.parse("Study Python tomorrow at 8 AM for 2 hours", today, 21 * 60)
        assertEquals("Study Python", p.title)
        assertEquals(today.plusDays(1).toEpochDay(), p.epochDay)
        assertEquals(8 * 60, p.startMinute)
        assertEquals(120, p.durationMinutes)
        assertEquals("Study", p.categoryName)
    }

    @Test fun timeRangeWithPm() {
        val p = parser.parse("Team sync from 3 to 4pm on friday !high", today)
        assertEquals("Team sync", p.title)
        assertEquals(15 * 60, p.startMinute)
        assertEquals(60, p.durationMinutes)
        assertEquals(LocalDate.of(2026, 12, 25).toEpochDay(), p.epochDay)
        assertEquals(Priority.HIGH, p.priority)
        assertEquals("Meetings", p.categoryName)
    }

    @Test fun rangeCrossingNoon() {
        val p = parser.parse("Lunch 11-1pm", today)
        assertEquals(11 * 60, p.startMinute)
        assertEquals(120, p.durationMinutes)
    }

    @Test fun twentyFourHourRange() {
        val p = parser.parse("Deep work 14:00-15:30", today)
        assertEquals(14 * 60, p.startMinute)
        assertEquals(90, p.durationMinutes)
    }

    @Test fun repeatWeekdaysAndHashCategory() {
        val p = parser.parse("Gym every weekday 6:30am 1h #exercise", today)
        assertEquals("Gym", p.title)
        assertEquals(RepeatRule.WEEKDAYS, p.repeat)
        assertEquals(6 * 60 + 30, p.startMinute)
        assertEquals(60, p.durationMinutes)
        assertEquals("Exercise", p.categoryName)
    }

    @Test fun repeatCustomDays() {
        val p = parser.parse("Guitar every mon and wed at 7pm", today)
        assertEquals(RepeatRule.CUSTOM_DAYS, p.repeat)
        assertEquals(DayMask.bit(1) or DayMask.bit(3), p.repeatDays)
        assertEquals(19 * 60, p.startMinute)
        assertEquals("Guitar", p.title)
    }

    @Test fun bareSmallHourMeansAfternoon() {
        val p = parser.parse("Call the bank at 3", today, 9 * 60)
        assertEquals(15 * 60, p.startMinute)
        assertEquals(today.toEpochDay(), p.epochDay)
    }

    @Test fun explicitDates() {
        assertEquals(LocalDate.of(2026, 12, 25).toEpochDay(), parser.parse("Party on 25 dec", today).epochDay)
        assertEquals(LocalDate.of(2027, 1, 3).toEpochDay(), parser.parse("Trip jan 3rd", today).epochDay)
        assertEquals(LocalDate.of(2027, 2, 10).toEpochDay(), parser.parse("Exam 10/2", today).epochDay)
        assertEquals(today.plusDays(2).toEpochDay(), parser.parse("Dentist day after tomorrow", today).epochDay)
        assertEquals(today.plusDays(4).toEpochDay(), parser.parse("Report in 4 days", today).epochDay)
    }

    @Test fun durationsInVariousForms() {
        assertEquals(30, parser.parse("Read for half an hour", today).durationMinutes)
        assertEquals(60, parser.parse("Walk for an hour", today).durationMinutes)
        assertEquals(90, parser.parse("Revise for 1.5 hours", today).durationMinutes)
        assertEquals(75, parser.parse("Project 1h 15m", today).durationMinutes)
        assertEquals(45, parser.parse("Meditate 45 min", today).durationMinutes)
    }

    @Test fun relativeStart() {
        val p = parser.parse("Stretch in 30 minutes", today, 10 * 60)
        assertEquals(10 * 60 + 30, p.startMinute)
        assertEquals(today.toEpochDay(), p.epochDay)
    }

    @Test fun pastTimeWithoutDateGoesToTomorrow() {
        val p = parser.parse("Journal at 7am", today, 20 * 60)
        assertEquals(today.plusDays(1).toEpochDay(), p.epochDay)
    }

    @Test fun plainTitleIsUntouched() {
        val p = parser.parse("Buy groceries", today, 9 * 60)
        assertEquals("Buy groceries", p.title)
        assertNull(p.startMinute)
        assertNull(p.durationMinutes)
        assertEquals(today.toEpochDay(), p.epochDay)
    }

    @Test fun chapterNumbersAreNotTimes() {
        val p = parser.parse("Read chapters 1-3", today)
        assertNull(p.startMinute)
        assertEquals("Read chapters 1-3", p.title)
    }
}
