package com.daypilot

import com.daypilot.data.BackupManager
import com.daypilot.data.db.FocusSessionEntity
import com.daypilot.data.db.TaskEntity
import com.daypilot.domain.Priority
import com.daypilot.domain.RepeatRule
import com.daypilot.domain.Stats
import com.daypilot.domain.TaskState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsAndBackupTest {
    private val day = 20_000L
    private fun t(id: Long, state: TaskState, start: Int = 480, dur: Int = 60, cat: Long? = 1) =
        TaskEntity(id = id, title = "t$id", epochDay = day, startMinute = start, durationMinutes = dur, state = state, categoryId = cat)

    @Test fun specExampleEightyPercent() {
        val tasks = (1L..8L).map { t(it, TaskState.COMPLETED) } + t(9, TaskState.PENDING, start = 600) + t(10, TaskState.SKIPPED)
        val sessions = listOf(FocusSessionEntity(epochDay = day, startedAt = 0, endedAt = 0, minutes = 330, kind = "pomodoro"))
        val s = Stats.day(day, tasks, sessions, today = day, nowMinute = 23 * 60, focusGoalMinutes = 240)
        assertEquals(10, s.total); assertEquals(8, s.completed); assertEquals(1, s.missed); assertEquals(1, s.skipped)
        assertEquals(80, s.completionPercent)
        assertEquals(330, s.focusMinutes)
        assertEquals(86, s.score) // 0.7*0.8 + 0.3*1.0
        assertTrue(s.qualifies)
    }

    @Test fun rescheduledTasksAreNotCounted() {
        val s = Stats.day(day, listOf(t(1, TaskState.RESCHEDULED), t(2, TaskState.COMPLETED)), emptyList(), day, 0, 240)
        assertEquals(1, s.total); assertEquals(1, s.rescheduled); assertEquals(100, s.completionPercent)
    }

    @Test fun pendingFutureTasksAreOpenNotMissed() {
        val s = Stats.day(day, listOf(t(1, TaskState.PENDING, start = 900)), emptyList(), day, 600, 240)
        assertEquals(0, s.missed); assertEquals(1, s.open)
    }

    @Test fun actualMinutesPreferFocusThenTimestamps() {
        assertEquals(42, Stats.actualMinutes(t(1, TaskState.COMPLETED).copy(focusMinutes = 42)))
        assertEquals(50, Stats.actualMinutes(t(1, TaskState.COMPLETED).copy(startedAt = 0, completedAt = 50 * 60_000L)))
        assertEquals(60, Stats.actualMinutes(t(1, TaskState.COMPLETED)))
    }

    @Test fun streaks() {
        assertEquals(3, Stats.streak(setOf(8L, 9L, 10L), 10))
        assertEquals(3, Stats.streak(setOf(7L, 8L, 9L), 10)) // today not done yet
        assertEquals(0, Stats.streak(setOf(5L), 10))
        assertEquals(4, Stats.bestStreak(setOf(1L, 2L, 3L, 4L, 8L, 9L)))
    }

    @Test fun scoreWithoutTasksUsesFocusOnly() {
        assertEquals(50, Stats.score(0, 0, 120, 240))
        assertFalse(Stats.day(day, emptyList(), emptyList(), day, 0, 240).qualifies)
    }

    @Test fun taskJsonRoundTrip() {
        val original = TaskEntity(
            id = 5, title = "DSA, \"arrays\"", description = "line1\nline2", epochDay = day, startMinute = 1410, durationMinutes = 90,
            priority = Priority.HIGH, categoryId = null, reminderOffset = -1, repeat = RepeatRule.CUSTOM_DAYS, repeatDays = 5,
            seriesId = 2, state = TaskState.IN_PROGRESS, notes = "n", color = 0xFF112233.toInt(), icon = "💻", isFixed = true,
            startedAt = 123, completedAt = null, focusMinutes = 12, createdAt = 1, updatedAt = 2,
        )
        assertEquals(original, BackupManager.taskFromJson(BackupManager.taskToJson(original)))
    }

    @Test fun csvEscapesSpecialCharacters() {
        val csv = BackupManager.tasksToCsv(listOf(t(1, TaskState.COMPLETED).copy(title = "Read, \"Dune\"", notes = "a\nb")), mapOf(1L to "Study"))
        val lines = csv.trimEnd().split("\n")
        assertEquals("date,start,end,duration_min,title,description,category,priority,status,focus_min,notes", lines[0])
        assertTrue(csv.contains("\"Read, \"\"Dune\"\"\""))
        assertTrue(csv.contains(",Study,Medium,completed,0,\"a\nb\""))
    }
}
