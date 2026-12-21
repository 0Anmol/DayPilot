package com.daypilot.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.daypilot.container
import com.daypilot.data.db.TaskEntity
import com.daypilot.domain.DayTime
import com.daypilot.domain.DisplayStatus
import com.daypilot.domain.TaskState
import com.daypilot.domain.displayStatus
import com.daypilot.scheduling.FocusEngine
import com.daypilot.scheduling.FocusMode
import com.daypilot.ui.MainActivity
import com.daypilot.ui.theme.darkScheme
import com.daypilot.ui.theme.lightScheme

object WidgetUpdater {
    suspend fun updateAll(ctx: Context) {
        runCatching { TodayWidget().updateAll(ctx) }
        runCatching { NextTaskWidget().updateAll(ctx) }
        runCatching { FocusWidget().updateAll(ctx) }
    }
}

private val widgetColors = ColorProviders(light = lightScheme(0), dark = darkScheme(0, amoled = false))

private fun statusColor(s: DisplayStatus) = ColorProvider(
    when (s) {
        DisplayStatus.COMPLETED -> Color(0xFF22C55E)
        DisplayStatus.IN_PROGRESS -> Color(0xFF3B82F6)
        DisplayStatus.UPCOMING -> Color(0xFFF59E0B)
        DisplayStatus.MISSED -> Color(0xFFEF4444)
        else -> Color(0xFF94A3B8)
    }
)

val TaskIdKey = ActionParameters.Key<Long>("taskId")

/** Completes a task straight from the widget. */
class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[TaskIdKey] ?: return
        val c = context.container
        val t = c.tasks.get(id) ?: return
        c.tasks.setState(id, if (t.state == TaskState.COMPLETED) TaskState.PENDING else TaskState.COMPLETED)
        c.refreshNow()
    }
}

class StartPauseFocusAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val c = context.container
        val s = c.settings.current()
        if (c.focus.state.value.running) c.focus.pause() else c.focus.start(s)
        WidgetUpdater.updateAll(context)
    }
}

@Composable
private fun WidgetCard(content: @Composable () -> Unit) {
    Box(
        GlanceModifier.fillMaxSize().background(GlanceTheme.colors.surface).cornerRadius(20.dp).padding(12.dp),
    ) { content() }
}

@Composable
private fun TaskRowW(t: TaskEntity, use24h: Boolean, today: Long, now: Int) {
    val st = displayStatus(t, today, now)
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            GlanceModifier.size(28.dp).cornerRadius(14.dp).background(statusColor(st))
                .clickable(actionRunCallback<CompleteTaskAction>(actionParametersOf(TaskIdKey to t.id))),
            contentAlignment = Alignment.Center,
        ) { Text(if (st == DisplayStatus.COMPLETED) "✓" else "", style = TextStyle(color = ColorProvider(Color.White), fontWeight = FontWeight.Bold)) }
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text("${t.icon} ${t.title}".trim(), maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium))
            Text(DayTime.formatRange(t.startMinute, t.durationMinutes, use24h), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
        }
    }
}

class TodayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.container
        val today = DayTime.today()
        val use24h = c.settings.current().use24h
        provideContent {
            val tasks by remember { c.tasks.observeDay(today) }.collectAsState(initial = emptyList())
            val now = DayTime.nowMinute()
            val visible = tasks.filter { it.state != TaskState.RESCHEDULED }
            val done = visible.count { it.state == TaskState.COMPLETED }
            GlanceTheme(colors = widgetColors) {
                WidgetCard {
                    Column(GlanceModifier.fillMaxSize()) {
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(GlanceModifier.defaultWeight().clickable(actionStartActivity(MainActivity.intent(context, "home")))) {
                                Text("Today", style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold))
                                Text("$done of ${visible.size} done", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                            }
                            Box(
                                GlanceModifier.size(36.dp).cornerRadius(18.dp).background(GlanceTheme.colors.primary)
                                    .clickable(actionStartActivity(MainActivity.intent(context, "new:$today"))),
                                contentAlignment = Alignment.Center,
                            ) { Text("+", style = TextStyle(color = GlanceTheme.colors.onPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)) }
                        }
                        Spacer(GlanceModifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = if (visible.isEmpty()) 0f else done.toFloat() / visible.size,
                            modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                            color = GlanceTheme.colors.primary, backgroundColor = GlanceTheme.colors.surfaceVariant,
                        )
                        Spacer(GlanceModifier.height(6.dp))
                        if (visible.isEmpty()) {
                            Text("Nothing planned. Tap + to add a task.", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
                        } else {
                            LazyColumn {
                                items(visible, itemId = { it.id }) { t -> TaskRowW(t, use24h, today, now) }
                            }
                        }
                    }
                }
            }
        }
    }
}

class NextTaskWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.container
        val today = DayTime.today()
        val use24h = c.settings.current().use24h
        provideContent {
            val tasks by remember { c.tasks.observeDay(today) }.collectAsState(initial = emptyList())
            val now = DayTime.nowMinute()
            val visible = tasks.filter { it.state != TaskState.RESCHEDULED }
            val done = visible.count { it.state == TaskState.COMPLETED }
            val pct = if (visible.isEmpty()) 0 else done * 100 / visible.size
            val current = visible.firstOrNull { displayStatus(it, today, now) == DisplayStatus.IN_PROGRESS }
            val next = visible.firstOrNull { displayStatus(it, today, now) == DisplayStatus.UPCOMING }
            val show = current ?: next
            GlanceTheme(colors = widgetColors) {
                WidgetCard {
                    Column(GlanceModifier.fillMaxSize().clickable(actionStartActivity(MainActivity.intent(context, "home")))) {
                        Text(
                            if (current != null) "NOW" else "NEXT UP",
                            style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        )
                        if (show != null) {
                            Text("${show.icon} ${show.title}".trim(), maxLines = 2, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold))
                            Text(DayTime.formatRange(show.startMinute, show.durationMinutes, use24h), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                            Spacer(GlanceModifier.height(4.dp))
                            Text(
                                if (show.state == TaskState.COMPLETED) "Completed ✓" else "Mark complete",
                                modifier = GlanceModifier.cornerRadius(12.dp).background(GlanceTheme.colors.primaryContainer).padding(horizontal = 10.dp, vertical = 4.dp)
                                    .clickable(actionRunCallback<CompleteTaskAction>(actionParametersOf(TaskIdKey to show.id))),
                                style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 12.sp),
                            )
                        } else {
                            Text("All clear 🎉", style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold))
                        }
                        Spacer(GlanceModifier.defaultWeight())
                        Text("$pct% of today done", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                    }
                }
            }
        }
    }
}

class FocusWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val c = context.container
        val use24h = c.settings.current().use24h
        provideContent {
            val st by c.focus.state.collectAsState()
            val now = System.currentTimeMillis()
            GlanceTheme(colors = widgetColors) {
                WidgetCard {
                    Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (st.mode == FocusMode.POMODORO) st.phase.label else st.mode.label,
                            style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        )
                        val text = when {
                            st.mode == FocusMode.STOPWATCH && st.running -> "Running"
                            st.running -> "Ends ${DayTime.formatMinute(DayTime.minuteOf(st.endAt), use24h)}"
                            st.mode == FocusMode.STOPWATCH -> FocusEngine.formatMs(st.swElapsed)
                            else -> FocusEngine.formatMs(st.remaining(now))
                        }
                        Text(text, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 22.sp, fontWeight = FontWeight.Bold))
                        st.taskTitle?.let { Text(it, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp)) }
                        Spacer(GlanceModifier.height(6.dp))
                        Row {
                            Text(
                                if (st.running) "Pause" else if (st.paused) "Resume" else "Start",
                                modifier = GlanceModifier.cornerRadius(14.dp).background(GlanceTheme.colors.primary).padding(horizontal = 14.dp, vertical = 6.dp)
                                    .clickable(actionRunCallback<StartPauseFocusAction>()),
                                style = TextStyle(color = GlanceTheme.colors.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                            )
                            Spacer(GlanceModifier.width(6.dp))
                            Text(
                                "Open",
                                modifier = GlanceModifier.cornerRadius(14.dp).background(GlanceTheme.colors.surfaceVariant).padding(horizontal = 14.dp, vertical = 6.dp)
                                    .clickable(actionStartActivity(MainActivity.intent(context, "focus"))),
                                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp),
                            )
                        }
                    }
                }
            }
        }
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = TodayWidget() }
class NextTaskWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = NextTaskWidget() }
class FocusWidgetReceiver : GlanceAppWidgetReceiver() { override val glanceAppWidget: GlanceAppWidget = FocusWidget() }
