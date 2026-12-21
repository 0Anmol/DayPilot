package com.daypilot.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.MoreTime
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.daypilot.AppContainer
import com.daypilot.data.db.CategoryEntity
import com.daypilot.data.db.TaskEntity
import com.daypilot.data.prefs.UserSettings
import com.daypilot.domain.DayTime
import com.daypilot.domain.Defaults
import com.daypilot.domain.DisplayStatus
import com.daypilot.domain.Priority
import com.daypilot.domain.ScheduleLogic
import com.daypilot.domain.ShiftPlan
import com.daypilot.domain.TaskState
import com.daypilot.domain.displayStatus
import com.daypilot.ui.theme.DP
import com.daypilot.ui.theme.LocalSettings

enum class QuickAction { START, COMPLETE, REOPEN, SKIP, START_NOW, NEXT_FREE, POSTPONE_15, POSTPONE_30, TOMORROW, DUPLICATE }

/** Task operations shared by Home, Planner, Editor and the notification "Reschedule" flow. */
class TaskOps(private val c: AppContainer) {

    suspend fun perform(task: TaskEntity, action: QuickAction): String {
        val s = c.settings.current()
        val today = DayTime.today()
        val now = DayTime.nowMinute()
        return when (action) {
            QuickAction.START -> { c.tasks.setState(task.id, TaskState.IN_PROGRESS); "Started ${task.title}" }
            QuickAction.COMPLETE -> { c.tasks.setState(task.id, TaskState.COMPLETED); "Completed 🎉" }
            QuickAction.REOPEN -> { c.tasks.setState(task.id, TaskState.PENDING); "Marked as not done" }
            QuickAction.SKIP -> { c.tasks.setState(task.id, TaskState.SKIPPED); "Skipped ${task.title}" }
            QuickAction.START_NOW -> {
                if (task.epochDay == today) c.tasks.moveTime(task.id, now, startNow = true)
                else c.tasks.moveToDay(task.id, today, now)?.let { c.tasks.setState(it, TaskState.IN_PROGRESS) }
                "Started now"
            }
            QuickAction.NEXT_FREE -> {
                val dayTasks = c.tasks.getDay(task.epochDay)
                val from = if (task.epochDay == today) maxOf(now, s.wakeMinute) else if (task.epochDay < today) Int.MAX_VALUE else s.wakeMinute
                val end = DayTime.normalizedSleep(s.wakeMinute, s.sleepMinute)
                val slot = if (from == Int.MAX_VALUE) null else ScheduleLogic.nextFreeSlot(task, dayTasks, from, end)
                if (slot == null) "No free slot left that day — try moving it to tomorrow"
                else { c.tasks.moveTime(task.id, slot); "Moved to ${DayTime.formatMinute(slot, s.use24h)}" }
            }
            QuickAction.POSTPONE_15, QuickAction.POSTPONE_30 -> {
                val by = if (action == QuickAction.POSTPONE_15) 15 else 30
                val base = if (task.epochDay == today && task.startMinute < now) DayTime.roundUp(now) else task.startMinute
                c.tasks.moveTime(task.id, base + by)
                "Postponed to ${DayTime.formatMinute(base + by, s.use24h)}"
            }
            QuickAction.TOMORROW -> {
                val target = maxOf(task.epochDay, today) + 1
                c.tasks.moveToDay(task.id, target)
                "Moved to ${DayTime.relativeDayName(target)}"
            }
            QuickAction.DUPLICATE -> {
                c.tasks.save(task.copy(id = 0, state = TaskState.PENDING, seriesId = null, startedAt = null, completedAt = null, focusMinutes = 0))
                "Duplicated"
            }
        }
    }

    /** Re-plan for the rest of [day], protecting fixed appointments, high-priority tasks and sleep. */
    suspend fun proposePlan(day: Long): ShiftPlan {
        val s = c.settings.current()
        val cats = c.tasks.categoriesNow()
        val sleepCat = cats.firstOrNull { it.name.equals(Defaults.SLEEP_CATEGORY, true) }?.id
        val tasks = c.tasks.getDay(day)
        val now = if (day == DayTime.today()) DayTime.nowMinute() else s.wakeMinute
        return ScheduleLogic.proposeShift(tasks, now, DayTime.normalizedSleep(s.wakeMinute, s.sleepMinute)) { t ->
            t.isFixed || t.priority == Priority.HIGH || (sleepCat != null && t.categoryId == sleepCat)
        }
    }

    suspend fun applyPlan(plan: ShiftPlan, day: Long) = c.tasks.applyPlan(plan.changes, day + 1)
}

