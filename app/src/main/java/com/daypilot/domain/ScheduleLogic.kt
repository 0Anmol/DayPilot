package com.daypilot.domain

import com.daypilot.data.db.TaskEntity

data class Interval(val start: Int, val end: Int) {
    val length: Int get() = end - start
    fun overlaps(o: Interval): Boolean = start < o.end && o.start < end
}

/** One proposed change in an automatic re-plan. [newStart] == null means "move to tomorrow". */
data class PlanChange(val task: TaskEntity, val newStart: Int?) {
    val movedToTomorrow: Boolean get() = newStart == null
}

data class ShiftPlan(val behindMinutes: Int, val changes: List<PlanChange>) {
    val isEmpty: Boolean get() = changes.isEmpty()
}

fun displayStatus(task: TaskEntity, today: Long, nowMinute: Int): DisplayStatus = when (task.state) {
    TaskState.COMPLETED -> DisplayStatus.COMPLETED
    TaskState.SKIPPED -> DisplayStatus.SKIPPED
    TaskState.RESCHEDULED -> DisplayStatus.RESCHEDULED
    TaskState.IN_PROGRESS -> DisplayStatus.IN_PROGRESS
    TaskState.PENDING -> {
        // Express "now" relative to the task's own day so tasks crossing midnight are handled.
        val now = ((today - task.epochDay) * DayTime.MINUTES_PER_DAY + nowMinute)
        when {
            now < task.startMinute -> DisplayStatus.UPCOMING
            now < task.endMinute -> DisplayStatus.IN_PROGRESS
            else -> DisplayStatus.MISSED // never auto-completed: the user decides.
        }
    }
}

/**
 * Offline, rule-based scheduling helpers. All minutes are relative to the midnight that starts the
 * day being planned; values above 1440 are past midnight.
 */
object ScheduleLogic {

    fun TaskEntity.interval() = Interval(startMinute, endMinute)

    /** Tasks that still claim their time slot (skipped / moved tasks free their slot). */
    fun occupiesTime(t: TaskEntity) = t.state != TaskState.SKIPPED && t.state != TaskState.RESCHEDULED

    fun overlapsWith(candidate: TaskEntity, others: List<TaskEntity>): List<TaskEntity> =
        others.filter { it.id != candidate.id && occupiesTime(it) && it.interval().overlaps(candidate.interval()) }

    fun overlappingIds(tasks: List<TaskEntity>): Set<Long> {
        val active = tasks.filter(::occupiesTime).sortedBy { it.startMinute }
        val result = HashSet<Long>()
        for (i in active.indices) for (j in i + 1 until active.size) {
            if (active[j].startMinute >= active[i].endMinute) break
            result += active[i].id; result += active[j].id
        }
        return result
    }

    fun mergeBusy(intervals: List<Interval>): List<Interval> {
        val sorted = intervals.filter { it.length > 0 }.sortedBy { it.start }
        val out = ArrayList<Interval>()
        for (iv in sorted) {
            val last = out.lastOrNull()
            if (last != null && iv.start <= last.end) out[out.size - 1] = Interval(last.start, maxOf(last.end, iv.end))
            else out += iv
        }
        return out
    }

    /** Free gaps of at least [minLength] minutes inside [windowStart, windowEnd). */
    fun freeSlots(tasks: List<TaskEntity>, windowStart: Int, windowEnd: Int, minLength: Int = 5): List<Interval> {
        val busy = mergeBusy(tasks.filter(::occupiesTime).map { it.interval() })
        val out = ArrayList<Interval>()
        var cursor = windowStart
        for (b in busy) {
            if (b.end <= cursor) continue
            if (b.start >= windowEnd) break
            if (b.start > cursor) out += Interval(cursor, minOf(b.start, windowEnd))
            cursor = maxOf(cursor, b.end)
        }
        if (cursor < windowEnd) out += Interval(cursor, windowEnd)
        return out.filter { it.length >= minLength }
    }

