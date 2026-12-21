package com.daypilot.domain

import com.daypilot.data.db.FocusSessionEntity
import com.daypilot.data.db.TaskEntity
import kotlin.math.roundToInt

data class DayStats(
    val epochDay: Long,
    val total: Int,
    val completed: Int,
    val missed: Int,
    val skipped: Int,
    val rescheduled: Int,
    val open: Int,
    val plannedMinutes: Int,
    val actualMinutes: Int,
    val focusMinutes: Int,
    val categoryMinutes: Map<Long?, Int>,
    val score: Int,
) {
    val completionRate: Float get() = if (total == 0) 0f else completed.toFloat() / total
    val completionPercent: Int get() = (completionRate * 100).roundToInt()
    /** A day "counts" towards the streak when something was planned and at least half was completed. */
    val qualifies: Boolean get() = total > 0 && completionRate >= 0.5f
}

object Stats {

    /** Real time spent on a completed task: tracked focus time if any, else start→complete time, else planned. */
    fun actualMinutes(t: TaskEntity): Int {
        if (t.state != TaskState.COMPLETED) return t.focusMinutes
        if (t.focusMinutes > 0) return t.focusMinutes
        val s = t.startedAt; val c = t.completedAt
        if (s != null && c != null && c > s) {
            val m = ((c - s) / 60_000).toInt()
            if (m in 1..(t.durationMinutes * 3)) return m
        }
        return t.durationMinutes
    }

    fun day(
        epochDay: Long,
        tasks: List<TaskEntity>,
        sessions: List<FocusSessionEntity>,
        today: Long,
        nowMinute: Int,
        focusGoalMinutes: Int,
    ): DayStats {
        val counted = tasks.filter { it.state != TaskState.RESCHEDULED }
        val statuses = counted.map { displayStatus(it, today, nowMinute) }
        val completed = statuses.count { it == DisplayStatus.COMPLETED }
        val missed = statuses.count { it == DisplayStatus.MISSED }
        val skipped = statuses.count { it == DisplayStatus.SKIPPED }
        val open = statuses.count { it == DisplayStatus.UPCOMING || it == DisplayStatus.IN_PROGRESS }
        val focus = sessions.filter { it.epochDay == epochDay && it.kind != "break" }.sumOf { it.minutes }
        val planned = counted.filter { it.state != TaskState.SKIPPED }.sumOf { it.durationMinutes }
        val done = counted.filter { it.state == TaskState.COMPLETED }
        val actual = done.sumOf { actualMinutes(it) }
        val cat = done.groupBy { it.categoryId }.mapValues { (_, l) -> l.sumOf { actualMinutes(it) } }
        return DayStats(
            epochDay, counted.size, completed, missed, skipped,
            tasks.size - counted.size, open, planned, actual, focus, cat,
            score(counted.size, completed, focus, focusGoalMinutes),
        )
    }

    /** 0–100: 70% weight on task completion, 30% on reaching the daily focus goal. */
    fun score(total: Int, completed: Int, focusMinutes: Int, focusGoal: Int): Int {
        val focusPart = if (focusGoal <= 0) 0f else (focusMinutes.toFloat() / focusGoal).coerceAtMost(1f)
        if (total == 0) return (focusPart * 100).roundToInt()
        val rate = completed.toFloat() / total
        return ((0.7f * rate + 0.3f * focusPart) * 100).roundToInt()
    }

    /** Consecutive qualifying days ending today (or yesterday, if today is not finished/qualifying yet). */
    fun streak(qualifyingDays: Set<Long>, today: Long): Int {
        var day = if (today in qualifyingDays) today else today - 1
        var n = 0
        while (day in qualifyingDays) { n++; day-- }
        return n
    }

    /** Habit streak: consecutive checked days ending today or yesterday. */
    fun habitStreak(doneDays: Set<Long>, today: Long): Int = streak(doneDays, today)

    fun bestStreak(days: Set<Long>): Int {
        var best = 0; var cur = 0; var prev: Long? = null
        for (d in days.sorted()) {
            cur = if (prev != null && d == prev + 1) cur + 1 else 1
            best = maxOf(best, cur); prev = d
        }
        return best
    }
}
