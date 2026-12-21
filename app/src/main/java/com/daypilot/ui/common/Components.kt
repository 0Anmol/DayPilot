package com.daypilot.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.daypilot.data.db.CategoryEntity
import com.daypilot.data.db.TaskEntity
import com.daypilot.domain.DayTime
import com.daypilot.domain.DisplayStatus
import com.daypilot.domain.Priority
import com.daypilot.domain.RepeatRule
import com.daypilot.ui.theme.DP
import com.daypilot.ui.theme.LocalSettings
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Current time, refreshed every [periodMs] while the caller is on screen (no background ticking). */
@Composable
fun rememberNow(periodMs: Long = 1000L): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMs) {
        while (true) {
            now = System.currentTimeMillis()
            delay(periodMs - (now % periodMs))
        }
    }
    return now
}

@Composable
fun DPCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    container: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    val colors = CardDefaults.cardColors(containerColor = container)
    val elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    if (onClick != null) Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors, elevation = elevation) {
        Column(Modifier.padding(16.dp), content = content)
    } else Card(modifier = modifier, shape = shape, colors = colors, elevation = elevation) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun ProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 120.dp,
    stroke: Dp = 12.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    track: Color = MaterialTheme.colorScheme.surfaceVariant,
    content: @Composable () -> Unit = {},
) {
    val anim by animateFloatAsState(progress.coerceIn(0f, 1f), label = "ring")
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val d = this.size.minDimension - s
            val tl = Offset((this.size.width - d) / 2, (this.size.height - d) / 2)
            drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
            drawArc(color, -90f, 360f * anim, false, tl, Size(d, d), style = Stroke(s, cap = StrokeCap.Round))
        }
        content()
    }
}

@Composable
fun StatusPill(status: DisplayStatus) {
    val c = DP.status(status)
    Text(
        status.label,
        style = MaterialTheme.typography.labelSmall,
        color = c,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(c.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

fun priorityColor(p: Priority): Color = when (p) {
    Priority.HIGH -> DP.Danger
    Priority.MEDIUM -> DP.Warning
    Priority.LOW -> DP.Muted
}

@Composable
fun TaskCard(
    task: TaskEntity,
    category: CategoryEntity?,
    status: DisplayStatus,
    modifier: Modifier = Modifier,
    overlapped: Boolean = false,
    showDate: Boolean = false,
    onClick: () -> Unit,
    onToggleComplete: (() -> Unit)?,
) {
    val use24h = LocalSettings.current.use24h
    val accent = task.color?.let { Color(it) } ?: category?.color?.let { Color(it) } ?: MaterialTheme.colorScheme.primary
    val done = status == DisplayStatus.COMPLETED
    val dim = status == DisplayStatus.SKIPPED || status == DisplayStatus.RESCHEDULED
    val bg by animateColorAsState(
        if (status == DisplayStatus.IN_PROGRESS) DP.Info.copy(alpha = 0.08f).compositeOn(MaterialTheme.colorScheme.surface) else MaterialTheme.colorScheme.surface,
        label = "bg",
    )
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().semantics {
            contentDescription = "${task.title}, ${DayTime.formatRange(task.startMinute, task.durationMinutes, use24h)}, ${status.label}, ${task.priority.label} priority"
        },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = bg),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).height(44.dp).clip(RoundedCornerShape(4.dp)).background(DP.status(status)))
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) { Text(task.icon.ifBlank { category?.emoji ?: "📌" }, style = MaterialTheme.typography.titleMedium) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    task.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    color = if (dim || done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Schedule, null, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(3.dp))
                    Text(
                        (if (showDate) DayTime.relativeDayName(task.epochDay) + " · " else "") +
                            DayTime.formatRange(task.startMinute, task.durationMinutes, use24h) + " · " + DayTime.formatDuration(task.durationMinutes),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
                Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusPill(status)
                    if (task.priority == Priority.HIGH) Pill("High", DP.Danger)
                    category?.let { Pill(it.name, Color(it.color)) }
                    if (task.repeat != RepeatRule.NONE || task.seriesId != null) Icon(Icons.Outlined.Repeat, "Repeats", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (task.isFixed) Icon(Icons.Outlined.Lock, "Fixed", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (overlapped) Icon(Icons.Outlined.WarningAmber, "Overlaps another task", Modifier.size(15.dp), tint = DP.Warning)
                }
            }
            if (onToggleComplete != null) {
                IconButton(onClick = onToggleComplete, modifier = Modifier.size(48.dp)) {
                    Box(
                        Modifier.size(28.dp).clip(CircleShape)
                            .background(if (done) DP.Success else Color.Transparent)
                            .border(2.dp, if (done) DP.Success else MaterialTheme.colorScheme.outline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (done) Icon(Icons.Outlined.Check, "Mark not done", tint = Color.White, modifier = Modifier.size(18.dp)) }
                }
            }
        }
    }
}

fun Color.compositeOn(bg: Color): Color = Color(
    red = red * alpha + bg.red * (1 - alpha),
    green = green * alpha + bg.green * (1 - alpha),
    blue = blue * alpha + bg.blue * (1 - alpha),
    alpha = 1f,
)

