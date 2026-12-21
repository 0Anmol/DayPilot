package com.daypilot.scheduling

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.daypilot.data.db.AlarmEntity
import com.daypilot.domain.AlarmTime
import com.daypilot.ui.MainActivity
import java.time.ZonedDateTime

/** Schedules wake-up alarms with AlarmManager.setAlarmClock (exact, shown in the status bar, Doze-proof). */
class AlarmScheduler(private val ctx: Context) {
    private val am = ctx.getSystemService(AlarmManager::class.java)

    fun canScheduleExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()

    fun nextTriggerMillis(a: AlarmEntity, nowMillis: Long = System.currentTimeMillis()): Long =
        a.snoozedUntil?.takeIf { it > nowMillis }
            ?: AlarmTime.next(a.hour, a.minute, a.daysMask, ZonedDateTime.now()).toInstant().toEpochMilli()

    fun schedule(a: AlarmEntity) {
        cancel(a.id)
        if (!a.enabled) return
        setAt(a.id, nextTriggerMillis(a))
    }

    /** Rings a test alarm after [seconds] using the settings of [alarmId] (or defaults when 0). */
    fun scheduleTest(alarmId: Long, seconds: Int) = setAt(alarmId, System.currentTimeMillis() + seconds * 1000L, test = true)

    private fun setAt(id: Long, trigger: Long, test: Boolean = false) {
        val pi = firePi(id, test)
        if (canScheduleExact()) {
            val show = PendingIntent.getActivity(
                ctx, 7000 + (id % 1000).toInt(), MainActivity.intent(ctx, "alarms"),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(trigger, show), pi)
        } else {
            // Exact alarms not permitted: best effort. The status screen explains how to fix this.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        }
    }

    fun cancel(id: Long) {
        val pi = firePi(id, false)
        am.cancel(pi)
        pi.cancel()
    }

    /** True when the wake-up alarm [id] is armed. */
    fun isScheduled(id: Long): Boolean =
        PendingIntent.getBroadcast(ctx, 0, fireIntent(id, false), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) != null

    private fun fireIntent(id: Long, test: Boolean) = Intent(ctx, AlarmReceiver::class.java)
        .setAction(AlarmReceiver.ACTION_FIRE)
        .setData(Uri.parse("daypilot://alarm/$id${if (test) "/test" else ""}"))
        .putExtra(AlarmReceiver.EXTRA_ALARM_ID, id)
        .putExtra(AlarmReceiver.EXTRA_TEST, test)

    private fun firePi(id: Long, test: Boolean): PendingIntent =
        PendingIntent.getBroadcast(ctx, 0, fireIntent(id, test), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
