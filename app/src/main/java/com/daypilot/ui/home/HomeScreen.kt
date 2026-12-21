package com.daypilot.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.daypilot.AppContainer
import com.daypilot.container
import com.daypilot.data.db.CategoryEntity
import com.daypilot.data.db.HabitEntity
import com.daypilot.data.db.TaskEntity
import com.daypilot.domain.DayTime
import com.daypilot.domain.DisplayStatus
import com.daypilot.domain.NaturalLanguageParser
import com.daypilot.domain.Priority
import com.daypilot.domain.ScheduleLogic
import com.daypilot.domain.ShiftPlan
import com.daypilot.domain.TaskState
import com.daypilot.domain.displayStatus
import com.daypilot.ui.common.DPCard
import com.daypilot.ui.common.EmptyState
import com.daypilot.ui.common.PlanPreviewDialog
import com.daypilot.ui.common.ProgressRing
import com.daypilot.ui.common.QuickAction
import com.daypilot.ui.common.SectionHeader
import com.daypilot.ui.common.SwipeableTask
import com.daypilot.ui.common.TaskActionsSheet
import com.daypilot.ui.common.TaskCard
import com.daypilot.ui.common.TaskOps
import com.daypilot.ui.common.VoiceButton
import com.daypilot.ui.common.byId
import com.daypilot.ui.common.compositeOn
import com.daypilot.ui.common.productiveFilter
import com.daypilot.ui.common.rememberNow
import com.daypilot.ui.openTab
import com.daypilot.ui.theme.DP
import com.daypilot.ui.theme.LocalSettings
import com.daypilot.ui.theme.MonoDigits
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(private val c: AppContainer) : ViewModel() {
    val day = MutableStateFlow(DayTime.today())
    val ops = TaskOps(c)

    /** Today's tasks plus yesterday's tasks that run past midnight into today. */
    val tasks = day.flatMapLatest { d ->
        combine(c.tasks.observeDay(d), c.tasks.observeDay(d - 1)) { t, y ->
            y.filter { it.endMinute > DayTime.MINUTES_PER_DAY && it.state != TaskState.RESCHEDULED } + t
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tomorrowCount = day.flatMapLatest { c.tasks.observeDay(it + 1) }.map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val categories = c.tasks.observeCategories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val focusMinutes = day.flatMapLatest { c.focusRepo.observeRange(it, it) }.map { l -> l.sumOf { it.minutes } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)
    val habits = c.habits.observeActive().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val habitDone = day.flatMapLatest { d -> c.habits.observeLogs(d, d) }.map { l -> l.map { it.habitId }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())
    val alarms = c.alarms.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    var lastDeleted: List<TaskEntity> = emptyList()

    init { viewModelScope.launch { val d = day.value; c.tasks.materialize(d, d + 1) } }

    fun refreshDay() { val t = DayTime.today(); if (t != day.value) { day.value = t; viewModelScope.launch { c.tasks.materialize(t, t + 1) } } }

    fun perform(task: TaskEntity, a: QuickAction, onMsg: (String) -> Unit) = viewModelScope.launch { onMsg(ops.perform(task, a)) }

    fun toggleComplete(task: TaskEntity) = viewModelScope.launch {
        c.tasks.setState(task.id, if (task.state == TaskState.COMPLETED) TaskState.PENDING else TaskState.COMPLETED)
    }

    fun delete(task: TaskEntity, onDone: () -> Unit) = viewModelScope.launch {
        lastDeleted = c.tasks.delete(task, wholeSeries = false, today = DayTime.today()); onDone()
    }

    fun undoDelete() = viewModelScope.launch { c.tasks.restore(lastDeleted); lastDeleted = emptyList() }

    fun toggleHabit(h: HabitEntity) = viewModelScope.launch { c.habits.toggle(h.id, day.value) }

    suspend fun proposePlan(): ShiftPlan = ops.proposePlan(day.value)
    fun applyPlan(p: ShiftPlan) = viewModelScope.launch { ops.applyPlan(p, day.value) }

    /** Natural-language quick add. Returns a confirmation message and the new task id. */
    suspend fun quickAdd(text: String): Pair<String, Long> {
        val s = c.settings.current()
        val cats = c.tasks.categoriesNow()
        val parsed = NaturalLanguageParser(cats.map { it.name }).parse(text, LocalDate.now(), DayTime.nowMinute())
        val dur = parsed.durationMinutes ?: s.defaultDuration
        val start = parsed.startMinute ?: run {
            val dayTasks = c.tasks.getDay(parsed.epochDay)
            val from = if (parsed.epochDay == DayTime.today()) maxOf(DayTime.nowMinute(), s.wakeMinute) else s.wakeMinute
            val probe = TaskEntity(title = "", epochDay = parsed.epochDay, startMinute = 0, durationMinutes = dur)
            ScheduleLogic.nextFreeSlot(probe, dayTasks, from, DayTime.normalizedSleep(s.wakeMinute, s.sleepMinute)) ?: DayTime.roundUp(from)
        }
        val cat = cats.firstOrNull { it.name.equals(parsed.categoryName, true) }
        val id = c.tasks.save(
            TaskEntity(
                title = parsed.title, epochDay = parsed.epochDay, startMinute = start, durationMinutes = dur,
                priority = parsed.priority ?: Priority.MEDIUM, categoryId = cat?.id, reminderOffset = s.defaultReminder,
                repeat = parsed.repeat, repeatDays = parsed.repeatDays,
            )
        )
        return "Added “${parsed.title}” · ${DayTime.relativeDayName(parsed.epochDay)} ${DayTime.formatMinute(start, s.use24h)}" to id
    }
}

@Composable
fun HomeScreen(nav: NavController) {
    val c = LocalContext.current.container
    val vm: HomeViewModel = viewModel { HomeViewModel(c) }
    val s = LocalSettings.current
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val focusMin by vm.focusMinutes.collectAsStateWithLifecycle()
    val habits by vm.habits.collectAsStateWithLifecycle()
    val habitDone by vm.habitDone.collectAsStateWithLifecycle()
    val alarms by vm.alarms.collectAsStateWithLifecycle()
    val tomorrowCount by vm.tomorrowCount.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    val now = rememberNow(1000)
    val today = DayTime.epochDayOf(now)
    val nowMinute = DayTime.minuteOf(now)
    LaunchedEffect(today) { vm.refreshDay() }

    var sheetTask by remember { mutableStateOf<TaskEntity?>(null) }
    var plan by remember { mutableStateOf<ShiftPlan?>(null) }
    var bannerDismissed by rememberSaveable { mutableStateOf(false) }
    var quickText by rememberSaveable { mutableStateOf("") }

    fun msg(text: String) = scope.launch { snackbar.showSnackbar(text, duration = SnackbarDuration.Short) }
    fun deleteWithUndo(t: TaskEntity) = vm.delete(t) {
        scope.launch {
            val r = snackbar.showSnackbar("Deleted “${t.title}”", actionLabel = "Undo", duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) vm.undoDelete()
        }
    }
    fun submitQuick(text: String) {
        if (text.isBlank()) return
        quickText = ""
        focusManager.clearFocus()
        scope.launch {
            val (m, id) = vm.quickAdd(text)
            val r = snackbar.showSnackbar(m, actionLabel = "Edit", duration = SnackbarDuration.Long)
            if (r == SnackbarResult.ActionPerformed) nav.navigate("editor?taskId=$id")
        }
    }

    // Statuses relative to "today" (yesterday's overnight tasks are shifted by a day).
    fun statusOf(t: TaskEntity): DisplayStatus = displayStatus(t, today, nowMinute)
    val todays = tasks.filter { it.state != TaskState.RESCHEDULED }
    val completed = todays.count { it.state == TaskState.COMPLETED }
    val current = todays.firstOrNull { statusOf(it) == DisplayStatus.IN_PROGRESS }
    val next = todays.filter { statusOf(it) == DisplayStatus.UPCOMING }.minByOrNull { (it.epochDay - today) * 1440 + it.startMinute }
    val productive = todays.filter { it.state == TaskState.COMPLETED && productiveFilter(cats)(it) }.sumOf { it.durationMinutes }
    val todayOnly = tasks.filter { it.epochDay == today }
    val behind = ScheduleLogic.behindMinutes(todayOnly, nowMinute)
    val freeLeft = ScheduleLogic.freeMinutes(todayOnly, maxOf(nowMinute, s.wakeMinute), DayTime.normalizedSleep(s.wakeMinute, s.sleepMinute))
    val overlaps = ScheduleLogic.overlappingIds(todayOnly)
    val nextAlarm = alarms.filter { it.enabled }.minByOrNull { c.alarmScheduler.nextTriggerMillis(it, now) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.navigate("editor?day=$today") },
                icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("Task") },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth().statusBarsPadding(), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text("${DayTime.greeting(nowMinute)}, ${s.displayName}! 👋", style = MaterialTheme.typography.headlineSmall)
                        Text(DayTime.formatDate(today), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            DayTime.formatMinute(nowMinute, s.use24h),
                            style = MaterialTheme.typography.displaySmall.merge(MonoDigits), color = MaterialTheme.colorScheme.primary,
                        )
                        nextAlarm?.let { a ->
                            Text(
                                "⏰ Next alarm ${DayTime.formatMinute(a.hour * 60 + a.minute, s.use24h)} · ${com.daypilot.domain.AlarmTime.untilText(c.alarmScheduler.nextTriggerMillis(a, now), now)}",
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable { nav.navigate("alarms") },
                            )
                        }
                    }
                    IconButton(onClick = { nav.navigate("search") }) { Icon(Icons.Outlined.Search, "Search tasks") }
                    IconButton(onClick = { nav.navigate("alarms") }) { Icon(Icons.Outlined.Alarm, "Alarms") }
                }
            }

            if (behind >= 15 && !bannerDismissed) item {
                DPCard(container = DP.Warning.copy(alpha = 0.14f).compositeOn(MaterialTheme.colorScheme.surface)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.WarningAmber, null, tint = DP.Warning)
                        Spacer(Modifier.width(8.dp))
                        Text("You are running ${DayTime.formatDuration(behind)} behind schedule.", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    }
                    Text("Would you like to adjust today's plan?", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { scope.launch { plan = vm.proposePlan() } }) { Text("Adjust plan") }
                        TextButton(onClick = { bannerDismissed = true }) { Text("Not now") }
                    }
                }
            }

            item {
                DPCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val pct = if (todays.isEmpty()) 0f else completed.toFloat() / todays.size
                        ProgressRing(pct, size = 104.dp, stroke = 11.dp) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${(pct * 100).toInt()}%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text("$completed/${todays.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniStat("✅", "Completed", "$completed of ${todays.size} tasks")
                            MiniStat("💪", "Productive time", DayTime.formatDuration(productive))
                            MiniStat("🎯", "Focus today", DayTime.formatDuration(focusMin))
                            MiniStat("🕊️", "Free time left", DayTime.formatDuration(freeLeft))
                        }
                    }
                }
            }

            item {
                NowNextCard(
                    current = current, next = next, today = today, nowMs = now, cats = cats,
                    onComplete = { vm.perform(it, QuickAction.COMPLETE, ::msg) },
                    onFocus = { t -> scope.launch { c.focus.attachTask(t.id, t.title) }; nav.openTab("focus") },
                    onOpen = { sheetTask = it },
                )
            }

            item {
                OutlinedTextField(
                    value = quickText, onValueChange = { quickText = it }, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Quick add: “Gym tomorrow 7am for 1h”") }, singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    trailingIcon = {
                        Row {
                            VoiceButton { spoken -> quickText = spoken; submitQuick(spoken) }
                            IconButton(onClick = { submitQuick(quickText) }, enabled = quickText.isNotBlank()) { Icon(Icons.AutoMirrored.Outlined.Send, "Add task") }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitQuick(quickText) }),
                )
            }

            if (habits.isNotEmpty()) item {
                SectionHeader("Today's habits") { TextButton(onClick = { nav.navigate("habits") }) { Text("All habits") } }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(habits, key = { it.id }) { h -> HabitChip(h, h.id in habitDone) { vm.toggleHabit(h) } }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DPCard(Modifier.weight(1f), onClick = { nav.navigate("planner?day=${today + 1}") }) {
                        Icon(Icons.Outlined.EditCalendar, null, tint = MaterialTheme.colorScheme.primary)
                        Text("Plan tomorrow", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                        Text(if (tomorrowCount == 0) "Nothing planned yet" else "$tomorrowCount tasks planned", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DPCard(Modifier.weight(1f), onClick = { nav.navigate("review?day=$today") }) {
                        Icon(Icons.Outlined.Bedtime, null, tint = DP.Secondary)
                        Text("Night review", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                        Text("Score, mood & reflection", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item { SectionHeader("Today's timeline", action = { Text("${todays.size} tasks", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }) }

            if (tasks.isEmpty()) item {
                EmptyState("🗓️", "No tasks today", "Plan your day or start from a template.") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { nav.navigate("planner?day=$today") }) { Text("Plan My Day") }
                        OutlinedButton(onClick = { nav.navigate("editor?day=$today") }) { Text("Add a task") }
                    }
                }
            }

            items(tasks, key = { it.id }) { t ->
                val st = statusOf(t)
                Box(Modifier.animateItem()) {
                    SwipeableTask(
                        onComplete = { if (t.state != TaskState.COMPLETED) vm.perform(t, QuickAction.COMPLETE, ::msg) else vm.toggleComplete(t) },
                        onDelete = { deleteWithUndo(t) },
                    ) {
                        TaskCard(
                            task = t, category = cats.byId(t.categoryId), status = st, overlapped = t.id in overlaps,
                            showDate = t.epochDay != today,
                            onClick = { sheetTask = t }, onToggleComplete = { vm.toggleComplete(t) },
                        )
                    }
                }
            }
            if (tasks.isNotEmpty()) item {
                Text(
                    "Swipe right to complete · swipe left to delete · tap for more options",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
            }
        }
    }

    sheetTask?.let { t ->
        TaskActionsSheet(
            task = t, category = cats.byId(t.categoryId), onDismiss = { sheetTask = null },
            onAction = { a -> vm.perform(t, a, ::msg); sheetTask = null },
            onEdit = { sheetTask = null; nav.navigate("editor?taskId=${t.id}") },
            onFocus = { sheetTask = null; scope.launch { c.focus.attachTask(t.id, t.title) }; nav.openTab("focus") },
            onDelete = { sheetTask = null; deleteWithUndo(t) },
        )
    }
    plan?.let { p ->
        PlanPreviewDialog(p, onDismiss = { plan = null }, onConfirm = { vm.applyPlan(p); plan = null; bannerDismissed = true; msg("Plan updated") })
    }
}

@Composable
private fun MiniStat(emoji: String, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, Modifier.width(26.dp))
        Column {
            Text(value, style = MaterialTheme.typography.titleSmall)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun NowNextCard(
    current: TaskEntity?, next: TaskEntity?, today: Long, nowMs: Long, cats: List<CategoryEntity>,
    onComplete: (TaskEntity) -> Unit, onFocus: (TaskEntity) -> Unit, onOpen: (TaskEntity) -> Unit,
) {
    val s = LocalSettings.current
    val nowAbs = DayTime.minuteOf(nowMs)
    DPCard(container = MaterialTheme.colorScheme.primaryContainer) {
        if (current != null) {
            val start = (current.epochDay - today) * 1440 + current.startMinute
            val end = start + current.durationMinutes
            val left = (end - nowAbs).toInt().coerceAtLeast(0)
            val progress = ((nowAbs - start).toFloat() / current.durationMinutes).coerceIn(0f, 1f)
            Text("NOW", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text(
                "${current.icon.ifBlank { cats.byId(current.categoryId)?.emoji ?: "" }} ${current.title}".trim(),
                style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.clickable { onOpen(current) },
            )
            Text("${DayTime.formatDuration(left)} remaining · ends ${DayTime.formatMinute(current.endMinute, s.use24h)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(6.dp).clip(RoundedCornerShape(3.dp)))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onComplete(current) }) { Icon(Icons.Outlined.CheckCircle, null); Spacer(Modifier.width(6.dp)); Text("Complete") }
                FilledTonalButton(onClick = { onFocus(current) }) { Icon(Icons.Outlined.Timer, null); Spacer(Modifier.width(6.dp)); Text("Focus") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.SelfImprovement, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Nothing scheduled right now", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        if (next != null) {
            val startIn = ((next.epochDay - today) * 1440 + next.startMinute - nowAbs).toInt()
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onOpen(next) }.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("NEXT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text(next.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1)
                Text("${DayTime.formatMinute(next.startMinute, s.use24h)} · in ${DayTime.formatDuration(startIn)}", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun HabitChip(h: HabitEntity, done: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(16.dp))
            .background(if (done) DP.Success.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(if (done) DP.Success else MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Text(if (done) "✓" else h.emoji, color = if (done) Color.White else Color.Unspecified)
        }
        Text(h.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
    }
}