/** Swipe right to complete, swipe left to delete. The card snaps back; the list reacts to the data change. */
@Composable
fun SwipeableTask(
    onComplete: () -> Unit,
    onDelete: () -> Unit,
    content: @Composable () -> Unit,
) {
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> onComplete()
            SwipeToDismissBoxValue.EndToStart -> onDelete()
            else -> {}
        }
        false
    })
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val dir = state.dismissDirection
            val (color, icon, align) = when (dir) {
                SwipeToDismissBoxValue.StartToEnd -> Triple(DP.Success, Icons.Outlined.Check, Alignment.CenterStart)
                SwipeToDismissBoxValue.EndToStart -> Triple(DP.Danger, Icons.Outlined.Delete, Alignment.CenterEnd)
                else -> Triple(Color.Transparent, Icons.Outlined.Check, Alignment.Center)
            }
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(color).padding(horizontal = 24.dp),
                contentAlignment = align,
            ) { if (dir != SwipeToDismissBoxValue.Settled) Icon(icon, null, tint = Color.White) }
        },
    ) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerDialog(
    title: String,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val use24h = LocalSettings.current.use24h
    val m = ((initialMinute % 1440) + 1440) % 1440
    val state = rememberTimePickerState(m / 60, m % 60, use24h)
    var keyboard by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f))
                IconButton(onClick = { keyboard = !keyboard }) { Icon(Icons.Outlined.Keyboard, "Switch input mode") }
            }
        },
        text = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (keyboard) TimeInput(state) else TimePicker(state)
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DatePickerDialogFor(initialEpochDay: Long, onDismiss: () -> Unit, onConfirm: (Long) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = initialEpochDay * 86_400_000L)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onConfirm(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()) } ?: onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state) }
}

@Composable
fun EmptyState(emoji: String, title: String, subtitle: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        action?.let { Spacer(Modifier.height(12.dp)); it() }
    }
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun EmojiRow(selected: String, options: List<String>, onSelect: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { e ->
            val sel = e == selected
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                    .border(if (sel) 2.dp else 0.dp, if (sel) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp))
                    .clickable { onSelect(if (sel) "" else e) }
                    .semantics { contentDescription = "Icon $e" },
                contentAlignment = Alignment.Center,
            ) { Text(e, style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@Composable
fun ColorRow(selected: Int?, options: List<Int>, allowNone: Boolean, onSelect: (Int?) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (allowNone) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).border(2.dp, if (selected == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { onSelect(null) }.semantics { contentDescription = "Category colour" },
                contentAlignment = Alignment.Center,
            ) { Text("A", style = MaterialTheme.typography.labelMedium) }
        }
        options.forEach { c ->
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(Color(c))
                    .border(3.dp, if (selected == c) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                    .clickable { onSelect(c) }.semantics { contentDescription = "Colour" },
                contentAlignment = Alignment.Center,
            ) { if (selected == c) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
        }
    }
}

/** Simple vertical bar chart; values are absolute and scaled to the max. */
@Composable
fun BarChart(values: List<Float>, labels: List<String>, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary, highlight: Int = -1, height: Dp = 140.dp) {
    val max = (values.maxOrNull() ?: 0f).coerceAtLeast(1f)
    val track = MaterialTheme.colorScheme.surfaceVariant
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            if (values.isEmpty()) return@Canvas
            val slot = size.width / values.size
            val bw = (slot * 0.56f).coerceAtMost(28.dp.toPx())
            values.forEachIndexed { i, v ->
                val x = i * slot + (slot - bw) / 2
                drawRoundRect(track, Offset(x, 0f), Size(bw, size.height), CornerRadius(bw / 2))
                val h = size.height * (v / max)
                if (h > 0) drawRoundRect(if (i == highlight) color else color.copy(alpha = 0.7f), Offset(x, size.height - h), Size(bw, h), CornerRadius(bw / 2))
            }
        }
        if (labels.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            labels.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
    }
}

@Composable
fun HorizontalBars(items: List<Triple<String, Int, Color>>, valueLabel: (Int) -> String) {
    val max = (items.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (label, v, c) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.widthIn(min = 92.dp, max = 120.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.weight(1f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    Box(Modifier.fillMaxWidth(v.toFloat() / max).height(12.dp).clip(RoundedCornerShape(6.dp)).background(c))
                }
                Text(valueLabel(v), Modifier.padding(start = 8.dp).widthIn(min = 48.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** GitHub-style heatmap: columns are weeks (Mon–Sun rows) ending with the week of [endDay]. */
@Composable
fun Heatmap(done: Set<Long>, endDay: Long, weeks: Int, color: Color, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val end = LocalDate.ofEpochDay(endDay)
    val lastMonday = end.minusDays((end.dayOfWeek.value - 1).toLong())
    val firstMonday = lastMonday.minusWeeks((weeks - 1).toLong()).toEpochDay()
    Canvas(modifier.fillMaxWidth().height(110.dp).semantics { contentDescription = "Habit heatmap, ${done.size} days completed" }) {
        val gap = 3.dp.toPx()
        val cell = minOf((size.width - gap * (weeks - 1)) / weeks, (size.height - gap * 6) / 7)
        for (w in 0 until weeks) for (d in 0 until 7) {
            val day = firstMonday + w * 7 + d
            if (day > endDay) continue
            val c = if (day in done) color else track
            drawRoundRect(c, Offset(w * (cell + gap), d * (cell + gap)), Size(cell, cell), CornerRadius(cell / 4))
        }
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(color.copy(alpha = 0.10f)).padding(12.dp),
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun PriorityIcon(p: Priority) = Icon(Icons.Outlined.Flag, p.label, tint = priorityColor(p), modifier = Modifier.size(16.dp))
