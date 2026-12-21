package com.daypilot.scheduling

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

data class StatusItem(
    val title: String,
    val ok: Boolean,
    val detail: String,
    val fix: Intent?,
    val fixLabel: String = "Fix",
    val required: Boolean = true,
)

/** Checks everything that alarms and reminders depend on, with a settings shortcut for each. */
object SystemStatus {

    private fun appDetails(ctx: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))

    fun notificationSettings(ctx: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)

    fun exactAlarmSettings(ctx: Context): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))
        else null

    fun check(ctx: Context): List<StatusItem> {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val pm = ctx.getSystemService(PowerManager::class.java)
        val am = ctx.getSystemService(android.app.AlarmManager::class.java)
        val notifier = Notifier(ctx)
        val items = ArrayList<StatusItem>()

        val notifOk = notifier.enabled()
        items += StatusItem(
            "Notifications", notifOk,
            if (notifOk) "Allowed. Reminders and alarms can be shown."
            else "Blocked. You will not see task reminders, and alarms can only ring if the screen is on.",
            notificationSettings(ctx),
        )

        val alarmChannel = if (Build.VERSION.SDK_INT >= 26) nm.getNotificationChannel(Notifier.CH_ALARM) else null
        val chOk = alarmChannel == null || alarmChannel.importance >= NotificationManager.IMPORTANCE_HIGH
        items += StatusItem(
            "Alarm notification channel", chOk,
            if (chOk) "Set to high importance." else "The \"Wake-up alarms\" channel was lowered or turned off; alarms may not appear over other apps.",
            if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, Notifier.CH_ALARM) else null,
        )

        val exactOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        items += StatusItem(
            "Exact alarms", exactOk,
            if (exactOk) "Allowed. Alarms and reminders fire on time."
            else "Not allowed. Alarms and reminders may be delayed by several minutes.",
            exactAlarmSettings(ctx),
        )

        if (Build.VERSION.SDK_INT >= 34) {
            val fsOk = nm.canUseFullScreenIntent()
            items += StatusItem(
                "Full-screen alarm", fsOk,
                if (fsOk) "Alarms can open over the lock screen."
                else "Not allowed. Alarms still ring, but show as a heads-up notification instead of a full screen.",
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}")),
            )
        }

        val battOk = pm.isIgnoringBatteryOptimizations(ctx.packageName)
        items += StatusItem(
            "Battery optimisation", battOk,
            if (battOk) "DayPilot is exempt from battery optimisation."
            else "Optimised (default). Usually fine for alarms, but some phones (Xiaomi, Oppo, Vivo, Realme, OnePlus, Samsung \"sleeping apps\") delay reminders unless you set DayPilot to \"Unrestricted\".",
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), "Open", required = false,
        )

        if (Build.VERSION.SDK_INT >= 28) {
            val restricted = ctx.getSystemService(ActivityManager::class.java).isBackgroundRestricted
            items += StatusItem(
                "Background activity", !restricted,
                if (!restricted) "Not restricted." else "Background use is restricted for DayPilot. Reminders will not work reliably.",
                appDetails(ctx),
            )
        }

        val dndOk = nm.isNotificationPolicyAccessGranted
        items += StatusItem(
            "Do Not Disturb access (optional)", dndOk,
            if (dndOk) "Focus mode can silence notifications." else "Only needed if you want Focus mode to silence other notifications.",
            Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS), "Grant", required = false,
        )
        return items
    }
}
