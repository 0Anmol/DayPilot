package com.daypilot.domain

import com.daypilot.data.db.TaskEntity
import java.time.LocalDate

object Recurrence {

    fun occursOn(master: TaskEntity, epochDay: Long): Boolean {
        if (epochDay < master.epochDay) return false
        if (epochDay == master.epochDay) return true
        val date = LocalDate.ofEpochDay(epochDay)
        val first = LocalDate.ofEpochDay(master.epochDay)
        val dow = date.dayOfWeek.value
        return when (master.repeat) {
            RepeatRule.NONE -> false
            RepeatRule.DAILY -> true
            RepeatRule.WEEKDAYS -> dow <= 5
            RepeatRule.WEEKENDS -> dow >= 6
            RepeatRule.WEEKLY -> dow == first.dayOfWeek.value
            RepeatRule.CUSTOM_DAYS -> DayMask.has(master.repeatDays, dow)
            RepeatRule.MONTHLY -> date.dayOfMonth == first.dayOfMonth
        }
    }

    /** A fresh, independent occurrence of [master] on [epochDay]. */
    fun instanceFor(master: TaskEntity, epochDay: Long, now: Long = System.currentTimeMillis()): TaskEntity =
        master.copy(
            id = 0,
            epochDay = epochDay,
            seriesId = master.id,
            repeat = RepeatRule.NONE,
            repeatDays = 0,
            state = TaskState.PENDING,
            startedAt = null,
            completedAt = null,
            focusMinutes = 0,
            createdAt = now,
            updatedAt = now,
        )

    /** Days in [from, to] on which [master] needs a new occurrence row. */
    fun missingDays(master: TaskEntity, from: Long, to: Long, existing: Set<Long>, exceptions: Set<Long>): List<Long> =
        (maxOf(from, master.epochDay + 1)..to).filter { d ->
            d !in existing && d !in exceptions && occursOn(master, d)
        }
}
