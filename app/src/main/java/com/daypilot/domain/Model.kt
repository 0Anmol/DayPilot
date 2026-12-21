package com.daypilot.domain

enum class Priority(val label: String, val weight: Int) {
    HIGH("High", 3), MEDIUM("Medium", 2), LOW("Low", 1)
}

/** Persisted state of a task. "Upcoming" and "Missed" are derived from time; see [displayStatus]. */
enum class TaskState { PENDING, IN_PROGRESS, COMPLETED, SKIPPED, RESCHEDULED }

enum class DisplayStatus(val label: String) {
    UPCOMING("Upcoming"),
    IN_PROGRESS("In Progress"),
    COMPLETED("Completed"),
    MISSED("Missed"),
    SKIPPED("Skipped"),
    RESCHEDULED("Rescheduled"),
}

enum class RepeatRule(val label: String) {
    NONE("Does not repeat"),
    DAILY("Every day"),
    WEEKDAYS("Weekdays (Mon–Fri)"),
    WEEKENDS("Weekends (Sat–Sun)"),
    WEEKLY("Every week"),
    CUSTOM_DAYS("Selected days"),
    MONTHLY("Every month"),
}

/** Day-of-week bit masks. Bit 0 = Monday … bit 6 = Sunday (ISO order). */
object DayMask {
    const val NONE = 0
    const val WEEKDAYS = 0b0011111
    const val WEEKENDS = 0b1100000
    const val ALL = 0b1111111
    fun bit(isoDayOfWeek: Int): Int = 1 shl (isoDayOfWeek - 1)
    fun has(mask: Int, isoDayOfWeek: Int): Boolean = mask and bit(isoDayOfWeek) != 0
    private val short = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    fun describe(mask: Int): String = when (mask) {
        NONE -> "Once"
        ALL -> "Every day"
        WEEKDAYS -> "Weekdays"
        WEEKENDS -> "Weekends"
        else -> (1..7).filter { has(mask, it) }.joinToString(", ") { short[it - 1] }
    }
    fun letter(isoDay: Int): String = short[isoDay - 1].take(1)
    fun shortName(isoDay: Int): String = short[isoDay - 1]
}

/** Reminder offsets in minutes before start. NONE disables task notifications entirely. */
object ReminderOffset {
    const val NONE = -1
    const val AT_START = 0
    val presets = listOf(AT_START, 5, 10, 15, 30)
    fun label(offset: Int): String = when (offset) {
        NONE -> "No reminder"
        AT_START -> "At start"
        else -> "$offset min before"
    }
}
