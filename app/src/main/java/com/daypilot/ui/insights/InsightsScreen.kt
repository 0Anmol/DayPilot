package com.daypilot.ui.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.daypilot.container
import com.daypilot.data.db.CategoryEntity
import com.daypilot.data.db.DayReviewEntity
import com.daypilot.data.db.FocusSessionEntity
import com.daypilot.data.db.TaskEntity
import com.daypilot.domain.DayStats
import com.daypilot.domain.DayTime
import com.daypilot.domain.Stats
import com.daypilot.ui.DPScaffold
import com.daypilot.ui.common.BarChart
import com.daypilot.ui.common.DPCard
import com.daypilot.ui.common.HorizontalBars
import com.daypilot.ui.common.ProgressRing
import com.daypilot.ui.common.StatTile
import com.daypilot.ui.common.byId
import com.daypilot.ui.theme.DP
import com.daypilot.ui.theme.LocalSettings
import kotlin.math.roundToInt

private enum class Range(val label: String, val days: Int) { TODAY("Today", 1), WEEK("Week", 7), MONTH("Month", 30) }

/** Computes per-day stats for [from]..[to]. */
fun dayStatsRange(from: Long, to: Long, tasks: List<TaskEntity>, sessions: List<FocusSessionEntity>, today: Long, nowMinute: Int, goal: Int): List<DayStats> {
    val byDay = tasks.groupBy { it.epochDay }
    val sByDay = sessions.groupBy { it.epochDay }
    return (from..to).map { d -> Stats.day(d, byDay[d].orEmpty(), sByDay[d].orEmpty(), today, nowMinute, goal) }
}

