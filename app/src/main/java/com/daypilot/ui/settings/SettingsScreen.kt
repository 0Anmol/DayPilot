package com.daypilot.ui.settings

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.daypilot.BuildConfig
import com.daypilot.container
import com.daypilot.data.prefs.NotifType
import com.daypilot.data.prefs.ThemeMode
import com.daypilot.data.prefs.UserSettings
import com.daypilot.domain.DayTime
import com.daypilot.domain.ReminderOffset
import com.daypilot.ui.DPScaffold
import com.daypilot.ui.common.ColorRow
import com.daypilot.ui.common.ConfirmDialog
import com.daypilot.ui.common.TimePickerDialog
import com.daypilot.ui.editor.NumberDialog
import com.daypilot.ui.theme.Accents
import com.daypilot.ui.theme.LocalSettings
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun SettingsScreen(nav: NavController) {
    val ctx = LocalContext.current
    val c = ctx.container
    val s = LocalSettings.current
    val scope = rememberCoroutineScope()
    var timeDialog by remember { mutableStateOf<String?>(null) }
    var numberDialog by remember { mutableStateOf<String?>(null) }
    var textDialog by remember { mutableStateOf<String?>(null) }
    var themeDialog by remember { mutableStateOf(false) }
    var notifDialog by remember { mutableStateOf(false) }
    var reminderDialog by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<String?>(null) }

    fun update(f: (UserSettings) -> UserSettings) = scope.launch { c.settings.update(f); c.requestRefresh() }

    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { c.backup.write(uri, c.backup.exportJson()) }
                .onSuccess { Toast.makeText(ctx, "Backup saved", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(ctx, "Backup failed: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { c.backup.write(uri, c.backup.exportCsv()) }
                .onSuccess { Toast.makeText(ctx, "CSV exported", Toast.LENGTH_SHORT).show() }
                .onFailure { Toast.makeText(ctx, "Export failed: ${it.message}", Toast.LENGTH_LONG).show() }
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching { c.backup.read(uri) }.onSuccess { pendingRestore = it }
            .onFailure { Toast.makeText(ctx, "Could not read file: ${it.message}", Toast.LENGTH_LONG).show() }
    }

    DPScaffold("Settings") { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState())) {
            Section("Profile")
            Item("Name", s.name.ifBlank { "Not set" }) { textDialog = "name" }
            Item("Productivity goals", s.goals.ifBlank { "Not set" }) { textDialog = "goals" }

            Section("Your day")
            Item("Wake-up time", DayTime.formatMinute(s.wakeMinute, s.use24h)) { timeDialog = "wake" }
            Item("Bedtime", DayTime.formatMinute(s.sleepMinute, s.use24h) + " · tasks are never auto-scheduled after this") { timeDialog = "sleep" }
            Item("Alarms", "Wake-up alarms, snooze, ringtone, weekdays/weekends") { nav.navigate("alarms") }

            Section("Reminders & notifications")
            SwitchItem("Evening planning reminder", "“Let's plan your tomorrow.” at ${DayTime.formatMinute(s.planningMinute, s.use24h)}", s.planningEnabled) { v -> update { it.copy(planningEnabled = v) } }
            Item("Planning reminder time", DayTime.formatMinute(s.planningMinute, s.use24h)) { timeDialog = "planning" }
            SwitchItem("Night review & daily summary", "At ${DayTime.formatMinute(s.reviewMinute, s.use24h)}", s.reviewEnabled) { v -> update { it.copy(reviewEnabled = v) } }
            Item("Night review time", DayTime.formatMinute(s.reviewMinute, s.use24h)) { timeDialog = "review" }
            Item("Default task reminder", ReminderOffset.label(s.defaultReminder)) { reminderDialog = true }
            Item("Default task duration", DayTime.formatDuration(s.defaultDuration)) { numberDialog = "duration" }
            Item("Notification types", if (s.muted.isEmpty()) "All on" else "${s.muted.size} muted") { notifDialog = true }
            SwitchItem("Quiet hours", "Notifications arrive silently ${DayTime.formatMinute(s.quietStart, s.use24h)}–${DayTime.formatMinute(s.quietEnd, s.use24h)} (alarms still ring)", s.quietEnabled) { v -> update { it.copy(quietEnabled = v) } }
            if (s.quietEnabled) {
                Item("Quiet hours start", DayTime.formatMinute(s.quietStart, s.use24h)) { timeDialog = "quietStart" }
                Item("Quiet hours end", DayTime.formatMinute(s.quietEnd, s.use24h)) { timeDialog = "quietEnd" }
            }

            Section("Focus")
            Item("Focus session", "${s.pomodoroWork} min") { numberDialog = "work" }
            Item("Short break", "${s.shortBreak} min") { numberDialog = "short" }
            Item("Long break", "${s.longBreak} min") { numberDialog = "long" }
            Item("Sessions before a long break", "${s.sessionsBeforeLong}") { numberDialog = "sessions" }
            SwitchItem("Auto-start breaks", "Start the break timer as soon as a session ends", s.autoStartBreaks) { v -> update { it.copy(autoStartBreaks = v) } }
            SwitchItem("Silence notifications while focusing", "Uses Do Not Disturb (needs your permission)", s.focusSilence) { v ->
                val nm = ctx.getSystemService(NotificationManager::class.java)
                if (v && !nm.isNotificationPolicyAccessGranted) {
                    Toast.makeText(ctx, "Allow Do Not Disturb access for DayPilot, then come back.", Toast.LENGTH_LONG).show()
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                }
                update { it.copy(focusSilence = v) }
            }

            Section("Goals")
            Item("Daily focus goal", DayTime.formatDuration(s.focusGoalMinutes)) { numberDialog = "focusGoal" }
            Item("Daily task completion goal", "${s.dailyTaskGoal}%") { numberDialog = "taskGoal" }

            Section("Appearance")
            Item("Theme", s.theme.label) { themeDialog = true }
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("Accent colour", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(8.dp))
                ColorRow(accentArgb(s.accent.coerceIn(Accents.indices)), Accents.indices.map { accentArgb(it) }, allowNone = false) { picked ->
                    val idx = Accents.indices.firstOrNull { accentArgb(it) == picked } ?: 0
                    update { it.copy(accent = idx) }
                }
            }
            SwitchItem("24-hour time", "Currently ${DayTime.formatMinute(13 * 60 + 30, s.use24h)}", s.use24h) { v -> update { it.copy(use24h = v) } }

            Section("Planning")
            Item("Categories", "Add, edit, hide categories") { nav.navigate("categories") }
            Item("Schedule templates", "College Day, Office Day, your own…") { nav.navigate("templates") }
            Item("Birthdays & important dates", "Yearly reminders") { nav.navigate("dates") }

            Section("Data (stored only on this device)")
            Item("Back up to file (JSON)", "Everything: tasks, habits, alarms, settings") { exportJson.launch("daypilot-backup-${LocalDate.now()}.json") }
            Item("Restore from backup", "Replaces all current data") { restore.launch(arrayOf("application/json", "text/plain", "*/*")) }
            Item("Export tasks (CSV)", "Open in any spreadsheet app") { exportCsv.launch("daypilot-tasks-${LocalDate.now()}.csv") }

            Section("Security")
            SwitchItem("App lock", "Fingerprint, face or screen lock when opening DayPilot", s.biometricLock) { v ->
                val km = ctx.getSystemService(KeyguardManager::class.java)
                if (v && !km.isDeviceSecure) Toast.makeText(ctx, "Set up a screen lock on your phone first.", Toast.LENGTH_LONG).show()
                else update { it.copy(biometricLock = v) }
            }

            Section("System")
            Item("Alarm & notification status", "Check permissions, battery and known Android limits") { nav.navigate("status") }
            Item("About DayPilot", "Version ${BuildConfig.VERSION_NAME} · offline · no ads · no account") {}
            Spacer(Modifier.height(32.dp))
        }
    }

    timeDialog?.let { which ->
        val initial = when (which) {
            "wake" -> s.wakeMinute; "sleep" -> s.sleepMinute; "planning" -> s.planningMinute; "review" -> s.reviewMinute
            "quietStart" -> s.quietStart; else -> s.quietEnd
        }
        TimePickerDialog("Choose time", initial, { timeDialog = null }) { m ->
            update {
                when (which) {
                    "wake" -> it.copy(wakeMinute = m); "sleep" -> it.copy(sleepMinute = m); "planning" -> it.copy(planningMinute = m)
                    "review" -> it.copy(reviewMinute = m); "quietStart" -> it.copy(quietStart = m); else -> it.copy(quietEnd = m)
                }
            }
            timeDialog = null
        }
    }
    numberDialog?.let { which ->
        val (title, initial, range) = when (which) {
            "duration" -> Triple("Default duration (min)", s.defaultDuration, 5..600)
            "work" -> Triple("Focus session (min)", s.pomodoroWork, 1..180)
            "short" -> Triple("Short break (min)", s.shortBreak, 1..60)
            "long" -> Triple("Long break (min)", s.longBreak, 1..120)
            "sessions" -> Triple("Sessions before long break", s.sessionsBeforeLong, 1..12)
            "focusGoal" -> Triple("Daily focus goal (min)", s.focusGoalMinutes, 10..960)
            else -> Triple("Completion goal (%)", s.dailyTaskGoal, 10..100)
        }
        NumberDialog(title, initial, range, { numberDialog = null }) { n ->
            update {
                when (which) {
                    "duration" -> it.copy(defaultDuration = n); "work" -> it.copy(pomodoroWork = n); "short" -> it.copy(shortBreak = n)
                    "long" -> it.copy(longBreak = n); "sessions" -> it.copy(sessionsBeforeLong = n); "focusGoal" -> it.copy(focusGoalMinutes = n)
                    else -> it.copy(dailyTaskGoal = n)
                }
            }
            scope.launch { c.focus.syncIdle(c.settings.current()) }
            numberDialog = null
        }
    }
    textDialog?.let { which ->
        var text by remember(which) { mutableStateOf(if (which == "name") s.name else s.goals) }
        AlertDialog(
            onDismissRequest = { textDialog = null },
            title = { Text(if (which == "name") "Your name" else "Productivity goals") },
            text = { OutlinedTextField(text, { text = it }, singleLine = which == "name") },
            confirmButton = { TextButton(onClick = { update { if (which == "name") it.copy(name = text.trim()) else it.copy(goals = text.trim()) }; textDialog = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { textDialog = null }) { Text("Cancel") } },
        )
    }
    if (themeDialog) AlertDialog(
        onDismissRequest = { themeDialog = false },
        title = { Text("Theme") },
        text = {
            Column {
                ThemeMode.entries.forEach { m ->
                    Row(Modifier.fillMaxWidth().clickable { update { it.copy(theme = m) }; themeDialog = false }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(s.theme == m, { update { it.copy(theme = m) }; themeDialog = false }); Text(m.label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { themeDialog = false }) { Text("Close") } },
    )
    if (reminderDialog) AlertDialog(
        onDismissRequest = { reminderDialog = false },
        title = { Text("Default task reminder") },
        text = {
            Column {
                (listOf(ReminderOffset.NONE) + ReminderOffset.presets).forEach { r ->
                    Row(Modifier.fillMaxWidth().clickable { update { it.copy(defaultReminder = r) }; reminderDialog = false }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(s.defaultReminder == r, { update { it.copy(defaultReminder = r) }; reminderDialog = false }); Text(ReminderOffset.label(r))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { reminderDialog = false }) { Text("Close") } },
    )
    if (notifDialog) AlertDialog(
        onDismissRequest = { notifDialog = false },
        title = { Text("Notification types") },
        text = {
            Column {
                NotifType.entries.forEach { t ->
                    Row(Modifier.fillMaxWidth().clickable { update { it.copy(muted = if (t in it.muted) it.muted - t else it.muted + t) } }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(t !in s.muted, { on -> update { it.copy(muted = if (on) it.muted - t else it.muted + t) } })
                        Text(t.label)
                    }
                }
                Text("Wake-up alarms and the focus timer can't be muted here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { notifDialog = false }) { Text("Done") } },
    )
    pendingRestore?.let { text ->
        ConfirmDialog(
            "Restore backup?", "All current tasks, habits, alarms and history on this phone will be replaced by the backup.", "Restore",
            onDismiss = { pendingRestore = null },
        ) {
            scope.launch {
                runCatching { c.backup.importJson(text) }
                    .onSuccess { n -> c.alarms.rescheduleAll(); c.refreshNow(); Toast.makeText(ctx, "Restored $n tasks", Toast.LENGTH_LONG).show() }
                    .onFailure { Toast.makeText(ctx, "Restore failed: ${it.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }
}

private fun accentArgb(i: Int): Int = Accents[i].second.let {
    (0xFF shl 24) or ((it.red * 255).toInt() shl 16) or ((it.green * 255).toInt() shl 8) or (it.blue * 255).toInt()
}

@Composable
fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 8.dp))
    Text(title, Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}

@Composable
fun Item(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SwitchItem(title: String, subtitle: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { onChange(!value) }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(value, onChange)
    }
}
