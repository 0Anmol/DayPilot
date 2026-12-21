package com.daypilot.scheduling

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.daypilot.R
import com.daypilot.data.db.TaskEntity
import com.daypilot.data.prefs.NotifType
import com.daypilot.data.prefs.UserSettings
import com.daypilot.domain.DayTime
import com.daypilot.domain.Defaults
import com.daypilot.ui.MainActivity

class Notifier(private val ctx: Context) {

    companion object {
        const val CH_ALARM = "alarm"
        const val CH_TASKS = "tasks"
        const val CH_PLANNING = "planning"
        const val CH_REVIEW = "review"
        const val CH_HABITS = "habits"
        const val CH_DATES = "dates"
        const val CH_FOCUS = "focus"
        const val CH_FOCUS_ALERT = "focus_alert"
        const val CH_GENERAL = "general"

        const val ID_ALARM = 4001
        const val ID_FOCUS = 4002
        const val ID_FOCUS_ALERT = 4003
        const val ID_PLANNING = 4004
        const val ID_REVIEW = 4005
        const val ID_MORNING = 4006
        const val ID_ALARM_INFO = 4007

        /** R = heads-up reminder, S = start, E = end. */
        fun taskNotificationId(taskId: Long): Int = 1_000_000 + (taskId % 1_000_000).toInt()
        fun habitNotificationId(id: Long) = 2_000_000 + (id % 100_000).toInt()
        fun dateNotificationId(id: Long) = 3_000_000 + (id % 100_000).toInt()
    }

    private val nm = NotificationManagerCompat.from(ctx)

    fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val sys = ctx.getSystemService(NotificationManager::class.java)
        fun ch(id: String, name: String, importance: Int, desc: String, silent: Boolean = false) =
            NotificationChannel(id, name, importance).apply {
                description = desc
                if (silent) setSound(null, null)
            }
        sys.createNotificationChannels(
            listOf(
                // The alarm sound is played by AlarmService so it can ramp up the volume.
                ch(CH_ALARM, "Wake-up alarms", NotificationManager.IMPORTANCE_HIGH, "Ringing alarms with snooze and dismiss", silent = true)
                    .apply { setBypassDnd(true); lockscreenVisibility = Notification.VISIBILITY_PUBLIC; enableVibration(false) },
                ch(CH_TASKS, "Task reminders", NotificationManager.IMPORTANCE_HIGH, "Upcoming tasks, task start and end"),
                ch(CH_PLANNING, "Evening planning", NotificationManager.IMPORTANCE_DEFAULT, "Reminder to plan tomorrow"),
                ch(CH_REVIEW, "Daily summary", NotificationManager.IMPORTANCE_DEFAULT, "Night review and performance report"),
                ch(CH_HABITS, "Habit reminders", NotificationManager.IMPORTANCE_DEFAULT, "Reminders to check in your habits"),
                ch(CH_DATES, "Important dates", NotificationManager.IMPORTANCE_DEFAULT, "Birthdays and important dates"),
                ch(CH_FOCUS, "Focus timer (running)", NotificationManager.IMPORTANCE_LOW, "Shows the running focus timer", silent = true),
                ch(CH_FOCUS_ALERT, "Focus timer alerts", NotificationManager.IMPORTANCE_HIGH, "Session and break finished"),
                ch(CH_GENERAL, "General", NotificationManager.IMPORTANCE_DEFAULT, "Morning plan, missed alarms and other messages"),
            )
        )
    }

    fun permissionGranted(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun enabled(): Boolean = permissionGranted() && nm.areNotificationsEnabled()

    @SuppressLint("MissingPermission")
    fun post(id: Int, n: Notification) {
        if (!permissionGranted()) return
        runCatching { nm.notify(id, n) }
    }

    fun cancel(id: Int) = nm.cancel(id)

    fun openAppIntent(dest: String, requestCode: Int = dest.hashCode()): PendingIntent =
        PendingIntent.getActivity(
            ctx, requestCode, MainActivity.intent(ctx, dest),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Returns null when the type is muted. During quiet hours the notification is posted silently. */
    fun builder(channel: String, s: UserSettings, type: NotifType?): NotificationCompat.Builder? {
        if (type != null && type in s.muted) return null
        val quiet = s.quietEnabled && DayTime.inWindow(DayTime.nowMinute(), s.quietStart, s.quietEnd)
        return NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_daypilot)
            .setColor(0xFF6366F1.toInt())
            .setAutoCancel(true)
            .setSilent(quiet)
    }

    private fun actionPi(action: String, taskId: Long, extra: Int = 0): PendingIntent {
        val i = Intent(ctx, NotificationActionReceiver::class.java)
            .setAction(action)
            .setData(Uri.parse("daypilot://action/$action/$taskId/$extra"))
            .putExtra(NotificationActionReceiver.EXTRA_TASK_ID, taskId)
            .putExtra(NotificationActionReceiver.EXTRA_VALUE, extra)
        return PendingIntent.getBroadcast(ctx, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun showTask(task: TaskEntity, kind: Char, s: UserSettings, categoryEmoji: String?) {
        val type = when (kind) { 'R' -> NotifType.TASK_REMINDER; 'E' -> NotifType.TASK_END; else -> NotifType.TASK_START }
        val b = builder(CH_TASKS, s, type) ?: return
        val icon = task.icon.ifBlank { categoryEmoji ?: "" }
        val range = DayTime.formatRange(task.startMinute, task.durationMinutes, s.use24h)
        val open = openAppIntent("task:${task.id}", (task.id * 10 + 1).toInt())
        b.setContentIntent(open).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
        val line = Defaults.encouragements[(task.id % Defaults.encouragements.size).toInt()]
        when (kind) {
            'R' -> {
                val mins = task.reminderOffset
                b.setContentTitle("Up next in $mins min: ${task.title} $icon".trim())
                    .setContentText(range)
                    .addAction(0, "Start", actionPi(NotificationActionReceiver.ACT_START, task.id))
                    .addAction(0, "Snooze", actionPi(NotificationActionReceiver.ACT_SNOOZE, task.id, 10))
                    .addAction(0, "Skip", actionPi(NotificationActionReceiver.ACT_SKIP, task.id))
            }
            'E' -> {
                b.setContentTitle("Time's up: ${task.title} $icon".trim())
                    .setContentText("Did you finish? Mark it complete or move it.")
                    .addAction(0, "Mark complete", actionPi(NotificationActionReceiver.ACT_COMPLETE, task.id))
                    .addAction(0, "+15 min", actionPi(NotificationActionReceiver.ACT_EXTEND, task.id, 15))
                    .addAction(0, "Reschedule", openAppIntent("reschedule:${task.id}", (task.id * 10 + 2).toInt()))
            }
            else -> {
                b.setContentTitle("Time for ${task.title} $icon".trim())
                    .setContentText(range)
                    .setStyle(NotificationCompat.BigTextStyle().bigText("$range\n$line"))
                    .addAction(0, "Start", actionPi(NotificationActionReceiver.ACT_START, task.id))
                    .addAction(0, "Mark complete", actionPi(NotificationActionReceiver.ACT_COMPLETE, task.id))
                    .addAction(0, "Snooze", actionPi(NotificationActionReceiver.ACT_SNOOZE, task.id, 10))
            }
        }
        post(taskNotificationId(task.id), b.build())
    }

    fun showPlanning(s: UserSettings, tomorrowCount: Int) {
        val b = builder(CH_PLANNING, s, NotifType.PLANNING) ?: return
        val text = if (tomorrowCount == 0) "Tomorrow is empty. Take 5 minutes to plan it." else "$tomorrowCount tasks planned so far. Review and finish your plan."
        post(ID_PLANNING, b.setContentTitle("Let's plan your tomorrow 📝").setContentText(text)
            .setContentIntent(openAppIntent("planner:tomorrow")).build())
    }

    fun showReview(s: UserSettings, title: String, text: String) {
        val b = builder(CH_REVIEW, s, NotifType.REVIEW) ?: return
        post(ID_REVIEW, b.setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent("review:today")).build())
    }

    fun showHabit(s: UserSettings, habitId: Long, title: String, text: String) {
        val b = builder(CH_HABITS, s, NotifType.HABIT) ?: return
        val done = Intent(ctx, NotificationActionReceiver::class.java)
            .setAction(NotificationActionReceiver.ACT_HABIT_DONE)
            .setData(Uri.parse("daypilot://habit/$habitId"))
            .putExtra(NotificationActionReceiver.EXTRA_HABIT_ID, habitId)
        val pi = PendingIntent.getBroadcast(ctx, 0, done, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        post(habitNotificationId(habitId), b.setContentTitle(title).setContentText(text)
            .setContentIntent(openAppIntent("habits")).addAction(0, "Done ✓", pi).build())
    }

    fun showDate(s: UserSettings, id: Long, title: String, text: String) {
        val b = builder(CH_DATES, s, NotifType.IMPORTANT_DATE) ?: return
        post(dateNotificationId(id), b.setContentTitle(title).setContentText(text).setContentIntent(openAppIntent("dates")).build())
    }

    fun showGeneral(id: Int, title: String, text: String, dest: String) {
        val b = NotificationCompat.Builder(ctx, CH_GENERAL)
            .setSmallIcon(R.drawable.ic_stat_daypilot).setColor(0xFF6366F1.toInt()).setAutoCancel(true)
            .setContentTitle(title).setContentText(text).setContentIntent(openAppIntent(dest))
        post(id, b.build())
    }
}
