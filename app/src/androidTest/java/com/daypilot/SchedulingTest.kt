package com.daypilot

import android.Manifest
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import com.daypilot.data.db.AlarmEntity
import com.daypilot.data.db.TaskEntity
import com.daypilot.domain.DayMask
import com.daypilot.domain.DayTime
import com.daypilot.domain.ReminderOffset
import com.daypilot.domain.TaskState
import com.daypilot.scheduling.AlarmService
import com.daypilot.scheduling.NotificationActionReceiver
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs against the real app container and AlarmManager on a device/emulator: checks that alarms are
 * armed, re-armed after edits and removed after deletes, that notification buttons work, and that a
 * test alarm really rings and can be snoozed/dismissed.
 */
@RunWith(AndroidJUnit4::class)
class SchedulingTest {
    @get:Rule val notifications: GrantPermissionRule =
        if (android.os.Build.VERSION.SDK_INT >= 33) GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS) else GrantPermissionRule.grant()

    private val app = ApplicationProvider.getApplicationContext<DayPilotApp>()
    private val c = app.container
    private val created = ArrayList<Long>()
    private val createdAlarms = ArrayList<Long>()

    @Before fun setUp() = runBlocking { c.settings.update { it.copy(onboarded = true) } }

    @After fun tearDown() = runBlocking {
        created.forEach { id -> c.tasks.get(id)?.let { c.tasks.delete(it, today = DayTime.today()) } }
        createdAlarms.forEach { c.alarms.delete(it) }
        c.refreshNow()
    }

    private suspend fun add(t: TaskEntity) = c.tasks.save(t).also { created += it }

    @Test fun taskRemindersAreArmedMovedAndRemoved() = runBlocking {
        val tomorrow = DayTime.today() + 1
        val id = add(TaskEntity(title = "Instrumented", epochDay = tomorrow, startMinute = 10 * 60, durationMinutes = 60, reminderOffset = 15))
        c.refreshNow()
        assertTrue(c.reminderScheduler.isScheduled("task:$id:R"))
        assertTrue(c.reminderScheduler.isScheduled("task:$id:S"))
        assertTrue(c.reminderScheduler.isScheduled("task:$id:E"))

        // Edited after scheduling: turning reminders off removes all three alarms.
        c.tasks.save(c.tasks.get(id)!!.copy(reminderOffset = ReminderOffset.NONE)); c.refreshNow()
        assertFalse(c.reminderScheduler.isScheduled("task:$id:S"))

        c.tasks.save(c.tasks.get(id)!!.copy(reminderOffset = ReminderOffset.AT_START)); c.refreshNow()
        assertFalse(c.reminderScheduler.isScheduled("task:$id:R"))
        assertTrue(c.reminderScheduler.isScheduled("task:$id:S"))

        // Completed tasks get no further notifications; deleted tasks lose their alarms.
        c.tasks.setState(id, TaskState.COMPLETED); c.refreshNow()
        assertFalse(c.reminderScheduler.isScheduled("task:$id:E"))
        c.tasks.setState(id, TaskState.PENDING); c.refreshNow()
        c.tasks.delete(c.tasks.get(id)!!, today = DayTime.today()); created.remove(id); c.refreshNow()
        assertFalse(c.reminderScheduler.isScheduled("task:$id:S"))
    }

    @Test fun taskCrossingMidnightGetsEndReminderNextDay() = runBlocking {
        val today = DayTime.today()
        val id = add(TaskEntity(title = "Late night", epochDay = today + 1, startMinute = 23 * 60 + 30, durationMinutes = 90))
        c.refreshNow()
        assertTrue(c.reminderScheduler.isScheduled("task:$id:E"))
        val t = c.tasks.get(id)!!
        assertEquals(DayTime.toMillis(today + 2, 60), c.reminderScheduler.triggerFor(t, 'E'))
    }

    @Test fun dailyRemindersFollowSettings() = runBlocking {
        c.settings.update { it.copy(planningEnabled = true, reviewEnabled = true) }; c.refreshNow()
        assertTrue(c.reminderScheduler.isScheduled("plan")); assertTrue(c.reminderScheduler.isScheduled("review"))
        assertTrue(c.reminderScheduler.isScheduled("midnight"))
        c.settings.update { it.copy(planningEnabled = false) }; c.refreshNow()
        assertFalse(c.reminderScheduler.isScheduled("plan"))
        c.settings.update { it.copy(planningEnabled = true) }; c.refreshNow()
    }

    @Test fun notificationCompleteButtonUpdatesTask() = runBlocking {
        val id = add(TaskEntity(title = "From notification", epochDay = DayTime.today() + 1, startMinute = 600, durationMinutes = 30))
        app.sendBroadcast(
            Intent(app, NotificationActionReceiver::class.java).setAction(NotificationActionReceiver.ACT_COMPLETE)
                .putExtra(NotificationActionReceiver.EXTRA_TASK_ID, id)
        )
        withTimeout(10_000) { while (c.tasks.get(id)!!.state != TaskState.COMPLETED) delay(100) }
        app.sendBroadcast(
            Intent(app, NotificationActionReceiver::class.java).setAction(NotificationActionReceiver.ACT_EXTEND)
                .putExtra(NotificationActionReceiver.EXTRA_TASK_ID, id).putExtra(NotificationActionReceiver.EXTRA_VALUE, 15)
        )
        withTimeout(10_000) { while (c.tasks.get(id)!!.durationMinutes != 45) delay(100) }
    }

    @Test fun wakeAlarmLifecycle() = runBlocking {
        val id = c.alarms.save(AlarmEntity(hour = 6, minute = 0, label = "Test wake", daysMask = DayMask.WEEKDAYS)).also { createdAlarms += it }
        assertTrue(c.alarmScheduler.isScheduled(id))
        c.alarms.setEnabled(c.alarms.get(id)!!, false)
        assertFalse(c.alarmScheduler.isScheduled(id))
        c.alarms.setEnabled(c.alarms.get(id)!!, true)
        c.alarms.snooze(id, 5)
        val a = c.alarms.get(id)!!
        assertNotNull(a.snoozedUntil)
        assertEquals(a.snoozedUntil, c.alarmScheduler.nextTriggerMillis(a))
        c.alarms.onDismissed(id) // repeating alarm stays on, snooze cleared
        assertTrue(c.alarms.get(id)!!.enabled); assertEquals(null, c.alarms.get(id)!!.snoozedUntil)

        val once = c.alarms.save(AlarmEntity(hour = 7, minute = 0, daysMask = 0)).also { createdAlarms += it }
        c.alarms.onDismissed(once)
        assertFalse("one-off alarm switches off after ringing", c.alarms.get(once)!!.enabled)
        assertFalse(c.alarmScheduler.isScheduled(once))
    }

    @Test fun testAlarmRingsAndCanBeSnoozedAndDismissed() = runBlocking {
        c.alarmScheduler.scheduleTest(0, 2)
        withTimeout(20_000) { while (AlarmService.ringing.value == null) delay(200) }
        AlarmService.command(app, AlarmService.ACTION_SNOOZE, 5)
        withTimeout(10_000) { while (AlarmService.ringing.value != null) delay(200) }

        c.alarmScheduler.scheduleTest(0, 2)
        withTimeout(20_000) { while (AlarmService.ringing.value == null) delay(200) }
        AlarmService.command(app, AlarmService.ACTION_DISMISS)
        withTimeout(10_000) { while (AlarmService.ringing.value != null) delay(200) }
    }

    @Test fun restoreAfterRebootBroadcastReArmsAlarms() = runBlocking {
        val id = c.alarms.save(AlarmEntity(hour = 5, minute = 30, daysMask = DayMask.ALL)).also { createdAlarms += it }
        c.alarmScheduler.cancel(id) // simulate the system dropping alarms (reboot / force-stop)
        assertFalse(c.alarmScheduler.isScheduled(id))
        // The same code path the BOOT_COMPLETED / TIME_SET / TIMEZONE_CHANGED receiver runs:
        c.alarms.rescheduleAll(); c.refreshNow()
        assertTrue(c.alarmScheduler.isScheduled(id))
    }
}
