package com.daypilot.scheduling

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.daypilot.data.db.AppDatabase
import com.daypilot.data.db.TaskEntity
import com.daypilot.data.prefs.SettingsRepository
import com.daypilot.domain.AlarmTime
import com.daypilot.domain.DayTime
import com.daypilot.domain.ReminderOffset
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * Keeps AlarmManager in sync with the database: task reminders (yesterday..tomorrow, so tasks
 * crossing midnight are covered), the evening planning reminder, the night review, habit reminders,
 * important dates and a midnight roll-over tick. Each run computes the full wanted set, sets those
 * alarms and cancels whatever was scheduled before but is no longer wanted (deleted/edited tasks).
 * Only one-shot alarms are used — no polling.
 */
class ReminderScheduler(
    private val ctx: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
) {
    companion object {
        const val ACTION_TASK = "com.daypilot.REMINDER_TASK"
        const val ACTION_SNOOZE = "com.daypilot.REMINDER_SNOOZE"
        const val ACTION_PLAN = "com.daypilot.REMINDER_PLAN"
        const val ACTION_REVIEW = "com.daypilot.REMINDER_REVIEW"
        const val ACTION_HABIT = "com.daypilot.REMINDER_HABIT"
        const val ACTION_DATE = "com.daypilot.REMINDER_DATE"
        const val ACTION_MIDNIGHT = "com.daypilot.REMINDER_MIDNIGHT"
        const val EXTRA_ID = "id"
        const val EXTRA_KIND = "kind"
        const val EXTRA_EXPECTED = "expected"
        private const val PREFS = "reminder_scheduler"
        private const val KEY_SET = "keys"
    }

    private val am = ctx.getSystemService(AlarmManager::class.java)
    private val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val mutex = Mutex()

    fun canExact() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()

    private data class Want(val key: String, val at: Long, val exact: Boolean)

    /** Trigger time of a task notification kind, or null when the task does not want it. */
    fun triggerFor(t: TaskEntity, kind: Char): Long? {
        if (t.reminderOffset == ReminderOffset.NONE || !t.isOpen) return null
        val start = DayTime.toMillis(t.epochDay, t.startMinute)
        return when (kind) {
            'R' -> if (t.reminderOffset > 0) start - t.reminderOffset * 60_000L else null
            'S' -> start
            'E' -> start + t.durationMinutes * 60_000L
            else -> null
        }
    }

    suspend fun rescheduleAll() = mutex.withLock {
        val s = settings.current()
        val now = System.currentTimeMillis()
        val nowZ = ZonedDateTime.now()
        val today = DayTime.today()
        val wanted = ArrayList<Want>()

        if (s.onboarded) {
            for (t in db.taskDao().getRange(today - 1, today + 1)) {
                for (kind in charArrayOf('R', 'S', 'E')) {
                    val at = triggerFor(t, kind) ?: continue
                    if (kind == 'S' && t.state.name == "IN_PROGRESS") continue
                    if (at > now) wanted += Want("task:${t.id}:$kind", at, true)
                }
            }
            if (s.planningEnabled) wanted += Want("plan", AlarmTime.nextDaily(s.planningMinute, nowZ).toInstant().toEpochMilli(), true)
            if (s.reviewEnabled) wanted += Want("review", AlarmTime.nextDaily(s.reviewMinute, nowZ).toInstant().toEpochMilli(), true)
            for (h in db.habitDao().all()) if (h.reminderEnabled && !h.archived)
                wanted += Want("habit:${h.id}", AlarmTime.nextDaily(h.reminderMinute, nowZ).toInstant().toEpochMilli(), true)
            for (d in db.importantDateDao().all()) {
                nextDate(d.month, d.day, LocalDate.now())?.let { date ->
                    val onDay = date.atTime(9, 0).atZone(nowZ.zone).toInstant().toEpochMilli()
                    if (onDay > now) wanted += Want("date:${d.id}:D", onDay, false)
                    if (d.remindDaysBefore > 0) {
                        val before = date.minusDays(d.remindDaysBefore.toLong()).atTime(9, 0).atZone(nowZ.zone).toInstant().toEpochMilli()
                        if (before > now) wanted += Want("date:${d.id}:B", before, false)
                    }
                }
            }
        }
        // Daily roll-over: materialise recurring tasks and schedule the new day's reminders.
        wanted += Want("midnight", LocalDate.now().plusDays(1).atTime(0, 1).atZone(nowZ.zone).toInstant().toEpochMilli(), false)

        val old = prefs.getStringSet(KEY_SET, emptySet()).orEmpty()
        val newKeys = wanted.map { it.key }.toSet()
        (old - newKeys).forEach { key -> pendingIntent(key).let { am.cancel(it); it.cancel() } }
        wanted.forEach { set(it) }
        prefs.edit().putStringSet(KEY_SET, newKeys).apply()
    }

    /** Next occurrence (today or later) of a yearly date; Feb 29 falls back to Feb 28 in other years. */
    private fun nextDate(month: Int, day: Int, today: LocalDate): LocalDate? {
        fun at(year: Int) = runCatching { LocalDate.of(year, month, day) }.getOrElse {
            runCatching { LocalDate.of(year, month, day - 1) }.getOrNull()
        }
        val thisYear = at(today.year) ?: return null
        return if (thisYear.isBefore(today)) at(today.year + 1) else thisYear
    }

    private fun set(w: Want) {
        val pi = pendingIntent(w.key, w.at)
        if (w.exact && canExact()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, w.at, pi)
        else am.setWindow(AlarmManager.RTC_WAKEUP, w.at, 10 * 60_000L, pi)
    }

    /** Re-shows a task notification after [minutes] (notification "Snooze"). */
    fun snoozeTask(taskId: Long, minutes: Int) {
        val at = System.currentTimeMillis() + minutes * 60_000L
        val pi = pendingIntent("snooze:$taskId", at)
        if (canExact()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** True when an alarm for [key] (e.g. "task:12:S", "plan") is currently armed. */
    fun isScheduled(key: String): Boolean =
        PendingIntent.getBroadcast(ctx, 0, intentFor(key), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) != null

    private fun pendingIntent(key: String, expected: Long = 0L): PendingIntent =
        PendingIntent.getBroadcast(ctx, 0, intentFor(key).putExtra(EXTRA_EXPECTED, expected), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun intentFor(key: String): Intent {
        val parts = key.split(":")
        val action = when (parts[0]) {
            "task" -> ACTION_TASK
            "snooze" -> ACTION_SNOOZE
            "plan" -> ACTION_PLAN
            "review" -> ACTION_REVIEW
            "habit" -> ACTION_HABIT
            "date" -> ACTION_DATE
            else -> ACTION_MIDNIGHT
        }
        val i = Intent(ctx, ReminderReceiver::class.java)
            .setAction(action)
            .setData(Uri.parse("daypilot://reminder/$key"))
        parts.getOrNull(1)?.toLongOrNull()?.let { i.putExtra(EXTRA_ID, it) }
        parts.getOrNull(2)?.let { i.putExtra(EXTRA_KIND, it) }
        return i
    }
}
