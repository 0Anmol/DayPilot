package com.daypilot.scheduling

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.daypilot.container
import com.daypilot.domain.DayTime
import com.daypilot.domain.Stats
import com.daypilot.domain.TaskState
import com.daypilot.ui.AlarmActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

/** Runs [block] off the main thread while keeping the broadcast alive. */
fun BroadcastReceiver.work(block: suspend () -> Unit) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
        try { block() } catch (t: Throwable) { android.util.Log.e("DayPilot", "receiver failed", t) } finally { pending.finish() }
    }
}

/** Wake-up alarm fired. */
class AlarmReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_FIRE = "com.daypilot.ALARM_FIRE"
        const val EXTRA_ALARM_ID = "alarm_id"
        const val EXTRA_TEST = "test"
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_FIRE) return
        val id = intent.getLongExtra(EXTRA_ALARM_ID, 0)
        val test = intent.getBooleanExtra(EXTRA_TEST, false)
        try {
            AlarmService.start(context, id, test)
        } catch (e: Exception) {
            // Foreground service start can be refused (e.g. inexact fallback alarms on Android 12+).
            // Fall back to a full-screen notification; AlarmActivity starts the sound when opened.
            context.container.notifier.post(Notifier.ID_ALARM, AlarmService.fullScreenNotification(context, id, "Alarm", test, 10))
            runCatching {
                context.startActivity(Intent(context, AlarmActivity::class.java).putExtra(AlarmService.EXTRA_ID, id)
                    .putExtra(AlarmService.EXTRA_TEST, test).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }
}

/** Task reminders, planning / review reminders, habits, important dates and the midnight tick. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = work {
        val c = context.container
        val s = c.settings.current()
        val id = intent.getLongExtra(ReminderScheduler.EXTRA_ID, 0)
        val today = DayTime.today()
        when (intent.action) {
            ReminderScheduler.ACTION_TASK, ReminderScheduler.ACTION_SNOOZE -> {
                val task = c.tasks.get(id)
                if (task != null && task.isOpen) {
                    val kind = if (intent.action == ReminderScheduler.ACTION_SNOOZE) 'S' else intent.getStringExtra(ReminderScheduler.EXTRA_KIND)?.firstOrNull() ?: 'S'
                    val fresh = intent.action == ReminderScheduler.ACTION_SNOOZE || run {
                        // Ignore alarms that no longer match the task (edited since scheduling).
                        val expected = intent.getLongExtra(ReminderScheduler.EXTRA_EXPECTED, 0)
                        val now = c.reminderScheduler.triggerFor(task, kind)
                        now != null && abs(now - expected) < 60_000
                    }
                    if (fresh && !(kind == 'S' && task.state == TaskState.IN_PROGRESS)) {
                        val emoji = task.categoryId?.let { cid -> c.tasks.categoriesNow().firstOrNull { it.id == cid }?.emoji }
                        c.notifier.showTask(task, kind, s, emoji)
                    }
                }
            }
            ReminderScheduler.ACTION_PLAN -> {
                c.tasks.materialize(today + 1, today + 1)
                c.notifier.showPlanning(s, c.tasks.getDay(today + 1).size)
            }
            ReminderScheduler.ACTION_REVIEW -> {
                val tasks = c.tasks.getDay(today)
                val sessions = c.focusRepo.observeRange(today, today).first()
                val st = Stats.day(today, tasks, sessions, today, DayTime.nowMinute(), s.focusGoalMinutes)
                val text = if (st.total == 0) "No tasks today. Review your day and plan tomorrow."
                else "Completed ${st.completed} of ${st.total} · ${st.completionPercent}% · Focus ${DayTime.formatDuration(st.focusMinutes)}" +
                    if (st.open + st.missed > 0) "\n${st.open + st.missed} unfinished — carry them forward?" else ""
                c.notifier.showReview(s, "Today's Performance 🌙", text)
            }
            ReminderScheduler.ACTION_HABIT -> {
                val h = c.habits.get(id)
                if (h != null && !h.archived && !c.habits.isDone(id, today)) {
                    c.notifier.showHabit(s, id, "${h.emoji} ${h.name}", "Time for your habit. Tap Done when it's finished.")
                }
            }
            ReminderScheduler.ACTION_DATE -> {
                c.dates.get(id)?.let { d ->
                    val before = intent.getStringExtra(ReminderScheduler.EXTRA_KIND) == "B"
                    val emoji = if (d.kind.equals("Birthday", true)) "🎂" else "📅"
                    val whenText = if (before) "In ${d.remindDaysBefore} day${if (d.remindDaysBefore > 1) "s" else ""}" else "Today"
                    c.notifier.showDate(s, d.id, "$emoji $whenText: ${d.title}", d.kind)
                }
            }
        }
        c.refreshNow()
    }
}

/** Buttons on task / habit notifications. */
class NotificationActionReceiver : BroadcastReceiver() {
    companion object {
        const val ACT_START = "com.daypilot.ACT_START"
        const val ACT_COMPLETE = "com.daypilot.ACT_COMPLETE"
        const val ACT_SKIP = "com.daypilot.ACT_SKIP"
        const val ACT_SNOOZE = "com.daypilot.ACT_SNOOZE"
        const val ACT_EXTEND = "com.daypilot.ACT_EXTEND"
        const val ACT_HABIT_DONE = "com.daypilot.ACT_HABIT_DONE"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_HABIT_ID = "habit_id"
        const val EXTRA_VALUE = "value"
    }

    override fun onReceive(context: Context, intent: Intent) = work {
        val c = context.container
        val id = intent.getLongExtra(EXTRA_TASK_ID, 0)
        val value = intent.getIntExtra(EXTRA_VALUE, 0)
        when (intent.action) {
            ACT_START -> c.tasks.setState(id, TaskState.IN_PROGRESS)
            ACT_COMPLETE -> c.tasks.setState(id, TaskState.COMPLETED)
            ACT_SKIP -> c.tasks.setState(id, TaskState.SKIPPED)
            ACT_SNOOZE -> c.reminderScheduler.snoozeTask(id, value.takeIf { it > 0 } ?: 10)
            ACT_EXTEND -> c.tasks.get(id)?.let { c.tasks.save(it.copy(durationMinutes = it.durationMinutes + value)) }
            ACT_HABIT_DONE -> {
                val hid = intent.getLongExtra(EXTRA_HABIT_ID, 0)
                c.habits.setDone(hid, DayTime.today(), true)
                c.notifier.cancel(Notifier.habitNotificationId(hid))
            }
        }
        if (intent.action != ACT_HABIT_DONE) c.notifier.cancel(Notifier.taskNotificationId(id))
        c.refreshNow()
    }
}

/** Focus timer end and notification buttons. */
class FocusReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_END = "com.daypilot.FOCUS_END"
        const val ACTION_PAUSE = "com.daypilot.FOCUS_PAUSE"
        const val ACTION_RESUME = "com.daypilot.FOCUS_RESUME"
        const val ACTION_STOP = "com.daypilot.FOCUS_STOP"
    }

    override fun onReceive(context: Context, intent: Intent) = work {
        val c = context.container
        val s = c.settings.current()
        when (intent.action) {
            ACTION_END -> c.focus.onCountdownFinished(s)
            ACTION_PAUSE -> c.focus.pause()
            ACTION_RESUME -> c.focus.start(s)
            ACTION_STOP -> c.focus.reset(s)
        }
        com.daypilot.widget.WidgetUpdater.updateAll(context)
    }
}

/**
 * Restores everything after reboot, app update, time / timezone change and exact-alarm permission
 * changes. Alarms are wall-clock based, so recomputing them in the new zone handles DST and travel.
 * Note: after a reboot this runs once the device is unlocked for the first time (the database lives
 * in credential-protected storage).
 */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ok = intent.action in setOf(
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_DATE_CHANGED, "android.intent.action.QUICKBOOT_POWERON",
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
        if (!ok) return
        work {
            val c = context.container
            c.alarms.rescheduleAll()
            c.focus.restore(c.settings.current())
            c.refreshNow()
        }
    }
}
