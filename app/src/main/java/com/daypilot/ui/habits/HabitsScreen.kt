package com.daypilot.ui.habits

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.daypilot.container
import com.daypilot.data.db.HabitEntity
import com.daypilot.domain.DayMask
import com.daypilot.domain.DayTime
import com.daypilot.domain.Defaults
import com.daypilot.domain.Stats
import com.daypilot.ui.DPScaffold
import com.daypilot.ui.common.ColorRow
import com.daypilot.ui.common.DPCard
import com.daypilot.ui.common.EmojiRow
import com.daypilot.ui.common.EmptyState
import com.daypilot.ui.common.Heatmap
import com.daypilot.ui.common.ProgressRing
import com.daypilot.ui.common.StatTile
import com.daypilot.ui.common.TimePickerDialog
import com.daypilot.ui.theme.DP
import com.daypilot.ui.theme.LocalSettings
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

private fun weekStart(d: Long) = d - (LocalDate.ofEpochDay(d).dayOfWeek.value - 1)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitsScreen(nav: NavController) {
    val c = LocalContext.current.container
    val today = DayTime.today()
    val habits by remember { c.habits.observeActive() }.collectAsStateWithLifecycle(emptyList())
    val logs by remember { c.habits.observeLogs(today - 400, today) }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<HabitEntity?>(null) }
    val byHabit = logs.groupBy { it.habitId }.mapValues { (_, l) -> l.map { it.epochDay }.toSet() }
    val doneToday = habits.count { today in byHabit[it.id].orEmpty() }

    DPScaffold(
        title = "Habits", onBack = { nav.popBackStack() },
        fab = { FloatingActionButton(onClick = { editing = HabitEntity(name = "", createdEpochDay = today) }) { Icon(Icons.Outlined.Add, "New habit") } },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (habits.isNotEmpty()) item {
                DPCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProgressRing(doneToday.toFloat() / habits.size, size = 72.dp, stroke = 8.dp, color = DP.Success) {
                            Text("$doneToday/${habits.size}", style = MaterialTheme.typography.titleSmall)
                        }
                        Column(Modifier.padding(start = 16.dp)) {
                            Text("Today's check-ins", style = MaterialTheme.typography.titleMedium)
                            Text(if (doneToday == habits.size) "All done — great job! 🎉" else "Tap a habit to check it in.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (habits.isEmpty()) item {
                EmptyState("🌱", "Build your first habit", "Pick a suggestion or tap + to create your own.")
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Defaults.suggestedHabits.filter { (n, _) -> habits.none { it.name.equals(n, true) } }.forEach { (name, emoji) ->
                        AssistChip(onClick = { scope.launch { c.habits.save(HabitEntity(name = name, emoji = emoji, createdEpochDay = today)) } }, label = { Text("$emoji $name") })
                    }
                }
            }
            items(habits, key = { it.id }) { h ->
                val days = byHabit[h.id].orEmpty()
                val done = today in days
                val week = days.count { it >= weekStart(today) }
                DPCard(Modifier.fillMaxWidth(), onClick = { nav.navigate("habit/${h.id}") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).background(if (done) DP.Success else Color(h.color).copy(alpha = 0.16f))
                                .clickable { scope.launch { c.habits.toggle(h.id, today) } }
                                .semantics { contentDescription = if (done) "${h.name} done today, tap to undo" else "Check in ${h.name}" },
                            contentAlignment = Alignment.Center,
                        ) { Text(if (done) "✓" else h.emoji, color = if (done) Color.White else Color.Unspecified, style = MaterialTheme.typography.titleMedium) }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(h.name, style = MaterialTheme.typography.titleSmall)
                            Text("🔥 ${Stats.habitStreak(days, today)} day streak · $week/${h.targetPerWeek} this week", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LinearProgressIndicator(progress = { (week.toFloat() / h.targetPerWeek).coerceAtMost(1f) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), color = Color(h.color))
                        }
                    }
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        (0..6).map { weekStart(today) + it }.forEach { d ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                Text(DayMask.letter(LocalDate.ofEpochDay(d).dayOfWeek.value), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Box(
                                    Modifier.size(22.dp).clip(CircleShape)
                                        .background(if (d in days) Color(h.color) else MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable(enabled = d <= today) { scope.launch { c.habits.toggle(h.id, d) } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { h -> HabitDialog(h, onDismiss = { editing = null }) { scope.launch { c.habits.save(it) }; editing = null } }
}

@Composable
fun HabitDialog(initial: HabitEntity, onDismiss: () -> Unit, onSave: (HabitEntity) -> Unit) {
    val s = LocalSettings.current
    var name by remember { mutableStateOf(initial.name) }
    var emoji by remember { mutableStateOf(initial.emoji) }
    var color by remember { mutableIntStateOf(initial.color) }
    var target by remember { mutableFloatStateOf(initial.targetPerWeek.toFloat()) }
    var reminder by remember { mutableStateOf(initial.reminderEnabled) }
    var minute by remember { mutableIntStateOf(initial.reminderMinute) }
    var picker by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "New habit" else "Edit habit") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Habit name") }, singleLine = true)
                EmojiRow(emoji, listOf("✅", "🌅", "💧", "🏃", "📖", "💻", "🧘", "🛌", "🥗", "✍️", "🎸", "🚭", "📵", "🙏")) { if (it.isNotEmpty()) emoji = it }
                ColorRow(color, Defaults.taskColors, allowNone = false) { it?.let { v -> color = v } }
                Text("Weekly target: ${target.toInt()} days", style = MaterialTheme.typography.bodyMedium)
                Slider(target, { target = it }, valueRange = 1f..7f, steps = 5)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Daily reminder", Modifier.weight(1f))
                    Switch(reminder, { reminder = it })
                }
                if (reminder) OutlinedButton(onClick = { picker = true }) { Text("Remind at ${DayTime.formatMinute(minute, s.use24h)}") }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onSave(initial.copy(name = name.trim(), emoji = emoji, color = color, targetPerWeek = target.toInt(), reminderEnabled = reminder, reminderMinute = minute))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    if (picker) TimePickerDialog("Reminder time", minute, { picker = false }) { minute = it; picker = false }
}

@Composable
fun HabitDetailScreen(nav: NavController, id: Long) {
    val c = LocalContext.current.container
    val today = DayTime.today()
    val scope = rememberCoroutineScope()
    val habits by remember { c.habits.observeActive() }.collectAsStateWithLifecycle(emptyList())
    val logs by remember(id) { c.habits.observeLogsFor(id) }.collectAsStateWithLifecycle(emptyList())
    var editing by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val h = habits.firstOrNull { it.id == id } ?: return
    val days = logs.map { it.epochDay }.toSet()
    val color = Color(h.color)

    DPScaffold(
        title = "${h.emoji} ${h.name}", onBack = { nav.popBackStack() },
        actions = {
            IconButton(onClick = { editing = true }) { Icon(Icons.Outlined.Edit, "Edit habit") }
            IconButton(onClick = { confirm = true }) { Icon(Icons.Outlined.Delete, "Delete habit") }
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("current streak", "${Stats.habitStreak(days, today)}d", Modifier.weight(1f), DP.Warning)
                StatTile("best streak", "${Stats.bestStreak(days)}d", Modifier.weight(1f), DP.Secondary)
                StatTile("total", "${days.size}", Modifier.weight(1f), color)
            }
            DPCard(Modifier.fillMaxWidth()) {
                Text("Last 20 weeks", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Heatmap(days, today, 20, color)
            }
            DPCard(Modifier.fillMaxWidth()) {
                Text("Monthly report", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                (0..5).map { YearMonth.now().minusMonths(it.toLong()) }.forEach { ym ->
                    val from = ym.atDay(1).toEpochDay()
                    val to = minOf(ym.atEndOfMonth().toEpochDay(), today)
                    val start = maxOf(from, h.createdEpochDay)
                    if (to < start && days.none { it in from..ym.atEndOfMonth().toEpochDay() }) return@forEach
                    val possible = (to - start + 1).coerceAtLeast(1)
                    val n = days.count { it in from..to }
                    val target = h.targetPerWeek * possible / 7.0
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(DayTime.formatDate(from, "MMMM yyyy"), Modifier.width(130.dp), style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(progress = { (n / target).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.weight(1f), color = color)
                        Text("$n days", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text("Progress is measured against your weekly target of ${h.targetPerWeek} days.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OutlinedButton(onClick = { scope.launch { c.habits.toggle(h.id, today) } }, modifier = Modifier.fillMaxWidth()) {
                Text(if (today in days) "Undo today's check-in" else "Check in for today")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (editing) HabitDialog(h, { editing = false }) { scope.launch { c.habits.save(it) }; editing = false }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Delete habit?") },
        text = { Text("“${h.name}” and its history will be deleted.") },
        confirmButton = { TextButton(onClick = { scope.launch { c.habits.delete(h.id) }; confirm = false; nav.popBackStack() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
    )
}
