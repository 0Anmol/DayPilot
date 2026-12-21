package com.daypilot.scheduling

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.daypilot.R
import com.daypilot.container
import com.daypilot.data.db.AlarmEntity
import com.daypilot.domain.DayTime
import com.daypilot.ui.AlarmActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class RingingAlarm(val id: Long, val label: String, val snoozeMinutes: Int, val startedAt: Long, val test: Boolean)

/**
 * Foreground service that rings an alarm: plays the ringtone on the ALARM stream with an optional
 * volume ramp, vibrates, and shows a full-screen notification that opens [AlarmActivity] over the
 * lock screen. Stops after [AUTO_STOP_MS] if nobody reacts and reports a missed alarm.
 */
class AlarmService : Service() {

    companion object {
        const val ACTION_START = "com.daypilot.ALARM_START"
        const val ACTION_DISMISS = "com.daypilot.ALARM_DISMISS"
        const val ACTION_SNOOZE = "com.daypilot.ALARM_SNOOZE"
        const val EXTRA_ID = "alarm_id"
        const val EXTRA_TEST = "test"
        const val EXTRA_MINUTES = "minutes"
        const val EXTRA_FROM_UI = "from_ui"
        private const val AUTO_STOP_MS = 10 * 60_000L

        private val _ringing = MutableStateFlow<RingingAlarm?>(null)
        val ringing: StateFlow<RingingAlarm?> = _ringing

        fun start(ctx: Context, id: Long, test: Boolean) {
            val i = Intent(ctx, AlarmService::class.java).setAction(ACTION_START).putExtra(EXTRA_ID, id).putExtra(EXTRA_TEST, test)
            ContextCompat.startForegroundService(ctx, i)
        }

        fun command(ctx: Context, action: String, minutes: Int = 0, fromUi: Boolean = false) {
            val i = Intent(ctx, AlarmService::class.java).setAction(action).putExtra(EXTRA_MINUTES, minutes).putExtra(EXTRA_FROM_UI, fromUi)
            ctx.startService(i)
        }

        fun fullScreenNotification(ctx: Context, id: Long, label: String, test: Boolean, snooze: Int): Notification {
            val full = PendingIntent.getActivity(
                ctx, 1, Intent(ctx, AlarmActivity::class.java).putExtra(EXTRA_ID, id).putExtra(EXTRA_TEST, test)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            fun svc(action: String, req: Int, minutes: Int = 0) = PendingIntent.getService(
                ctx, req, Intent(ctx, AlarmService::class.java).setAction(action).putExtra(EXTRA_MINUTES, minutes),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return NotificationCompat.Builder(ctx, Notifier.CH_ALARM)
                .setSmallIcon(R.drawable.ic_stat_daypilot)
                .setContentTitle(label)
                .setContentText("Alarm · ${DayTime.formatMinute(DayTime.nowMinute(), false)}")
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setFullScreenIntent(full, true)
                .setContentIntent(full)
                .addAction(0, "Snooze $snooze min", svc(ACTION_SNOOZE, 2, snooze))
                .addAction(0, "Dismiss", svc(ACTION_DISMISS, 3))
                .build()
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var current: AlarmEntity? = null
    private var currentTest = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val id = intent.getLongExtra(EXTRA_ID, 0)
                val test = intent.getBooleanExtra(EXTRA_TEST, false)
                // Must call startForeground promptly; details are filled in once the alarm is loaded.
                startInForeground(fullScreenNotification(this, id, "Alarm", test, 10))
                begin(id, test)
            }
            ACTION_DISMISS -> finish(dismissed = true, fromUi = intent.getBooleanExtra(EXTRA_FROM_UI, false))
            ACTION_SNOOZE -> snooze(intent.getIntExtra(EXTRA_MINUTES, 0))
            else -> if (_ringing.value == null) stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startInForeground(n: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, Notifier.ID_ALARM, n, type)
    }

    private fun begin(id: Long, test: Boolean) {
        val previous = current
        stopSound()
        if (previous != null && previous.id != id && !currentTest) scope.launch { container.alarms.onDismissed(previous.id) }
        scope.launch {
            val alarm = container.alarms.get(id) ?: AlarmEntity(id = 0, hour = 0, minute = 0, label = "Test alarm", morningBriefing = false)
            current = alarm
            currentTest = test
            _ringing.value = RingingAlarm(alarm.id, alarm.label.ifBlank { "Alarm" }, alarm.snoozeMinutes, System.currentTimeMillis(), test)
            container.notifier.post(Notifier.ID_ALARM, fullScreenNotification(this@AlarmService, alarm.id, alarm.label.ifBlank { "Alarm" }, test, alarm.snoozeMinutes))
            acquireWakeLock()
            playSound(alarm)
            if (alarm.vibrate) vibrate()
            handler.postDelayed(autoStop, AUTO_STOP_MS)
        }
    }

    private val autoStop = Runnable {
        val a = current
        if (a != null) {
            container.notifier.showGeneral(
                Notifier.ID_ALARM_INFO, "Missed alarm: ${a.label}",
                "Rang for 10 minutes without a response.", "morning",
            )
        }
        finish(dismissed = true, fromUi = false)
    }

    private fun snooze(minutes: Int) {
        val a = current ?: return stopAll()
        val m = if (minutes > 0) minutes else a.snoozeMinutes
        stopSound()
        scope.launch {
            if (!currentTest && a.id != 0L) container.alarms.snooze(a.id, m)
            container.notifier.showGeneral(
                Notifier.ID_ALARM_INFO, "Snoozed: ${a.label}",
                "Rings again at ${DayTime.formatMinute(DayTime.minuteOf(System.currentTimeMillis() + m * 60_000L), container.settings.current().use24h)}",
                "alarms",
            )
            stopAll()
        }
    }

    private fun finish(dismissed: Boolean, fromUi: Boolean) {
        val a = current ?: return stopAll()
        stopSound()
        scope.launch {
            if (dismissed && !currentTest && a.id != 0L) {
                container.alarms.onDismissed(a.id)
                if (a.morningBriefing) {
                    val today = DayTime.today()
                    container.settings.update { it.copy(pendingMorningDay = today) }
                    if (!fromUi) {
                        val s = container.settings.current()
                        val count = container.tasks.getDay(today).size
                        container.notifier.showGeneral(
                            Notifier.ID_MORNING, "${DayTime.greeting(DayTime.nowMinute())}, ${s.displayName}! ☀️",
                            if (count > 0) "Your day is planned: $count tasks. Tap to see your schedule." else "No plan yet — tap to plan your day.",
                            "morning",
                        )
                    }
                }
            }
            stopAll()
        }
    }

    private fun stopAll() {
        handler.removeCallbacks(autoStop)
        stopSound()
        current = null
        _ringing.value = null
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun playSound(a: AlarmEntity) {
        val candidates = listOfNotNull(
            a.ringtoneUri?.let { Uri.parse(it) },
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
        )
        for (uri in candidates) {
            val mp = runCatching {
                MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                    )
                    setDataSource(this@AlarmService, uri)
                    isLooping = true
                    prepare()
                }
            }.getOrNull() ?: continue
            player = mp
            if (a.gradualVolume) rampVolume(mp) else mp.setVolume(1f, 1f)
            mp.start()
            return
        }
    }

    /** Gradually increases the volume from 10% to 100% over ~45 seconds. */
    private fun rampVolume(mp: MediaPlayer) {
        var v = 0.1f
        mp.setVolume(v, v)
        handler.post(object : Runnable {
            override fun run() {
                if (player !== mp) return
                v = (v + 0.02f).coerceAtMost(1f)
                runCatching { mp.setVolume(v, v) }
                if (v < 1f) handler.postDelayed(this, 1000)
            }
        })
    }

    @Suppress("DEPRECATION")
    private fun vibrate() {
        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            getSystemService(VibratorManager::class.java).defaultVibrator
        else getSystemService(Vibrator::class.java)
        vibrator = vib
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 700, 500), 0)
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        runCatching { vib.vibrate(effect, attrs) }
    }

    private fun stopSound() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DayPilot:alarm")
            .apply { acquire(AUTO_STOP_MS + 60_000L) }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        releaseWakeLock()
        _ringing.value = null
        scope.cancel()
        super.onDestroy()
    }
}
