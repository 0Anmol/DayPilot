package com.daypilot.ui.focus

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.daypilot.container
import com.daypilot.domain.DayTime
import com.daypilot.scheduling.FocusEngine
import com.daypilot.scheduling.FocusMode
import com.daypilot.scheduling.FocusPhase
import com.daypilot.scheduling.FocusState
import com.daypilot.ui.DPScaffold
import com.daypilot.ui.common.DPCard
import com.daypilot.ui.common.ProgressRing
import com.daypilot.ui.common.StatTile
import com.daypilot.ui.common.rememberNow
import com.daypilot.ui.editor.NumberDialog
import com.daypilot.ui.theme.DP
import com.daypilot.ui.theme.LocalSettings
import com.daypilot.ui.theme.MonoDigits
import kotlinx.coroutines.launch

private fun timeText(st: FocusState, now: Long) =
    FocusEngine.formatMs(if (st.mode == FocusMode.STOPWATCH) st.elapsed(now) else st.remaining(now))

private fun progressOf(st: FocusState, now: Long): Float = when {
    st.mode == FocusMode.STOPWATCH -> ((st.elapsed(now) / 1000) % 60) / 60f
    st.totalMs <= 0 -> 0f
    else -> 1f - st.remaining(now).toFloat() / st.totalMs
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusScreen(nav: NavController) {
    val c = LocalContext.current.container
    val s = LocalSettings.current
    val st by c.focus.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val today = DayTime.today()
    val tasks by remember { c.tasks.observeDay(today) }.collectAsStateWithLifecycle(emptyList())
    val sessions by remember { c.focusRepo.observeRange(today, today) }.collectAsStateWithLifecycle(emptyList())
    val now = rememberNow(if (st.running) 250 else 1000)
    var taskMenu by remember { mutableStateOf(false) }
    var customDialog by remember { mutableStateOf(false) }
    LaunchedEffect(s.pomodoroWork, s.shortBreak, s.longBreak) { c.focus.syncIdle(s) }

    val color = when {
        st.mode == FocusMode.POMODORO && st.phase != FocusPhase.WORK -> DP.Success
        st.mode == FocusMode.STOPWATCH -> DP.Secondary
        else -> MaterialTheme.colorScheme.primary
    }

    DPScaffold(title = "Focus", actions = { IconButton(onClick = { nav.navigate("focusFull") }) { Icon(Icons.Outlined.Fullscreen, "Full-screen focus mode") } }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                FocusMode.entries.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = st.mode == m, enabled = !st.active || st.mode == m,
                        onClick = { scope.launch { c.focus.selectMode(m, s) } },
                        shape = SegmentedButtonDefaults.itemShape(i, FocusMode.entries.size),
                    ) { Text(m.label) }
                }
            }
            Box {
                OutlinedButton(onClick = { taskMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(st.taskTitle?.let { "Working on: $it" } ?: "Link a task (optional)", maxLines = 1)
                }
                DropdownMenu(taskMenu, { taskMenu = false }) {
                    DropdownMenuItem(text = { Text("No task") }, onClick = { taskMenu = false; scope.launch { c.focus.attachTask(null, null) } })
                    tasks.filter { it.isOpen }.forEach { t ->
                        DropdownMenuItem(
                            text = { Text("${DayTime.formatMinute(t.startMinute, s.use24h)} · ${t.title}") },
                            onClick = { taskMenu = false; scope.launch { c.focus.attachTask(t.id, t.title) } },
                        )
                    }
                }
            }
            Text(
                if (st.mode == FocusMode.POMODORO) "${st.phase.label} · ${st.completedWork} session${if (st.completedWork == 1) "" else "s"} done" else st.mode.label,
                style = MaterialTheme.typography.titleMedium, color = color,
            )
            ProgressRing(progressOf(st, now), size = 260.dp, stroke = 14.dp, color = color) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(timeText(st, now), style = MaterialTheme.typography.displayMedium.merge(MonoDigits), fontWeight = FontWeight.Bold)
                    Text(
                        when { st.running -> "Running"; st.paused -> "Paused"; else -> "Ready" },
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (st.mode == FocusMode.TIMER && !st.active) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                listOf(5, 10, 15, 20, 30, 45, 60, 90).forEach { m ->
                    FilterChip(st.timerMinutes == m, { scope.launch { c.focus.setTimerMinutes(m, s) } }, { Text("${m}m") })
                }
                FilterChip(false, { customDialog = true }, { Text("Custom") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = { scope.launch { c.focus.reset(s) } }, modifier = Modifier.size(56.dp), enabled = st.active) {
                    Icon(if (st.mode == FocusMode.STOPWATCH) Icons.Outlined.Stop else Icons.Outlined.Refresh, if (st.mode == FocusMode.STOPWATCH) "Stop and save" else "Reset")
                }
                FilledIconButton(
                    onClick = { scope.launch { if (st.running) c.focus.pause() else c.focus.start(s) } },
                    modifier = Modifier.size(84.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = color),
                ) { Icon(if (st.running) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (st.running) "Pause" else if (st.paused) "Resume" else "Start", Modifier.size(40.dp)) }
                FilledTonalIconButton(onClick = { scope.launch { c.focus.skip(s) } }, modifier = Modifier.size(56.dp), enabled = st.mode == FocusMode.POMODORO) {
                    Icon(Icons.Outlined.SkipNext, "Skip to next phase")
                }
            }
            if (st.mode == FocusMode.POMODORO) Text(
                "${s.pomodoroWork} min focus · ${s.shortBreak} min break · ${s.longBreak} min long break every ${s.sessionsBeforeLong} sessions",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val totalToday = sessions.sumOf { it.minutes }
            DPCard(Modifier.fillMaxWidth()) {
                Text("Today", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("focused", DayTime.formatDuration(totalToday), Modifier.weight(1f))
                    StatTile("sessions", "${sessions.size}", Modifier.weight(1f), DP.Secondary)
                    StatTile("goal", "${(totalToday * 100 / s.focusGoalMinutes.coerceAtLeast(1)).coerceAtMost(999)}%", Modifier.weight(1f), DP.Success)
                }
                sessions.takeLast(5).reversed().forEach { fs ->
                    Text(
                        "${DayTime.formatMinute(DayTime.minuteOf(fs.startedAt), s.use24h)} · ${fs.minutes} min · ${fs.kind}" +
                            (fs.taskId?.let { id -> tasks.firstOrNull { it.id == id }?.title?.let { " · $it" } } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            if (s.focusSilence) Text(
                "Notifications are silenced during focus sessions when Do Not Disturb access is granted (Settings → System status).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
    if (customDialog) NumberDialog("Timer minutes", st.timerMinutes, 1..600, { customDialog = false }) { m ->
        scope.launch { c.focus.setTimerMinutes(m, s) }; customDialog = false
    }
}

/** Distraction-free full-screen mode: hides system bars and keeps the screen on while visible. */
@Composable
fun FocusFullScreen(nav: NavController) {
    val c = LocalContext.current.container
    val s = LocalSettings.current
    val st by c.focus.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val now = rememberNow(250)
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val ctrl = window?.let { WindowCompat.getInsetsController(it, view) }
        ctrl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        ctrl?.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        onDispose { ctrl?.show(WindowInsetsCompat.Type.systemBars()); view.keepScreenOn = false }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(enabled = false) {}, contentAlignment = Alignment.Center) {
        IconButton(onClick = { nav.popBackStack() }, modifier = Modifier.align(Alignment.TopEnd).padding(24.dp)) { Icon(Icons.Outlined.Close, "Exit full screen", tint = Color.White) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (st.mode == FocusMode.POMODORO) st.phase.label.uppercase() else st.mode.label.uppercase(), color = Color.White.copy(alpha = 0.6f), letterSpacing = 4.sp)
            st.taskTitle?.let { Text(it, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            Text(timeText(st, now), color = Color.White, fontSize = 88.sp, fontWeight = FontWeight.Light, style = MonoDigits)
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                FilledIconButton(
                    onClick = { scope.launch { if (st.running) c.focus.pause() else c.focus.start(s) } },
                    modifier = Modifier.size(72.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White.copy(alpha = 0.15f), contentColor = Color.White),
                ) { Icon(if (st.running) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (st.running) "Pause" else "Start", Modifier.size(36.dp)) }
                FilledIconButton(
                    onClick = { scope.launch { c.focus.reset(s) } }, enabled = st.active,
                    modifier = Modifier.size(72.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White.copy(alpha = 0.15f), contentColor = Color.White),
                ) { Icon(Icons.Outlined.Stop, "Stop", Modifier.size(32.dp)) }
            }
            Spacer(Modifier.width(1.dp))
        }
    }
}