@Composable
fun InsightsScreen(nav: NavController) {
    val c = LocalContext.current.container
    val s = LocalSettings.current
    val today = remember { DayTime.today() }
    val tasks by remember { c.tasks.observeRange(today - 365, today) }.collectAsStateWithLifecycle(emptyList())
    val sessions by remember { c.focusRepo.observeRange(today - 365, today) }.collectAsStateWithLifecycle(emptyList())
    val reviews by remember { c.tasks.observeReviews(today - 60, today) }.collectAsStateWithLifecycle(emptyList())
    val cats by remember { c.tasks.observeCategories() }.collectAsStateWithLifecycle(emptyList())
    var range by rememberSaveable { mutableStateOf(Range.TODAY) }
    val nowMinute = DayTime.nowMinute()

    val all = remember(tasks, sessions) { dayStatsRange(today - 365, today, tasks, sessions, today, nowMinute, s.focusGoalMinutes) }
    val qualifying = all.filter { it.qualifies }.map { it.epochDay }.toSet()
    val streak = Stats.streak(qualifying, today)
    val best = Stats.bestStreak(qualifying)
    val days = all.takeLast(range.days)

    DPScaffold("Insights") { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Range.entries.forEachIndexed { i, r ->
                    SegmentedButton(range == r, { range = r }, SegmentedButtonDefaults.itemShape(i, Range.entries.size)) { Text(r.label) }
                }
            }
            if (range == Range.TODAY) TodayPerformance(days.last(), streak, cats) { nav.navigate("review?day=$today") }
            else PeriodStats(days, range, cats, reviews, s.dailyTaskGoal, s.focusGoalMinutes)

            DPCard(Modifier.fillMaxWidth()) {
                Text("Streaks 🔥", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("current streak", "$streak days", Modifier.weight(1f), DP.Warning)
                    StatTile("best streak", "$best days", Modifier.weight(1f), DP.Secondary)
                }
                Text("A day counts when you planned tasks and completed at least half of them.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
            DPCard(Modifier.fillMaxWidth(), onClick = { nav.navigate("habits") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Habit tracker ✅", style = MaterialTheme.typography.titleMedium)
                        Text("Check-ins, streaks, heatmaps and monthly reports", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun TodayPerformance(d: DayStats, streak: Int, cats: List<CategoryEntity>, onReview: () -> Unit) {
    DPCard(Modifier.fillMaxWidth()) {
        Text("Today's Performance 🌙", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(d.score / 100f, size = 110.dp, color = scoreColor(d.score)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${d.score}", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("score", style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Line("Total Tasks", "${d.total}")
                Line("Completed", "${d.completed}", DP.Success)
                Line("Missed", "${d.missed}", DP.Danger)
                Line("Skipped", "${d.skipped}", DP.Muted)
                Line("Still open", "${d.open}", DP.Warning)
                Line("Completion Rate", "${d.completionPercent}%")
                Line("Focused Time", DayTime.formatDuration(d.focusMinutes))
                Line("Daily Streak", "$streak days")
            }
        }
        FilledTonalButton(onClick = onReview, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Open night review") }
    }
    PlannedVsActual(d.plannedMinutes, d.actualMinutes)
    CategoryCard(d.categoryMinutes, cats)
}

@Composable
private fun Line(label: String, value: String, color: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.width(180.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = color)
    }
}

private fun scoreColor(score: Int) = when { score >= 75 -> DP.Success; score >= 45 -> DP.Warning; else -> DP.Danger }

@Composable
private fun PlannedVsActual(planned: Int, actual: Int) {
    DPCard(Modifier.fillMaxWidth()) {
        Text("Planned vs actual time", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        HorizontalBars(
            listOf(Triple("Planned", planned, MaterialTheme.colorScheme.primary), Triple("Actual", actual, DP.Success)),
        ) { DayTime.formatDuration(it) }
        Text("Actual time uses tracked focus time when available, otherwise the time between start and completion.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun CategoryCard(minutes: Map<Long?, Int>, cats: List<CategoryEntity>) {
    DPCard(Modifier.fillMaxWidth()) {
        Text("Time by category", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        if (minutes.isEmpty()) Text("Complete tasks to see where your time goes.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else HorizontalBars(
            minutes.entries.sortedByDescending { it.value }.map { (id, m) ->
                val cat = cats.byId(id)
                Triple(cat?.let { "${it.emoji} ${it.name}" } ?: "Uncategorised", m, cat?.let { Color(it.color) } ?: DP.Muted)
            },
        ) { DayTime.formatDuration(it) }
    }
}

@Composable
private fun PeriodStats(days: List<DayStats>, range: Range, cats: List<CategoryEntity>, reviews: List<DayReviewEntity>, taskGoal: Int, focusGoal: Int) {
    val withTasks = days.filter { it.total > 0 }
    val avgCompletion = if (withTasks.isEmpty()) 0 else (withTasks.map { it.completionRate }.average() * 100).roundToInt()
    val totalFocus = days.sumOf { it.focusMinutes }
    val done = days.sumOf { it.completed }
    val avgScore = if (withTasks.isEmpty()) 0 else withTasks.map { it.score }.average().roundToInt()
    val bestDay = withTasks.maxByOrNull { it.score }
    val goalDays = days.count { it.total > 0 && it.completionPercent >= taskGoal }
    val focusGoalDays = days.count { it.focusMinutes >= focusGoal }
    DPCard(Modifier.fillMaxWidth()) {
        Text(if (range == Range.WEEK) "Last 7 days" else "Last 30 days", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("avg completion", "$avgCompletion%", Modifier.weight(1f))
            StatTile("tasks done", "$done", Modifier.weight(1f), DP.Success)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("focused", DayTime.formatDuration(totalFocus), Modifier.weight(1f), DP.Secondary)
            StatTile("avg score", "$avgScore", Modifier.weight(1f), DP.Warning)
        }
        bestDay?.let { Text("Best day: ${DayTime.formatDate(it.epochDay, "EEE, d MMM")} (score ${it.score})", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp)) }
    }
    DPCard(Modifier.fillMaxWidth()) {
        Text("Completion rate", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        BarChart(
            days.map { it.completionPercent.toFloat() },
            if (range == Range.WEEK) days.map { DayTime.dayOfWeekShort(it.epochDay).take(2) } else days.mapIndexed { i, d -> if (i % 5 == 4) DayTime.formatDate(d.epochDay, "d/M") else "" },
            highlight = days.lastIndex,
        )
    }
    DPCard(Modifier.fillMaxWidth()) {
        Text("Focus minutes", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        BarChart(days.map { it.focusMinutes.toFloat() }, emptyList(), color = DP.Secondary, highlight = days.lastIndex, height = 100.dp)
    }
    DPCard(Modifier.fillMaxWidth()) {
        Text("Goals 🎯", style = MaterialTheme.typography.titleMedium)
        Text("Days with ≥ $taskGoal% tasks completed: $goalDays of ${days.size}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
        Text("Days reaching the ${DayTime.formatDuration(focusGoal)} focus goal: $focusGoalDays of ${days.size}", style = MaterialTheme.typography.bodyMedium)
        val moods = reviews.filter { r -> r.mood != null && days.any { it.epochDay == r.epochDay } }.mapNotNull { it.mood }
        if (moods.isNotEmpty()) Text("Average mood: ${moodEmoji(moods.average().roundToInt())} (${moods.size} days logged)", style = MaterialTheme.typography.bodyMedium)
    }
    val cat = HashMap<Long?, Int>()
    days.forEach { d -> d.categoryMinutes.forEach { (k, v) -> cat[k] = (cat[k] ?: 0) + v } }
    CategoryCard(cat, cats)
    PlannedVsActual(days.sumOf { it.plannedMinutes }, days.sumOf { it.actualMinutes })
}

val moods = listOf("😞", "😕", "😐", "🙂", "😄")
fun moodEmoji(m: Int) = moods.getOrElse(m - 1) { "😐" }
