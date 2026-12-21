package com.daypilot.scheduling

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.daypilot.R
import com.daypilot.data.db.FocusSessionEntity
import com.daypilot.data.prefs.UserSettings
import com.daypilot.data.repo.FocusRepository
import com.daypilot.data.repo.TaskRepository
import com.daypilot.domain.DayTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

enum class FocusMode(val label: String) { POMODORO("Pomodoro"), TIMER("Timer"), STOPWATCH("Stopwatch") }
enum class FocusPhase(val label: String) { WORK("Focus"), SHORT_BREAK("Short break"), LONG_BREAK("Long break") }

data class FocusState(
    val mode: FocusMode = FocusMode.POMODORO,
    val phase: FocusPhase = FocusPhase.WORK,
    val running: Boolean = false,
    val paused: Boolean = false,
    val endAt: Long = 0L,
    val remainingMs: Long = 25 * 60_000L,
    val totalMs: Long = 25 * 60_000L,
    val swBase: Long = 0L,
    val swElapsed: Long = 0L,
    val sessionStart: Long = 0L,
    val completedWork: Int = 0,
    val taskId: Long? = null,
    val taskTitle: String? = null,
    val timerMinutes: Int = 10,
) {
    val active: Boolean get() = running || paused
    fun remaining(now: Long): Long = if (running && mode != FocusMode.STOPWATCH) (endAt - now).coerceAtLeast(0) else remainingMs
    fun elapsed(now: Long): Long = when (mode) {
        FocusMode.STOPWATCH -> if (running) now - swBase else swElapsed
        else -> totalMs - remaining(now)
    }
    val countsAsFocus: Boolean get() = mode != FocusMode.POMODORO || phase == FocusPhase.WORK

    fun toJson(): String = JSONObject().apply {
        put("mode", mode.name); put("phase", phase.name); put("running", running); put("paused", paused)
        put("endAt", endAt); put("remainingMs", remainingMs); put("totalMs", totalMs); put("swBase", swBase)
        put("swElapsed", swElapsed); put("sessionStart", sessionStart); put("completedWork", completedWork)
        put("taskId", taskId ?: -1L); put("taskTitle", taskTitle ?: ""); put("timerMinutes", timerMinutes)
    }.toString()

    companion object {
        fun fromJson(s: String): FocusState? = runCatching {
            val o = JSONObject(s)
            FocusState(
                FocusMode.valueOf(o.getString("mode")), FocusPhase.valueOf(o.getString("phase")),
                o.getBoolean("running"), o.getBoolean("paused"), o.getLong("endAt"), o.getLong("remainingMs"),
                o.getLong("totalMs"), o.getLong("swBase"), o.getLong("swElapsed"), o.getLong("sessionStart"),
                o.getInt("completedWork"), o.getLong("taskId").takeIf { it > 0 }, o.getString("taskTitle").ifBlank { null },
                o.getInt("timerMinutes"),
            )
        }.getOrNull()
    }
}

/**
 * Pomodoro / countdown / stopwatch engine. No service and no ticking in the background: the state
 * stores absolute end times, a single exact alarm fires when a countdown ends, and the ongoing
 * notification uses the system chronometer to show the live time. State survives process death.
 */