    fun freeMinutes(tasks: List<TaskEntity>, windowStart: Int, windowEnd: Int): Int =
        freeSlots(tasks, windowStart, windowEnd, minLength = 1).sumOf { it.length }

    /** Earliest start >= [from] where [duration] minutes fit without touching [busy]; null if none before [windowEnd]. */
    fun firstFit(duration: Int, busy: List<Interval>, from: Int, windowEnd: Int): Int? {
        var start = from
        for (b in mergeBusy(busy)) {
            if (b.end <= start) continue
            if (start + duration <= b.start) break
            start = b.end
        }
        return if (start + duration <= windowEnd) start else null
    }

    fun nextFreeSlot(task: TaskEntity, dayTasks: List<TaskEntity>, from: Int, windowEnd: Int): Int? {
        val busy = dayTasks.filter { it.id != task.id && occupiesTime(it) }.map { it.interval() }
        return firstFit(task.durationMinutes, busy, DayTime.roundUp(from), windowEnd)
    }

    /** How far behind the plan the user is: minutes since the earliest open task that should already have started. */
    fun behindMinutes(dayTasks: List<TaskEntity>, nowMinute: Int): Int {
        val overdue = dayTasks.filter { it.state == TaskState.PENDING && it.startMinute < nowMinute && it.endMinute > nowMinute - 12 * 60 }
        val earliest = overdue.minOfOrNull { it.startMinute } ?: return 0
        return nowMinute - earliest
    }

    /**
     * Proposes a new plan for the rest of the day starting at [nowMinute].
     *
     * - Protected tasks (fixed appointments, high-priority commitments, Sleep category via
     *   [isProtected]) that have not started yet keep their slot.
     * - Other open tasks keep their original order and are moved to the earliest free slot that is not
     *   earlier than their original start time and not before now.
     * - Nothing is placed after [windowEnd] (bed time); tasks that do not fit are proposed for tomorrow.
     * - Nothing is applied here: the caller shows the plan and asks for confirmation.
     */
    fun proposeShift(
        dayTasks: List<TaskEntity>,
        nowMinute: Int,
        windowEnd: Int,
        isProtected: (TaskEntity) -> Boolean,
    ): ShiftPlan {
        val now = DayTime.roundUp(nowMinute)
        val busy = ArrayList<Interval>()
        // Time already used/claimed: running tasks and future protected tasks.
        dayTasks.filter { it.state == TaskState.IN_PROGRESS && it.endMinute > now }
            .forEach { busy += Interval(now, it.endMinute) }
        val protectedFuture = dayTasks.filter { it.state == TaskState.PENDING && isProtected(it) && it.startMinute >= nowMinute }
        protectedFuture.forEach { busy += it.interval() }

        val movable = dayTasks
            .filter { it.state == TaskState.PENDING && it !in protectedFuture }
            .sortedWith(compareBy({ it.startMinute }, { -it.priority.weight }))

        val changes = ArrayList<PlanChange>()
        var cursor = now
        for (t in movable) {
            val earliest = maxOf(cursor, if (t.startMinute >= now) t.startMinute else now)
            val placed = firstFit(t.durationMinutes, busy, earliest, windowEnd)
            if (placed == null) {
                changes += PlanChange(t, null)
                continue
            }
            busy += Interval(placed, placed + t.durationMinutes)
            cursor = placed + t.durationMinutes
            if (placed != t.startMinute) changes += PlanChange(t, placed)
        }
        return ShiftPlan(behindMinutes(dayTasks, nowMinute), changes)
    }

    /** Planned productive minutes inside a day (used by overviews). */
    fun plannedMinutes(tasks: List<TaskEntity>, productive: (TaskEntity) -> Boolean): Int =
        tasks.filter { occupiesTime(it) && productive(it) }.sumOf { it.durationMinutes }
}
