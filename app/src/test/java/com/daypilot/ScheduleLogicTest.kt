package com.daypilot

import com.daypilot.data.db.TaskEntity
import com.daypilot.domain.DisplayStatus
import com.daypilot.domain.Interval
import com.daypilot.domain.Priority
import com.daypilot.domain.ScheduleLogic
import com.daypilot.domain.TaskState
import com.daypilot.domain.displayStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleLogicTest {
    private val day = 20_000L
    private var nextId = 1L
    private fun task(start: Int, dur: Int, state: TaskState = TaskState.PENDING, priority: Priority = Priority.MEDIUM, fixed: Boolean = false) =
        TaskEntity(id = nextId++, title = "t$start", epochDay = day, startMinute = start, durationMinutes = dur, state = state, priority = priority, isFixed = fixed)

    @Test fun overlapsDetected() {
        val a = task(480, 60); val b = task(510, 60); val c = task(600, 30)
        assertEquals(setOf(a.id, b.id), ScheduleLogic.overlappingIds(listOf(a, b, c)))
        assertEquals(listOf(b), ScheduleLogic.overlapsWith(a, listOf(a, b, c)))
    }

    @Test fun touchingTasksDoNotOverlap() {
        val a = task(480, 60); val b = task(540, 60)
        assertTrue(ScheduleLogic.overlappingIds(listOf(a, b)).isEmpty())
    }

    @Test fun skippedAndRescheduledFreeTheirSlot() {
        val a = task(480, 60); val b = task(480, 60, TaskState.SKIPPED); val c = task(480, 60, TaskState.RESCHEDULED)
        assertTrue(ScheduleLogic.overlappingIds(listOf(a, b, c)).isEmpty())
    }

    @Test fun freeSlotsAndFreeMinutes() {
        val tasks = listOf(task(420, 60), task(600, 120), task(630, 30))
        val slots = ScheduleLogic.freeSlots(tasks, 360, 900)
        assertEquals(listOf(Interval(360, 420), Interval(480, 600), Interval(720, 900)), slots)
        assertEquals(60 + 120 + 180, ScheduleLogic.freeMinutes(tasks, 360, 900))
    }

    @Test fun nextFreeSlotSkipsBusyTime() {
        val a = task(480, 60); val b = task(540, 30); val moving = task(300, 45)
        assertEquals(570, ScheduleLogic.nextFreeSlot(moving, listOf(a, b, moving), 480, 1380))
        assertNull(ScheduleLogic.nextFreeSlot(moving, listOf(a, b, moving), 1350, 1380))
    }

    @Test fun displayStatusNeverAutoCompletes() {
        val t = task(480, 60)
        assertEquals(DisplayStatus.UPCOMING, displayStatus(t, day, 470))
        assertEquals(DisplayStatus.IN_PROGRESS, displayStatus(t, day, 500))
        assertEquals(DisplayStatus.MISSED, displayStatus(t, day, 600))
        assertEquals(DisplayStatus.MISSED, displayStatus(t, day + 1, 0))
        assertEquals(DisplayStatus.COMPLETED, displayStatus(t.copy(state = TaskState.COMPLETED), day, 470))
    }

    @Test fun taskCrossingMidnightIsInProgressNextDay() {
        val t = task(23 * 60, 120) // 23:00 – 01:00
        assertEquals(DisplayStatus.IN_PROGRESS, displayStatus(t, day + 1, 30))
        assertEquals(DisplayStatus.MISSED, displayStatus(t, day + 1, 90))
    }

    @Test fun behindMinutesCountsFromEarliestOverdueTask() {
        val tasks = listOf(task(360, 30), task(390, 60, TaskState.COMPLETED), task(480, 60))
        assertEquals(45, ScheduleLogic.behindMinutes(tasks, 405))
        assertEquals(0, ScheduleLogic.behindMinutes(listOf(task(480, 60)), 405))
    }

    @Test fun lateWakeUpShiftKeepsOrderProtectsFixedAndHighPriority() {
        // Planned: 06:00 exercise(60), 07:00 breakfast(30), 08:00 meeting (fixed, 60), 09:00 DSA (high, 120), 11:00 reading(60)
        val exercise = task(360, 60); val breakfast = task(420, 30)
        val meeting = task(480, 60, fixed = true); val dsa = task(540, 120, priority = Priority.HIGH); val reading = task(660, 60)
        val all = listOf(exercise, breakfast, meeting, dsa, reading)
        // Woke up at 06:45
        val plan = ScheduleLogic.proposeShift(all, 405, 23 * 60) { it.isFixed || it.priority == Priority.HIGH }
        assertEquals(45, plan.behindMinutes)
        val moved = plan.changes.associate { it.task.id to it.newStart }
        assertEquals(405, moved[exercise.id])       // starts now
        assertTrue(meeting.id !in moved)            // fixed stays
        assertTrue(dsa.id !in moved)                // high priority stays
        // Breakfast cannot fit before the 08:00 meeting once exercise ends at 07:45 (see next test).
        assertTrue(plan.changes.none { it.newStart != null && it.newStart!! < 405 })
    }

    @Test fun shiftPutsBreakfastAfterProtectedBlocks() {
        val exercise = task(360, 60); val breakfast = task(420, 30)
        val meeting = task(480, 60, fixed = true); val dsa = task(540, 120, priority = Priority.HIGH); val reading = task(660, 60)
        val plan = ScheduleLogic.proposeShift(listOf(exercise, breakfast, meeting, dsa, reading), 405, 23 * 60) { it.isFixed || it.priority == Priority.HIGH }
        val moved = plan.changes.associate { it.task.id to it.newStart }
        assertEquals(660, moved[breakfast.id])
        assertEquals(690, moved[reading.id])
    }

    @Test fun tasksThatNoLongerFitMoveToTomorrow() {
        val a = task(1200, 120); val b = task(1320, 60)
        val plan = ScheduleLogic.proposeShift(listOf(a, b), 1260, 1380) { false }
        val moved = plan.changes.associate { it.task.id to it.newStart }
        assertEquals(1260, moved[a.id])
        assertTrue(b.id in moved && moved[b.id] == null) // proposed for tomorrow
    }

    @Test fun onTimeScheduleNeedsNoChanges() {
        val plan = ScheduleLogic.proposeShift(listOf(task(600, 60), task(700, 30)), 540, 1380) { false }
        assertTrue(plan.isEmpty)
    }
}
