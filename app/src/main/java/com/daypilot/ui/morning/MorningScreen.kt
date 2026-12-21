package com.daypilot.ui.morning

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.daypilot.container
import com.daypilot.domain.DayTime
import com.daypilot.domain.Defaults
import com.daypilot.domain.Priority
import com.daypilot.domain.ScheduleLogic
import com.daypilot.domain.ShiftPlan
import com.daypilot.domain.TaskState
import com.daypilot.ui.common.DPCard
import com.daypilot.ui.common.PlanPreviewDialog
import com.daypilot.ui.common.StatTile
import com.daypilot.ui.common.TaskOps
import com.daypilot.ui.common.byId
import com.daypilot.ui.common.productiveFilter
import com.daypilot.ui.openTab
import com.daypilot.ui.theme.DP
import com.daypilot.ui.theme.LocalSettings
import kotlinx.coroutines.launch

@Composable
fun MorningScreen(nav: NavController) {
    val c = LocalContext.current.container
    val s = LocalSettings.current
    val today = remember { DayTime.today() }
    LaunchedEffect(Unit) { c.tasks.materialize(today, today) }
    val tasks by remember { c.tasks.observeDay(today) }.collectAsStateWithLifecycle(emptyList())
    val cats by remember { c.tasks.observeCategories() }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val ops = remember { TaskOps(c) }
    var plan by remember { mutableStateOf<ShiftPlan?>(null) }
    var adjusted by remember { mutableStateOf(false) }

    val nowMinute = DayTime.nowMinute()
    val active = tasks.filter { it.state != TaskState.RESCHEDULED && it.state != TaskState.SKIPPED }
    val high = active.count { it.priority == Priority.HIGH }
    val productive = ScheduleLogic.plannedMinutes(active, productiveFilter(cats))
    val free = ScheduleLogic.freeMinutes(active, s.wakeMinute, DayTime.normalizedSleep(s.wakeMinute, s.sleepMinute))
    val behind = ScheduleLogic.behindMinutes(active, nowMinute)
    val (quote, author) = Defaults.quoteFor(today)

    LazyColumn(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFFFFEDD5).copy(alpha = 0.55f), MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background))
        ),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(Modifier.statusBarsPadding()) {
                Text("${DayTime.greeting(nowMinute)}, ${s.displayName}! ☀️", style = MaterialTheme.typography.headlineMedium)
                Text(DayTime.formatDate(today), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Your day starts now!", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (behind >= 10 && !adjusted) item {
            DPCard(container = DP.Warning.copy(alpha = 0.16f)) {
                Text("You are running ${DayTime.formatDuration(behind)} behind schedule.", style = MaterialTheme.typography.titleSmall)
                Text("Would you like to adjust today's plan?", style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { scope.launch { plan = ops.proposePlan(today) } }) { Text("Adjust plan") }
                    TextButton(onClick = { adjusted = true }) { Text("Keep it") }
                }
            }
        }
        item {
            DPCard {
                Text("Today's Overview", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("planned tasks", "${active.size}", Modifier.weight(1f))
                    StatTile("high priority", "$high", Modifier.weight(1f), DP.Danger)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile("productive work", DayTime.formatDuration(productive), Modifier.weight(1f), DP.Success)
                    StatTile("free time", DayTime.formatDuration(free), Modifier.weight(1f), DP.Secondary)
                }
            }
        }
        if (active.isNotEmpty()) {
            item { Text("Today's Schedule", style = MaterialTheme.typography.titleMedium) }
            items(active, key = { it.id }) { t ->
                val cat = cats.byId(t.categoryId)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(DayTime.formatMinute(t.startMinute, s.use24h), Modifier.width(80.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Box(Modifier.size(10.dp).clip(CircleShape).background(cat?.color?.let { Color(it) } ?: MaterialTheme.colorScheme.primary))
                    Spacer(Modifier.width(10.dp))
                    Text("${t.icon.ifBlank { cat?.emoji ?: "" }} ${t.title}".trim(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f),
                        fontWeight = if (t.priority == Priority.HIGH) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primaryContainer).padding(18.dp)) {
                Text("“$quote”", style = MaterialTheme.typography.titleMedium, fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("— $author", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(top = 6.dp))
            }
        }
        item {
            if (active.isEmpty()) {
                Text("No schedule for today yet.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Button(onClick = { nav.popBackStack(); nav.navigate("planner?day=$today") }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Plan My Day") }
            } else {
                Button(onClick = { nav.popBackStack(); nav.openTab("home") }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Text("Start My Day 🚀", style = MaterialTheme.typography.titleMedium)
                }
            }
            OutlinedButton(onClick = { nav.popBackStack() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Close") }
        }
    }
    plan?.let { p -> PlanPreviewDialog(p, { plan = null }) { scope.launch { ops.applyPlan(p, today) }; plan = null; adjusted = true } }
}
