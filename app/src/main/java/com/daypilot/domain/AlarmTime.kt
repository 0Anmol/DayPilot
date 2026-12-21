package com.daypilot.domain

import java.time.ZonedDateTime

object AlarmTime {
    /**
     * Next time a wall-clock alarm at [hour]:[minute] rings strictly after [now].
     * [daysMask] == 0 means a one-off alarm (next occurrence of that time).
     * Uses the zone of [now]; a time that falls into a DST gap is shifted forward by the gap.
     */
    fun next(hour: Int, minute: Int, daysMask: Int, now: ZonedDateTime): ZonedDateTime {
        val zone = now.zone
        for (i in 0..8) {
            val date = now.toLocalDate().plusDays(i.toLong())
            val candidate = date.atTime(hour, minute).atZone(zone)
            if (!candidate.isAfter(now)) continue
            if (daysMask == 0 || DayMask.has(daysMask, date.dayOfWeek.value)) return candidate
        }
        // Unreachable for a valid mask; fall back to tomorrow.
        return now.toLocalDate().plusDays(1).atTime(hour, minute).atZone(zone)
    }

    /** Next daily occurrence of minute-of-day [minuteOfDay] after [now]. */
    fun nextDaily(minuteOfDay: Int, now: ZonedDateTime): ZonedDateTime =
        next(minuteOfDay / 60, minuteOfDay % 60, DayMask.ALL, now)

    fun untilText(millis: Long, nowMillis: Long): String {
        val mins = ((millis - nowMillis) / 60_000).coerceAtLeast(0)
        val d = mins / (24 * 60)
        val h = (mins % (24 * 60)) / 60
        val m = mins % 60
        return when {
            d > 0 -> "in ${d}d ${h}h"
            h > 0 -> "in ${h}h ${m}m"
            else -> "in ${m}m"
        }
    }
}
