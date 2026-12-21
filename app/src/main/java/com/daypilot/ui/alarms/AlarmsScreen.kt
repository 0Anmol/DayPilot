package com.daypilot.ui.alarms

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.daypilot.container
import com.daypilot.data.db.AlarmEntity
import com.daypilot.domain.AlarmTime
import com.daypilot.domain.DayMask
import com.daypilot.domain.DayTime
import com.daypilot.ui.DPScaffold
import com.daypilot.ui.common.DPCard
import com.daypilot.ui.common.EmptyState
import com.daypilot.ui.common.TimePickerDialog
import com.daypilot.ui.common.rememberNow
import com.daypilot.ui.theme.DP
import com.daypilot.ui.theme.LocalSettings
import com.daypilot.ui.theme.MonoDigits
import kotlinx.coroutines.launch

@Composable
fun AlarmsScreen(nav: NavController) {
    val ctx = LocalContext.current
    val c = ctx.container
    val s = LocalSettings.current
    val alarms by remember { c.alarms.observeAll() }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<AlarmEntity?>(null) }
    val now = rememberNow(30_000)
    val problems = !c.alarmScheduler.canScheduleExact() || !c.notifier.enabled()

    DPScaffold(
        title = "Alarms", onBack = { nav.popBackStack() },
        fab = { FloatingActionButton(onClick = { editing = AlarmEntity(hour = s.wakeMinute / 60, minute = s.wakeMinute % 60, daysMask = DayMask.WEEKDAYS) }) { Icon(Icons.Outlined.Add, "Add alarm") } },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (problems) item {
                DPCard(Modifier.fillMaxWidth(), onClick = { nav.navigate("status") }, container = DP.Warning.copy(alpha = 0.16f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.WarningAmber, null, tint = DP.Warning)
                        Text("Alarms may not ring reliably. Tap to check system settings.", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (alarms.isEmpty()) item { EmptyState("⏰", "No alarms", "Add a wake-up alarm. After you dismiss it, DayPilot shows your plan for the day.") }
            items(alarms, key = { it.id }) { a ->
                DPCard(Modifier.fillMaxWidth(), onClick = { editing = a }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                DayTime.formatMinute(a.hour * 60 + a.minute, s.use24h),
                                style = MaterialTheme.typography.displaySmall.merge(MonoDigits),
                                color = if (a.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text("${a.label} · ${DayMask.describe(a.daysMask)}", style = MaterialTheme.typography.bodyMedium)
                            if (a.enabled) Text(
                                (if (a.snoozedUntil != null && a.snoozedUntil > now) "Snoozed · rings " else "Rings ") +
                                    AlarmTime.untilText(c.alarmScheduler.nextTriggerMillis(a, now), now),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Switch(a.enabled, { on -> scope.launch { c.alarms.setEnabled(a, on) } })
                    }
                }
            }
            item {
                Text(
                    "Alarms ring even when DayPilot is closed or the phone restarts. Android cancels all alarms of an app that is force-stopped — open DayPilot once afterwards to restore them.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
    editing?.let { a ->
        AlarmEditor(a, onDismiss = { editing = null }, onSave = { scope.launch { c.alarms.save(it) }; editing = null },
            onDelete = { scope.launch { c.alarms.delete(a.id) }; editing = null },
            onTest = { draft ->
                scope.launch {
                    val id = c.alarms.save(draft)
                    c.alarmScheduler.scheduleTest(id, 5)
                    Toast.makeText(ctx, "Test alarm rings in 5 seconds. Lock the screen to try the lock-screen view.", Toast.LENGTH_LONG).show()
                }
                editing = null
            })
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AlarmEditor(initial: AlarmEntity, onDismiss: () -> Unit, onSave: (AlarmEntity) -> Unit, onDelete: () -> Unit, onTest: (AlarmEntity) -> Unit) {
    val ctx = LocalContext.current
    val s = LocalSettings.current
    var a by remember { mutableStateOf(initial) }
    var picker by remember { mutableStateOf(false) }
    val ringtoneName = remember(a.ringtoneUri) {
        val uri = a.ringtoneUri?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        runCatching { RingtoneManager.getRingtone(ctx, uri)?.getTitle(ctx) }.getOrNull() ?: "Default alarm sound"
    }
    val ringtoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val uri = r.data?.let { IntentCompat.getParcelableExtra(it, RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java) }
            a = a.copy(ringtoneUri = uri?.toString())
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                DayTime.formatMinute(a.hour * 60 + a.minute, s.use24h),
                style = MaterialTheme.typography.displayMedium.merge(MonoDigits), color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
            OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) { Text("Change time") }
            OutlinedTextField(a.label, { a = a.copy(label = it.take(40)) }, label = { Text("Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Repeat", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(DayMask.NONE to "Once", DayMask.ALL to "Every day", DayMask.WEEKDAYS to "Weekdays", DayMask.WEEKENDS to "Weekends").forEach { (m, l) ->
                    FilterChip(a.daysMask == m, { a = a.copy(daysMask = m) }, { Text(l) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..7).forEach { d -> FilterChip(DayMask.has(a.daysMask, d), { a = a.copy(daysMask = a.daysMask xor DayMask.bit(d)) }, { Text(DayMask.letter(d)) }) }
            }
            Text("Snooze length", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15).forEach { m -> FilterChip(a.snoozeMinutes == m, { a = a.copy(snoozeMinutes = m) }, { Text("$m min") }) }
            }
            OutlinedButton(onClick = {
                val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, a.ringtoneUri?.let(Uri::parse))
                runCatching { ringtoneLauncher.launch(i) }
            }, modifier = Modifier.fillMaxWidth()) { Text("Sound: $ringtoneName") }
            ToggleRow("Vibrate", a.vibrate) { a = a.copy(vibrate = it) }
            ToggleRow("Gradually increase volume", a.gradualVolume) { a = a.copy(gradualVolume = it) }
            ToggleRow("Show my day after dismissing", a.morningBriefing) { a = a.copy(morningBriefing = it) }
            if (Build.VERSION.SDK_INT >= 34) Text(
                "On the lock screen, the alarm opens full-screen if Android allows DayPilot to use full-screen alarms (see System status).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (initial.id != 0L) TextButton(onClick = onDelete) { Text("Delete", color = DP.Danger) }
                TextButton(onClick = { onTest(a) }) { Text("Test in 5 s") }
                Spacer(Modifier.weight(1f))
                Button(onClick = { onSave(a.copy(enabled = true)) }) { Text("Save") }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
    if (picker) TimePickerDialog("Alarm time", a.hour * 60 + a.minute, { picker = false }) { m -> a = a.copy(hour = m / 60, minute = m % 60); picker = false }
}

@Composable
private fun ToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(value, onChange)
    }
}
