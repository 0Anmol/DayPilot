package com.daypilot.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * Time helpers. Tasks are stored as a local date (epoch day) plus minutes from local midnight, so
 * they keep their wall-clock time across timezone and DST changes; absolute trigger times are
 * computed from the current system zone whenever alarms are (re)scheduled.
 */
object DayTime {
    const val MINUTES_PER_DAY = 24 * 60

    fun zone(): ZoneId = ZoneId.systemDefault()

    fun today(zone: ZoneId = zone()): Long = LocalDate.now(zone).toEpochDay()

    fun nowMinute(zone: ZoneId = zone()): Int {
        val t = LocalDateTime.now(zone)
        return t.hour * 60 + t.minute
    }

    /** Wall-clock [minute] (may exceed 1440 for times after midnight) on [epochDay] to epoch millis. */
    fun toMillis(epochDay: Long, minute: Int, zone: ZoneId = zone()): Long =
        LocalDate.ofEpochDay(epochDay).atStartOfDay().plusMinutes(minute.toLong())
            .atZone(zone).toInstant().toEpochMilli()

    fun zoned(millis: Long, zone: ZoneId = zone()): ZonedDateTime =
        Instant.ofEpochMilli(millis).atZone(zone)

    fun epochDayOf(millis: Long, zone: ZoneId = zone()): Long = zoned(millis, zone).toLocalDate().toEpochDay()

    fun minuteOf(millis: Long, zone: ZoneId = zone()): Int = zoned(millis, zone).let { it.hour * 60 + it.minute }

    fun formatMinute(minute: Int, use24h: Boolean): String {
        val m = ((minute % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
        val h = m / 60
        val mm = m % 60
        return if (use24h) String.format(Locale.US, "%02d:%02d", h, mm)
        else String.format(Locale.US, "%02d:%02d %s", if (h % 12 == 0) 12 else h % 12, mm, if (h < 12) "AM" else "PM")
    }

    fun formatRange(start: Int, duration: Int, use24h: Boolean): String =
        "${formatMinute(start, use24h)} – ${formatMinute(start + duration, use24h)}"

    fun formatDuration(minutes: Int): String {
        val m = minutes.coerceAtLeast(0)
        return when {
            m < 60 -> "${m}m"
            m % 60 == 0 -> "${m / 60}h"
            else -> "${m / 60}h ${m % 60}m"
        }
    }

    fun formatDate(epochDay: Long, pattern: String = "EEEE, d MMMM"): String =
        LocalDate.ofEpochDay(epochDay).format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))

    fun relativeDayName(epochDay: Long, today: Long = today()): String = when (epochDay - today) {
        0L -> "Today"
        1L -> "Tomorrow"
        -1L -> "Yesterday"
        else -> formatDate(epochDay, "EEE, d MMM")
    }

    fun dayOfWeekShort(epochDay: Long): String =
        LocalDate.ofEpochDay(epochDay).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())

    fun greeting(minute: Int): String = when (minute) {
        in 300 until 720 -> "Good Morning"
        in 720 until 1020 -> "Good Afternoon"
        in 1020 until 1320 -> "Good Evening"
        else -> "Good Night"
    }

    /** Is [minute] inside the window [start, end) which may wrap midnight (e.g. 23:00–07:00)? */
    fun inWindow(minute: Int, start: Int, end: Int): Boolean =
        if (start == end) false
        else if (start < end) minute in start until end
        else minute >= start || minute < end

    /** Normalises a sleep time so it is always after [wake] (e.g. sleeping at 00:30 => 1470). */
    fun normalizedSleep(wake: Int, sleep: Int): Int = if (sleep <= wake) sleep + MINUTES_PER_DAY else sleep

    fun roundUp(minute: Int, step: Int = 5): Int = ((minute + step - 1) / step) * step
}