class FocusEngine(
    private val ctx: Context,
    private val notifier: Notifier,
    private val tasks: TaskRepository,
    private val sessions: FocusRepository,
) {
    private val prefs = ctx.getSharedPreferences("focus", Context.MODE_PRIVATE)
    private val am = ctx.getSystemService(AlarmManager::class.java)
    private val nm = ctx.getSystemService(NotificationManager::class.java)
    private val mutex = Mutex()
    private val _state = MutableStateFlow(prefs.getString("state", null)?.let { FocusState.fromJson(it) } ?: FocusState())
    val state: StateFlow<FocusState> = _state

    private fun phaseMs(phase: FocusPhase, mode: FocusMode, s: UserSettings, timerMinutes: Int): Long = 60_000L * when (mode) {
        FocusMode.TIMER -> timerMinutes
        FocusMode.STOPWATCH -> 0
        FocusMode.POMODORO -> when (phase) {
            FocusPhase.WORK -> s.pomodoroWork
            FocusPhase.SHORT_BREAK -> s.shortBreak
            FocusPhase.LONG_BREAK -> s.longBreak
        }
    }

    private fun save(st: FocusState) {
        _state.value = st
        prefs.edit().putString("state", st.toJson()).apply()
    }

    private fun idle(st: FocusState, s: UserSettings, phase: FocusPhase = st.phase): FocusState {
        val ms = phaseMs(phase, st.mode, s, st.timerMinutes)
        return st.copy(phase = phase, running = false, paused = false, endAt = 0, remainingMs = ms, totalMs = ms, swBase = 0, swElapsed = 0, sessionStart = 0)
    }

    /** Re-applies duration settings while nothing is running. */
    suspend fun syncIdle(s: UserSettings) = mutex.withLock {
        val st = _state.value
        if (!st.active) save(idle(st, s))
    }

    suspend fun selectMode(mode: FocusMode, s: UserSettings) = mutex.withLock {
        val st = _state.value
        if (st.active) return@withLock
        save(idle(st.copy(mode = mode), s, FocusPhase.WORK))
    }

    suspend fun setTimerMinutes(minutes: Int, s: UserSettings) = mutex.withLock {
        val st = _state.value
        if (st.active) return@withLock
        save(idle(st.copy(timerMinutes = minutes.coerceIn(1, 600)), s))
    }

    suspend fun attachTask(id: Long?, title: String?) = mutex.withLock {
        save(_state.value.copy(taskId = id, taskTitle = title))
    }

    suspend fun start(s: UserSettings) = mutex.withLock {
        val now = System.currentTimeMillis()
        var st = _state.value
        if (st.running) return@withLock
        st = if (st.mode == FocusMode.STOPWATCH) {
            st.copy(running = true, paused = false, swBase = now - st.swElapsed, sessionStart = if (st.paused) st.sessionStart else now)
        } else {
            val remaining = if (st.remainingMs <= 0) phaseMs(st.phase, st.mode, s, st.timerMinutes) else st.remainingMs
            st.copy(running = true, paused = false, endAt = now + remaining, sessionStart = if (st.paused) st.sessionStart else now)
        }
        save(st)
        if (st.mode != FocusMode.STOPWATCH) scheduleEnd(st.endAt)
        if (st.countsAsFocus && s.focusSilence) silence(true)
        showOngoing(st)
    }

    suspend fun pause() = mutex.withLock {
        val now = System.currentTimeMillis()
        val st = _state.value
        if (!st.running) return@withLock
        val next = if (st.mode == FocusMode.STOPWATCH) st.copy(running = false, paused = true, swElapsed = now - st.swBase)
        else st.copy(running = false, paused = true, remainingMs = (st.endAt - now).coerceAtLeast(0))
        cancelEnd()
        save(next)
        showOngoing(next)
    }

    /** Stops the session; partial focus time (>= 1 minute) is logged. */
    suspend fun reset(s: UserSettings) = mutex.withLock {
        val st = _state.value
        logIfFocus(st, System.currentTimeMillis())
        cancelEnd()
        silence(false)
        notifier.cancel(Notifier.ID_FOCUS)
        save(idle(st, s, if (st.mode == FocusMode.POMODORO) st.phase else FocusPhase.WORK))
    }

    /** Pomodoro: jump to the next phase. */
    suspend fun skip(s: UserSettings) = mutex.withLock {
        val st = _state.value
        logIfFocus(st, System.currentTimeMillis())
        cancelEnd()
        notifier.cancel(Notifier.ID_FOCUS)
        val (next, completed) = nextPhase(st, s, countWork = false)
        val n = idle(st.copy(completedWork = completed), s, next)
        if (next != FocusPhase.WORK) silence(false)
        save(n)
    }

    private fun nextPhase(st: FocusState, s: UserSettings, countWork: Boolean): Pair<FocusPhase, Int> =
        if (st.phase == FocusPhase.WORK) {
            val c = st.completedWork + if (countWork) 1 else 0
            val long = countWork && c > 0 && c % s.sessionsBeforeLong.coerceAtLeast(1) == 0
            (if (long) FocusPhase.LONG_BREAK else FocusPhase.SHORT_BREAK) to c
        } else FocusPhase.WORK to st.completedWork

    /** Called by the end alarm. Ignores stale alarms. */
    suspend fun onCountdownFinished(s: UserSettings) {
        var alert: Pair<String, String>? = null
        var autoStart = false
        mutex.withLock {
            val now = System.currentTimeMillis()
            val st = _state.value
            if (!st.running || st.mode == FocusMode.STOPWATCH || now < st.endAt - 2_000) return
            logIfFocus(st, st.endAt)
            notifier.cancel(Notifier.ID_FOCUS)
            if (st.mode == FocusMode.TIMER) {
                silence(false)
                save(idle(st, s))
                alert = "Timer finished ⏰" to "${st.timerMinutes} minute timer is done."
            } else {
                val (next, completed) = nextPhase(st, s, countWork = true)
                save(idle(st.copy(completedWork = completed), s, next))
                if (next == FocusPhase.WORK) {
                    alert = "Break over 💪" to "Ready for the next focus session?"
                } else {
                    silence(false)
                    val mins = if (next == FocusPhase.LONG_BREAK) s.longBreak else s.shortBreak
                    alert = "Session complete 🎉" to "Great focus! Take a $mins minute ${if (next == FocusPhase.LONG_BREAK) "long " else ""}break."
                    autoStart = s.autoStartBreaks
                }
            }
        }
        val msg = alert ?: return
        val b = NotificationCompat.Builder(ctx, Notifier.CH_FOCUS_ALERT)
            .setSmallIcon(R.drawable.ic_stat_daypilot).setAutoCancel(true)
            .setContentTitle(msg.first).setContentText(msg.second)
            .setContentIntent(notifier.openAppIntent("focus"))
        notifier.post(Notifier.ID_FOCUS_ALERT, b.build())
        if (autoStart) start(s)
    }

    /** After reboot / process restart: re-arm or finish. */
    suspend fun restore(s: UserSettings) {
        val st = _state.value
        if (!st.running) { if (st.paused) showOngoing(st); return }
        if (st.mode != FocusMode.STOPWATCH && System.currentTimeMillis() >= st.endAt) onCountdownFinished(s)
        else { if (st.mode != FocusMode.STOPWATCH) scheduleEnd(st.endAt); showOngoing(st) }
    }

    private suspend fun logIfFocus(st: FocusState, endMillis: Long) {
        if (!st.active || !st.countsAsFocus || st.sessionStart == 0L) return
        val ms = if (st.mode == FocusMode.STOPWATCH) st.elapsed(endMillis) else st.totalMs - st.remaining(endMillis)
        val minutes = (ms / 60_000L).toInt()
        if (minutes < 1) return
        sessions.log(
            FocusSessionEntity(
                epochDay = DayTime.epochDayOf(st.sessionStart), startedAt = st.sessionStart, endedAt = endMillis,
                minutes = minutes, taskId = st.taskId, kind = st.mode.name.lowercase(),
            )
        )
        st.taskId?.let { tasks.addFocusMinutes(it, minutes) }
    }

    private fun endPi(): PendingIntent = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, FocusReceiver::class.java).setAction(FocusReceiver.ACTION_END),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun scheduleEnd(at: Long) {
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, endPi())
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, endPi())
    }

    private fun cancelEnd() = am.cancel(endPi())

    private fun actionPi(action: String) = PendingIntent.getBroadcast(
        ctx, action.hashCode(), Intent(ctx, FocusReceiver::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun showOngoing(st: FocusState) {
        val now = System.currentTimeMillis()
        val title = buildString {
            append(if (st.mode == FocusMode.POMODORO) "🎯 ${st.phase.label}" else if (st.mode == FocusMode.TIMER) "⏳ Timer" else "⏱️ Stopwatch")
            st.taskTitle?.let { append(" · $it") }
        }
        val b = NotificationCompat.Builder(ctx, Notifier.CH_FOCUS)
            .setSmallIcon(R.drawable.ic_stat_daypilot)
            .setContentTitle(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(notifier.openAppIntent("focus"))
        if (st.running) {
            b.setUsesChronometer(true).setShowWhen(true)
            if (st.mode == FocusMode.STOPWATCH) b.setWhen(st.swBase)
            else b.setWhen(st.endAt).setChronometerCountDown(true)
            b.setContentText(if (st.mode == FocusMode.STOPWATCH) "Running" else "Ends at ${DayTime.formatMinute(DayTime.minuteOf(st.endAt), false)}")
            b.addAction(0, "Pause", actionPi(FocusReceiver.ACTION_PAUSE))
        } else {
            val ms = if (st.mode == FocusMode.STOPWATCH) st.swElapsed else st.remaining(now)
            b.setContentText("Paused · ${formatMs(ms)}${if (st.mode == FocusMode.STOPWATCH) " elapsed" else " left"}")
            b.addAction(0, "Resume", actionPi(FocusReceiver.ACTION_RESUME))
        }
        b.addAction(0, "Stop", actionPi(FocusReceiver.ACTION_STOP))
        notifier.post(Notifier.ID_FOCUS, b.build())
    }

    /** Optional Do Not Disturb while focusing; requires the user to grant DND access. */
    private fun silence(on: Boolean) {
        if (!nm.isNotificationPolicyAccessGranted) return
        if (on) {
            if (!prefs.contains("dnd_prev")) prefs.edit().putInt("dnd_prev", nm.currentInterruptionFilter).apply()
            runCatching { nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY) }
        } else if (prefs.contains("dnd_prev")) {
            runCatching { nm.setInterruptionFilter(prefs.getInt("dnd_prev", NotificationManager.INTERRUPTION_FILTER_ALL)) }
            prefs.edit().remove("dnd_prev").apply()
        }
    }

    companion object {
        fun formatMs(ms: Long): String {
            val total = (ms / 1000).coerceAtLeast(0)
            val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
            return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
        }
    }
}