@Composable
private fun ActionRow(icon: ImageVector, text: String, tint: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(text, color = tint) },
        leadingContent = { Icon(icon, null, tint = tint) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaskActionsSheet(
    task: TaskEntity,
    category: CategoryEntity?,
    onDismiss: () -> Unit,
    onAction: (QuickAction) -> Unit,
    onEdit: () -> Unit,
    onFocus: () -> Unit,
    onDelete: () -> Unit,
) {
    val s = LocalSettings.current
    val status = displayStatus(task, DayTime.today(), DayTime.nowMinute())
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text("${task.icon.ifBlank { category?.emoji ?: "" }} ${task.title}".trim(), style = MaterialTheme.typography.titleLarge)
                Text(
                    "${DayTime.relativeDayName(task.epochDay)} · ${DayTime.formatRange(task.startMinute, task.durationMinutes, s.use24h)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(status)
                    if (task.priority == Priority.HIGH) Pill("High priority", DP.Danger)
                    category?.let { Pill(it.name, Color(it.color)) }
                }
                if (task.description.isNotBlank()) Text(task.description, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (status == DisplayStatus.COMPLETED) {
                        FilledTonalButton(onClick = { onAction(QuickAction.REOPEN) }, Modifier.weight(1f)) { Icon(Icons.Outlined.Restore, null); Spacer(Modifier.width(6.dp)); Text("Not done") }
                    } else {
                        Button(onClick = { onAction(QuickAction.COMPLETE) }, Modifier.weight(1f)) { Icon(Icons.Outlined.CheckCircle, null); Spacer(Modifier.width(6.dp)); Text("Complete") }
                        if (task.state == TaskState.PENDING)
                            FilledTonalButton(onClick = { onAction(QuickAction.START) }, Modifier.weight(1f)) { Icon(Icons.Outlined.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Start") }
                    }
                    FilledTonalButton(onClick = onFocus, Modifier.weight(1f)) { Icon(Icons.Outlined.Timer, null); Spacer(Modifier.width(6.dp)); Text("Focus") }
                }
            }
            if (task.isOpen) {
                Text("Reschedule", Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { onAction(QuickAction.START_NOW) }, label = { Text("Start now") }, leadingIcon = { Icon(Icons.Outlined.PlayArrow, null) })
                    AssistChip(onClick = { onAction(QuickAction.NEXT_FREE) }, label = { Text("Next free slot") }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.ArrowForward, null) })
                    AssistChip(onClick = { onAction(QuickAction.POSTPONE_15) }, label = { Text("+15 min") }, leadingIcon = { Icon(Icons.Outlined.MoreTime, null) })
                    AssistChip(onClick = { onAction(QuickAction.POSTPONE_30) }, label = { Text("+30 min") }, leadingIcon = { Icon(Icons.Outlined.MoreTime, null) })
                    AssistChip(onClick = { onAction(QuickAction.TOMORROW) }, label = { Text("Move to tomorrow") }, leadingIcon = { Icon(Icons.Outlined.Today, null) })
                    AssistChip(onClick = { onAction(QuickAction.SKIP) }, label = { Text("Skip") }, leadingIcon = { Icon(Icons.Outlined.SkipNext, null) })
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            ActionRow(Icons.Outlined.Edit, "Edit task", onClick = onEdit)
            ActionRow(Icons.Outlined.ContentCopy, "Duplicate") { onAction(QuickAction.DUPLICATE) }
            if (task.seriesId != null || task.isMaster) ActionRow(Icons.Outlined.EventRepeat, "Part of a repeating series (edit to change)", MaterialTheme.colorScheme.onSurfaceVariant) { onEdit() }
            ActionRow(Icons.Outlined.Delete, "Delete", DP.Danger, onClick = onDelete)
        }
    }
}

@Composable
fun PlanPreviewDialog(plan: ShiftPlan, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val s = LocalSettings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (plan.behindMinutes > 0) "You're ${DayTime.formatDuration(plan.behindMinutes)} behind" else "Suggested schedule") },
        text = {
            Column {
                Text(
                    if (plan.isEmpty) "Your plan still fits — nothing needs to move."
                    else "Here's an adjusted plan for the rest of the day. Fixed appointments, high-priority tasks and your bedtime are protected.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(plan.changes, key = { it.task.id }) { ch ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(ch.task.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    DayTime.formatMinute(ch.task.startMinute, s.use24h) + "  →  " +
                                        (ch.newStart?.let { DayTime.formatMinute(it, s.use24h) } ?: "Tomorrow"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (ch.movedToTomorrow) DP.Warning else MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { if (!plan.isEmpty) TextButton(onClick = onConfirm) { Text("Apply changes") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (plan.isEmpty) "OK" else "Keep my plan") } },
    )
}

/** Category lookup helper. */
fun List<CategoryEntity>.byId(id: Long?): CategoryEntity? = if (id == null) null else firstOrNull { it.id == id }

fun productiveFilter(cats: List<CategoryEntity>): (TaskEntity) -> Boolean = { t ->
    val c = cats.byId(t.categoryId); c == null || c.productive
}

@Suppress("unused")
fun UserSettings.dayWindow(): Pair<Int, Int> = wakeMinute to DayTime.normalizedSleep(wakeMinute, sleepMinute)
