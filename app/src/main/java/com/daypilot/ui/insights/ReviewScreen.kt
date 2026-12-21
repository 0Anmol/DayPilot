package com.daypilot.ui.insights

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.daypilot.container
import com.daypilot.data.db.DayReviewEntity
import com.daypilot.domain.DayTime
import com.daypilot.domain.Stats
import com.daypilot.scheduling.Notifier
import com.daypilot.ui.DPScaffold
import com.daypilot.ui.common.DPCard
import com.daypilot.ui.common.ProgressRing
import com.daypilot.ui.common.StatTile
import com.daypilot.ui.openTab
import com.daypilot.ui.theme.DP
import com.daypilot.ui.theme.LocalSettings
import kotlinx.coroutines.launch

@Composable
fun ReviewScreen(nav: NavController, day: Long) {
    val ctx = LocalContext.current
    val c = ctx.container
    val s = LocalSettings.current
    val today = DayTime.today()
    val tasks by remember(day) { c.tasks.observeDay(day) }.collectAsStateWithLifecycle(emptyList())
    val sessions by remember(day) { c.focusRepo.observeRange(day, day) }.collectAsStateWithLifecycle(emptyList())
    val history by remember { c.tasks.observeRange(today - 365, today) }.collectAsStateWithLifecycle(emptyList())
    val allSessions by remember { c.focusRepo.observeRange(today - 365, today) }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var mood by remember { mutableStateOf<Int?>(null) }
    var reflection by remember { mutableStateOf("") }
    var finishedAt by remember { mutableStateOf<Long?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<Long>?>(null) }

    LaunchedEffect(day) {
        c.tasks.review(day)?.let { mood = it.mood; reflection = it.reflection; finishedAt = it.finishedAt }
        loaded = true
    }
    fun persist() = scope.launch { if (loaded) c.tasks.saveReview(DayReviewEntity(day, mood, reflection, finishedAt)) }
    DisposableEffect(Unit) { onDispose { if (loaded) c.scope.launch { c.tasks.saveReview(DayReviewEntity(day, mood, reflection, finishedAt)) } } }

    val nowMinute = DayTime.nowMinute()
    val st = Stats.day(day, tasks, sessions, today, nowMinute, s.focusGoalMinutes)
    val qualifying = remember(history, allSessions) {
        dayStatsRange(today - 365, today, history, allSessions, today, nowMinute, s.focusGoalMinutes).filter { it.qualifies }.map { it.epochDay }.toSet()
    }
    val streak = Stats.streak(qualifying, today)
    val unfinished = tasks.filter { it.isOpen }
    val sel = selected ?: unfinished.map { it.id }.toSet()

    DPScaffold(title = "Night review", onBack = { persist(); nav.popBackStack() }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("${if (day == today) "Today's" else DayTime.formatDate(day, "EEE d MMM") + "'s"} Performance 🌙", style = MaterialTheme.typography.headlineSmall)
            DPCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProgressRing(st.completionRate, size = 96.dp, color = DP.Success) {
                        Text("${st.completionPercent}%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.padding(start = 16.dp)) {
                        Text("Total Tasks: ${st.total}")
                        Text("Completed: ${st.completed}", color = DP.Success)
                        Text("Missed: ${st.missed}", color = DP.Danger)
                        Text("Skipped: ${st.skipped}", color = DP.Muted)
                        Text("Focused Time: ${DayTime.formatDuration(st.focusMinutes)}")
                        Text("Daily Streak: $streak days 🔥")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("productivity score", "${st.score}", Modifier.weight(1f))
                    StatTile("planned → actual", "${DayTime.formatDuration(st.plannedMinutes)} → ${DayTime.formatDuration(st.actualMinutes)}", Modifier.weight(1.4f), DP.Secondary)
                }
            }

            DPCard(Modifier.fillMaxWidth()) {
                Text("How was your day?", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    moods.forEachIndexed { i, e ->
                        val v = i + 1
                        Box(
                            Modifier.size(52.dp).clip(CircleShape)
                                .background(if (mood == v) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { mood = if (mood == v) null else v; persist() }
                                .semantics { contentDescription = "Mood $v of 5" },
                            contentAlignment = Alignment.Center,
                        ) { Text(e, fontSize = 26.sp) }
                    }
                }
                OutlinedTextField(
                    value = reflection, onValueChange = { reflection = it },
                    label = { Text("Reflection: what went well? what to improve?") },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp), minLines = 3,
                )
            }

            if (unfinished.isNotEmpty()) DPCard(Modifier.fillMaxWidth()) {
                Text("Unfinished tasks", style = MaterialTheme.typography.titleMedium)
                unfinished.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable {
                        selected = if (t.id in sel) sel - t.id else sel + t.id
                    }) {
                        Checkbox(t.id in sel, { selected = if (it) sel + t.id else sel - t.id })
                        Text("${t.title} · ${DayTime.formatMinute(t.startMinute, s.use24h)}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                FilledTonalButton(
                    enabled = sel.isNotEmpty(),
                    onClick = {
                        scope.launch {
                            val n = c.tasks.carryForward(day, day + 1, sel)
                            Toast.makeText(ctx, "Carried forward $n tasks to ${DayTime.relativeDayName(day + 1)}", Toast.LENGTH_SHORT).show()
                            selected = null
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Carry Forward Unfinished Tasks") }
                Text("Nothing is marked complete automatically — you decide what happened.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            OutlinedButton(onClick = { persist(); nav.navigate("planner?day=${day + 1}") }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Plan Tomorrow") }
            Button(
                onClick = {
                    finishedAt = System.currentTimeMillis()
                    scope.launch {
                        c.tasks.saveReview(DayReviewEntity(day, mood, reflection, finishedAt))
                        c.notifier.cancel(Notifier.ID_REVIEW)
                        Toast.makeText(ctx, "Day finished. Good night 🌙", Toast.LENGTH_SHORT).show()
                        nav.popBackStack(); nav.openTab("home")
                    }
                },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text(if (finishedAt != null) "Day finished ✓ (update)" else "Finish My Day", style = MaterialTheme.typography.titleMedium) }
            Spacer(Modifier.height(32.dp))
        }
    }
}
