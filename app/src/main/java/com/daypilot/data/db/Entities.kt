package com.daypilot.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.daypilot.domain.Priority
import com.daypilot.domain.RepeatRule
import com.daypilot.domain.TaskState

/**
 * A scheduled task. Time is local: [epochDay] + [startMinute] (minutes after local midnight).
 * End = start + [durationMinutes] and may run past midnight.
 *
 * Recurring tasks: a task with [repeat] != NONE and [seriesId] == null is the series "master" and is
 * also its own first occurrence. Later occurrences are materialised as normal rows with [seriesId]
 * pointing at the master, so each occurrence can be completed, edited or moved independently.
 */
@Entity(
    tableName = "tasks",
    indices = [Index("epochDay"), Index("seriesId"), Index("categoryId")],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    val epochDay: Long,
    val startMinute: Int,
    val durationMinutes: Int,
    val priority: Priority = Priority.MEDIUM,
    val categoryId: Long? = null,
    /** Minutes before start for the heads-up reminder; 0 = at start only; -1 = no notifications. */
    val reminderOffset: Int = 10,
    val repeat: RepeatRule = RepeatRule.NONE,
    val repeatDays: Int = 0,
    val seriesId: Long? = null,
    val state: TaskState = TaskState.PENDING,
    val notes: String = "",
    val color: Int? = null,
    val icon: String = "",
    /** Fixed appointments are never moved by automatic rescheduling. */
    val isFixed: Boolean = false,
    val startedAt: Long? = null,
    val completedAt: Long? = null,
    val focusMinutes: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val endMinute: Int get() = startMinute + durationMinutes
    val isOpen: Boolean get() = state == TaskState.PENDING || state == TaskState.IN_PROGRESS
    val isMaster: Boolean get() = repeat != RepeatRule.NONE && seriesId == null
}

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val emoji: String,
    val color: Int,
    val productive: Boolean = true,
    val isDefault: Boolean = false,
    val hidden: Boolean = false,
    val sortOrder: Int = 0,
)

/** A deleted occurrence of a recurring series that must not be re-created. */
@Entity(tableName = "series_exceptions", primaryKeys = ["seriesId", "epochDay"])
data class SeriesExceptionEntity(val seriesId: Long, val epochDay: Long)

@Entity(tableName = "alarms")
data class AlarmEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val hour: Int,
    val minute: Int,
    val label: String = "Wake up",
    val enabled: Boolean = true,
    /** [com.daypilot.domain.DayMask]; 0 = rings once. */
    val daysMask: Int = 0,
    val ringtoneUri: String? = null,
    val vibrate: Boolean = true,
    val gradualVolume: Boolean = true,
    val snoozeMinutes: Int = 10,
    /** Shows the morning dashboard after dismissal. */
    val morningBriefing: Boolean = true,
    val snoozedUntil: Long? = null,
)

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val emoji: String = "✅",
    val color: Int = 0xFF6366F1.toInt(),
    val targetPerWeek: Int = 7,
    val reminderEnabled: Boolean = false,
    val reminderMinute: Int = 9 * 60,
    val createdEpochDay: Long,
    val archived: Boolean = false,
    val sortOrder: Int = 0,
)

@Entity(tableName = "habit_logs", primaryKeys = ["habitId", "epochDay"], indices = [Index("epochDay")])
data class HabitLogEntity(val habitId: Long, val epochDay: Long, val createdAt: Long = System.currentTimeMillis())

@Entity(tableName = "templates")
data class TemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val emoji: String = "🗂️",
    val builtIn: Boolean = false,
)

@Entity(tableName = "template_tasks", indices = [Index("templateId")])
data class TemplateTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val templateId: Long,
    val title: String,
    val startMinute: Int,
    val durationMinutes: Int,
    val priority: Priority = Priority.MEDIUM,
    /** Matched by name when applied so templates survive category edits. */
    val categoryName: String? = null,
    val isFixed: Boolean = false,
    val icon: String = "",
)

@Entity(tableName = "day_reviews")
data class DayReviewEntity(
    @PrimaryKey val epochDay: Long,
    /** 1 (awful) … 5 (great); null = not recorded. */
    val mood: Int? = null,
    val reflection: String = "",
    val finishedAt: Long? = null,
)

@Entity(tableName = "focus_sessions", indices = [Index("epochDay")])
data class FocusSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochDay: Long,
    val startedAt: Long,
    val endedAt: Long,
    val minutes: Int,
    val taskId: Long? = null,
    val kind: String,
)

@Entity(tableName = "important_dates")
data class ImportantDateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val kind: String = "Birthday",
    val month: Int,
    val day: Int,
    val year: Int? = null,
    val remindDaysBefore: Int = 1,
)
