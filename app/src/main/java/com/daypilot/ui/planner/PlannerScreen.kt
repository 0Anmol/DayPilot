package com.daypilot.ui.planner

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.daypilot.AppContainer
import com.daypilot.container
import com.daypilot.data.db.DayCount
import com.daypilot.data.db.TaskEntity
import com.daypilot.domain.DayTime
import com.daypilot.domain.Interval
import com.daypilot.domain.ScheduleLogic
import com.daypilot.domain.ShiftPlan
import com.daypilot.domain.TaskState
import com.daypilot.domain.displayStatus
import com.daypilot.ui.common.DPCard
import com.daypilot.ui.common.DatePickerDialogFor
import com.daypilot.ui.common.EmptyState
import com.daypilot.ui.common.PlanPreviewDialog
import com.daypilot.ui.common.PriorityIcon
import com.daypilot.ui.common.QuickAction
import com.daypilot.ui.common.SwipeableTask
import com.daypilot.ui.common.TaskActionsSheet
import com.daypilot.ui.common.TaskCard
import com.daypilot.ui.common.TaskOps
import com.daypilot.ui.common.byId
import com.daypilot.ui.openTab
import com.daypilot.ui.theme.DP
import com.daypilot.ui.theme.LocalSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

enum class PlannerMode(val label: String) { DAY("Day"), WEEK("Week"), MONTH("Month"), LIST("Checklist") }

@OptIn(ExperimentalCoroutinesApi::class)
class PlannerViewModel(private val c: AppContainer, initialDay: Long) : ViewModel() {
    val day = MutableStateFlow(initialDay)
    val ops = TaskOps(c)
    val tasks = day.flatMapLatest { c.tasks.observeDay(it) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val weekTasks = day.flatMapLatest { d -> val mon = weekStart(d); c.tasks.observeRange(mon, mon + 6) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val monthCounts = day.flatMapLatest { d ->
        val ym = YearMonth.from(LocalDate.ofEpochDay(d))
        c.tasks.observeCounts(ym.atDay(1).toEpochDay(), ym.atEndOfMonth().toEpochDay())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val categories = c.tasks.observeCategories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val templates = c.tasks.observeTemplates().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    var lastDeleted: List<TaskEntity> = emptyList()

    init {
        viewModelScope.launch {
            day.collect { d ->
                val ym = YearMonth.from(LocalDate.ofEpochDay(d))
                // Recurring tasks become visible in every view of this month.
                c.tasks.materialize(minOf(ym.atDay(1).toEpochDay(), weekStart(d)), maxOf(ym.atEndOfMonth().toEpochDay(), weekStart(d) + 6))
            }
        }
    }

    fun setDay(d: Long) { day.value = d }
    fun perform(t: TaskEntity, a: QuickAction, onMsg: (String) -> Unit) = viewModelScope.launch { onMsg(ops.perform(t, a)) }
    fun toggle(t: TaskEntity) = viewModelScope.launch { c.tasks.setState(t.id, if (t.state == TaskState.COMPLETED) TaskState.PENDING else TaskState.COMPLETED) }
    fun delete(t: TaskEntity, done: () -> Unit) = viewModelScope.launch { lastDeleted = c.tasks.delete(t, false, DayTime.today()); done() }
    fun undo() = viewModelScope.launch { c.tasks.restore(lastDeleted); lastDeleted = emptyList() }
    fun copyFrom(from: Long, onMsg: (String) -> Unit) = viewModelScope.launch {
        val n = c.tasks.copyDay(from, day.value)
        onMsg(if (n == 0) "${DayTime.relativeDayName(from)} has no tasks to copy" else "Copied $n tasks from ${DayTime.relativeDayName(from)}")
    }
    fun duplicateTo(to: Long, onMsg: (String) -> Unit) = viewModelScope.launch {
        val n = c.tasks.copyDay(day.value, to); onMsg("Duplicated $n tasks to ${DayTime.relativeDayName(to)}")
    }
    fun carryForward(onMsg: (String) -> Unit) = viewModelScope.launch {
        val n = c.tasks.carryForward(day.value - 1, day.value)
        onMsg(if (n == 0) "No unfinished tasks on ${DayTime.relativeDayName(day.value - 1)}" else "Carried forward $n unfinished tasks")
    }
    fun applyTemplate(id: Long, onMsg: (String) -> Unit) = viewModelScope.launch {
        val n = c.tasks.applyTemplate(id, day.value, c.settings.current().defaultReminder); onMsg("Added $n tasks from template")
    }
    fun saveTemplate(name: String, onMsg: (String) -> Unit) = viewModelScope.launch { c.tasks.saveDayAsTemplate(day.value, name); onMsg("Template “$name” saved") }
    fun reorder(ids: List<Long>) = viewModelScope.launch { c.tasks.reorder(day.value, ids) }
    suspend fun plan(): ShiftPlan = ops.proposePlan(day.value)
    fun applyPlan(p: ShiftPlan) = viewModelScope.launch { ops.applyPlan(p, day.value) }
    fun dismissHint() = viewModelScope.launch { c.settings.update { it.copy(firstScheduleHint = false) } }

    companion object {
        fun weekStart(d: Long): Long = d - (LocalDate.ofEpochDay(d).dayOfWeek.value - 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlannerScreen(nav: NavController, initialDay: Long) {
    val c = LocalContext.current.container
    val vm: PlannerViewModel = viewModel(key = "planner") { PlannerViewModel(c, initialDay) }
    LaunchedEffect(initialDay) { vm.setDay(initialDay) }
    val s = LocalSettings.current
    val day by vm.day.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val week by vm.weekTasks.collectAsStateWithLifecycle()
    val month by vm.monthCounts.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    val today = DayTime.today()
    val nowMinute = DayTime.nowMinute()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var mode by rememberSaveable { mutableStateOf(PlannerMode.DAY) }
    var menu by remember { mutableStateOf(false) }
    var datePicker by remember { mutableStateOf<String?>(null) }
    var templateSheet by remember { mutableStateOf(false) }
    var saveTemplateDialog by remember { mutableStateOf(false) }
    var reorderMode by rememberSaveable { mutableStateOf(false) }
    var sheetTask by remember { mutableStateOf<TaskEntity?>(null) }
    var plan by remember { mutableStateOf<ShiftPlan?>(null) }
    var sortByPriority by rememberSaveable { mutableStateOf(false) }

    fun msg(t: String) = scope.launch { snackbar.showSnackbar(t, duration = SnackbarDuration.Short) }
    fun deleteWithUndo(t: TaskEntity) = vm.delete(t) {
        scope.launch {
            if (snackbar.showSnackbar("Deleted “${t.title}”", "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) vm.undo()
        }
    }

    val windowStart = s.wakeMinute
    val windowEnd = DayTime.normalizedSleep(s.wakeMinute, s.sleepMinute)
    val active = tasks.filter { it.state != TaskState.RESCHEDULED }
    val overlaps = ScheduleLogic.overlappingIds(tasks)
    val free = ScheduleLogic.freeMinutes(tasks, if (day == today) maxOf(windowStart, nowMinute) else windowStart, windowEnd)
    val planned = active.filter { it.state != TaskState.SKIPPED }.sumOf { it.durationMinutes }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (day == today + 1) "Plan tomorrow" else "Planner")
                        Text(DayTime.formatDate(day, "EEEE, d MMM yyyy"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    IconButton(onClick = { datePicker = "go" }) { Icon(Icons.Outlined.CalendarMonth, "Pick a date") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More planning options") }
                        DropdownMenu(menu, { menu = false }) {
                            if (day != today) DropdownMenuItem(text = { Text("Copy today's schedule here") }, onClick = { menu = false; vm.copyFrom(today, ::msg) })
                            DropdownMenuItem(text = { Text("Copy from previous day") }, onClick = { menu = false; vm.copyFrom(day - 1, ::msg) })
                            DropdownMenuItem(text = { Text("Duplicate this day to…") }, onClick = { menu = false; datePicker = "dup" })
                            DropdownMenuItem(text = { Text("Carry forward unfinished from ${DayTime.relativeDayName(day - 1).lowercase()}") }, onClick = { menu = false; vm.carryForward(::msg) })
                            DropdownMenuItem(text = { Text("Apply a template…") }, onClick = { menu = false; templateSheet = true })
                            DropdownMenuItem(text = { Text("Save day as template…") }, onClick = { menu = false; saveTemplateDialog = true }, enabled = tasks.isNotEmpty())
                            DropdownMenuItem(text = { Text(if (reorderMode) "Finish reordering" else "Reorder tasks") }, onClick = { menu = false; reorderMode = !reorderMode; mode = PlannerMode.DAY })
                            if (day >= today) DropdownMenuItem(text = { Text("Auto-adjust remaining tasks") }, onClick = { menu = false; scope.launch { plan = vm.plan() } })
                            DropdownMenuItem(text = { Text("Manage templates") }, onClick = { menu = false; nav.navigate("templates") })
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        floatingActionButton = { FloatingActionButton(onClick = { nav.navigate("editor?day=$day") }) { Icon(Icons.Outlined.Add, "Add task") } },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            // Date strip
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.setDay(day - step(mode)) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous") }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                    FilterChip(day == today, { vm.setDay(today) }, { Text("Today") })
                    FilterChip(day == today + 1, { vm.setDay(today + 1) }, { Text("Tomorrow") })
                    if (day != today && day != today + 1) FilterChip(true, { datePicker = "go" }, { Text(DayTime.formatDate(day, "d MMM")) })
                }
                IconButton(onClick = { vm.setDay(day + step(mode)) }) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next") }
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                PlannerMode.entries.forEachIndexed { i, m ->
                    SegmentedButton(selected = mode == m, onClick = { mode = m; if (m != PlannerMode.DAY) reorderMode = false }, shape = SegmentedButtonDefaults.itemShape(i, PlannerMode.entries.size)) { Text(m.label, maxLines = 1) }
                }
            }
            if (mode == PlannerMode.DAY || mode == PlannerMode.LIST) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryPill("${active.size}", "tasks", Modifier.weight(1f))
                    SummaryPill(DayTime.formatDuration(planned), "planned", Modifier.weight(1f))
                    SummaryPill(DayTime.formatDuration(free), "free", Modifier.weight(1f))
                }
                if (overlaps.isNotEmpty()) Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(12.dp)).background(DP.Warning.copy(alpha = 0.14f)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.WarningAmber, null, tint = DP.Warning)
                    Spacer(Modifier.width(8.dp))
                    Text("${overlaps.size} tasks overlap. Tap a task to move it.", style = MaterialTheme.typography.bodySmall)
                }
            }

            when (mode) {
                PlannerMode.DAY -> if (reorderMode) ReorderList(tasks, onDone = { ids -> vm.reorder(ids); reorderMode = false; msg("Order saved") })
                else DayTimeline(
                    tasks = tasks, free = ScheduleLogic.freeSlots(tasks, if (day == today) maxOf(windowStart, DayTime.roundUp(nowMinute)) else windowStart, windowEnd, 15),
                    overlaps = overlaps, cats = cats, today = today, nowMinute = nowMinute,
                    showHint = s.firstScheduleHint && tasks.isEmpty(),
                    templates = templates.map { it.id to "${it.emoji} ${it.name}" },
                    onApplyTemplate = { vm.applyTemplate(it, ::msg); vm.dismissHint() },
                    onDismissHint = { vm.dismissHint() },
                    onAddAt = { start -> nav.navigate("editor?day=$day&start=$start") },
                    onOpen = { sheetTask = it },
                    onToggle = { vm.toggle(it) },
                    onDelete = { deleteWithUndo(it) },
                )
                PlannerMode.WEEK -> WeekView(PlannerViewModel.weekStart(day), week, today, nowMinute) { vm.setDay(it); mode = PlannerMode.DAY }
                PlannerMode.MONTH -> MonthView(day, month, today) { vm.setDay(it); mode = PlannerMode.DAY }
                PlannerMode.LIST -> ChecklistView(tasks, sortByPriority, { sortByPriority = it }, today, nowMinute, onToggle = { vm.toggle(it) }, onOpen = { sheetTask = it })
            }
        }
    }

    datePicker?.let { what ->
        DatePickerDialogFor(day, onDismiss = { datePicker = null }) { picked ->
            datePicker = null
            if (what == "dup") vm.duplicateTo(picked, ::msg) else vm.setDay(picked)
        }
    }
    if (templateSheet) ModalBottomSheet(onDismissRequest = { templateSheet = false }) {
        Text("Apply a template to ${DayTime.relativeDayName(day)}", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleMedium)
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            items(templates, key = { it.id }) { t ->
                ListItem(
                    headlineContent = { Text(t.name) },
                    leadingContent = { Text(t.emoji, style = MaterialTheme.typography.titleLarge) },
                    supportingContent = { Text(if (t.builtIn) "Built-in" else "Custom") },
                    modifier = Modifier.clickable { templateSheet = false; vm.applyTemplate(t.id, ::msg) },
                )
            }
        }
    }
    if (saveTemplateDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { saveTemplateDialog = false },
            title = { Text("Save as template") },
            text = { OutlinedTextField(name, { name = it }, label = { Text("Template name") }, singleLine = true) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { vm.saveTemplate(name.trim(), ::msg); saveTemplateDialog = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { saveTemplateDialog = false }) { Text("Cancel") } },
        )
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
    plan?.let { p -> PlanPreviewDialog(p, { plan = null }) { vm.applyPlan(p); plan = null; msg("Plan updated") } }
}

private fun step(mode: PlannerMode): Long = when (mode) { PlannerMode.WEEK -> 7; PlannerMode.MONTH -> 30; else -> 1 }

@Composable
private fun SummaryPill(value: String, label: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private sealed interface TimelineRow {
    data class T(val task: TaskEntity) : TimelineRow
    data class Free(val slot: Interval) : TimelineRow
}

@Composable
private fun DayTimeline(
    tasks: List<TaskEntity>, free: List<Interval>, overlaps: Set<Long>, cats: List<com.daypilot.data.db.CategoryEntity>,
    today: Long, nowMinute: Int, showHint: Boolean, templates: List<Pair<Long, String>>,
    onApplyTemplate: (Long) -> Unit, onDismissHint: () -> Unit, onAddAt: (Int) -> Unit,
    onOpen: (TaskEntity) -> Unit, onToggle: (TaskEntity) -> Unit, onDelete: (TaskEntity) -> Unit,
) {
    val s = LocalSettings.current
    val rows: List<TimelineRow> = (tasks.map { TimelineRow.T(it) } + free.map { TimelineRow.Free(it) })
        .sortedBy { when (it) { is TimelineRow.T -> it.task.startMinute * 2 + 1; is TimelineRow.Free -> it.slot.start * 2 } }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showHint) item {
            DPCard(container = MaterialTheme.colorScheme.primaryContainer) {
                Text("Let's create your first schedule ✨", style = MaterialTheme.typography.titleMedium)
                Text("Start from a ready-made routine, or tap + to add tasks one by one. You can edit everything afterwards.", style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.padding(top = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        templates.take(5).forEach { (id, name) -> AssistChip(onClick = { onApplyTemplate(id) }, label = { Text(name) }) }
                    }
                }
                TextButton(onClick = onDismissHint) { Text("I'll add tasks myself") }
            }
        }
        if (tasks.isEmpty() && !showHint) item {
            EmptyState("📝", "Nothing planned", "Tap + to add a task, or tap a free slot below.")
        }
        items(rows, key = { when (it) { is TimelineRow.T -> "t${it.task.id}"; is TimelineRow.Free -> "f${it.slot.start}" } }) { row ->
            when (row) {
                is TimelineRow.Free -> Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
                        .clickable { onAddAt(row.slot.start) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Free · ${DayTime.formatRange(row.slot.start, row.slot.length, s.use24h)} (${DayTime.formatDuration(row.slot.length)})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.Add, "Add task in this free slot", tint = MaterialTheme.colorScheme.primary)
                }
                is TimelineRow.T -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.animateItem()) {
                    Text(DayTime.formatMinute(row.task.startMinute, s.use24h), Modifier.width(62.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Box(Modifier.weight(1f)) {
                        SwipeableTask(onComplete = { onToggle(row.task) }, onDelete = { onDelete(row.task) }) {
                            TaskCard(
                                row.task, cats.byId(row.task.categoryId), displayStatus(row.task, today, nowMinute),
                                overlapped = row.task.id in overlaps, onClick = { onOpen(row.task) }, onToggleComplete = { onToggle(row.task) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Drag the handle (or use the arrow buttons) to change the order; time slots stay in place. */
@Composable
private fun ReorderList(tasks: List<TaskEntity>, onDone: (List<Long>) -> Unit) {
    val s = LocalSettings.current
    var order by remember(tasks.map { it.id }) { mutableStateOf(tasks.filter { it.isOpen }) }
    var dragging by remember { mutableStateOf<Long?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val rowPx = with(LocalDensity.current) { 76.dp.toPx() }
    val slots = order.map { it.startMinute }.sorted()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Drag ☰ or use the arrows. Tasks take over the time slots in their new order. Completed tasks stay put.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        order.forEachIndexed { i, t ->
            val isDragging = dragging == t.id
            Row(
                Modifier.fillMaxWidth().height(68.dp).padding(vertical = 4.dp)
                    .zIndex(if (isDragging) 1f else 0f)
                    .graphicsLayer { translationY = if (isDragging) offset else 0f; shadowElevation = if (isDragging) 12f else 0f }
                    .clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surface).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Outlined.DragHandle, "Drag to reorder",
                    Modifier.size(40.dp).padding(8.dp).pointerInput(t.id) {
                        detectDragGestures(
                            onDragStart = { dragging = t.id; offset = 0f },
                            onDragEnd = { dragging = null; offset = 0f },
                            onDragCancel = { dragging = null; offset = 0f },
                        ) { change, drag ->
                            change.consume()
                            offset += drag.y
                            val idx = order.indexOfFirst { it.id == t.id }
                            if (offset > rowPx / 2 && idx < order.lastIndex) {
                                order = order.toMutableList().apply { add(idx + 1, removeAt(idx)) }; offset -= rowPx
                            } else if (offset < -rowPx / 2 && idx > 0) {
                                order = order.toMutableList().apply { add(idx - 1, removeAt(idx)) }; offset += rowPx
                            }
                        }
                    },
                )
                Column(Modifier.weight(1f)) {
                    Text(t.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text("→ ${DayTime.formatMinute(slots.getOrElse(i) { t.startMinute }, s.use24h)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { if (i > 0) order = order.toMutableList().apply { add(i - 1, removeAt(i)) } }, enabled = i > 0) { Icon(Icons.Outlined.KeyboardArrowUp, "Move up") }
                IconButton(onClick = { if (i < order.lastIndex) order = order.toMutableList().apply { add(i + 1, removeAt(i)) } }, enabled = i < order.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, "Move down") }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = { onDone(order.map { it.id }) }, modifier = Modifier.fillMaxWidth()) { Text("Save order") }
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun WeekView(monday: Long, tasks: List<TaskEntity>, today: Long, nowMinute: Int, onPick: (Long) -> Unit) {
    val s = LocalSettings.current
    LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items((0..6).map { monday + it }, key = { it }) { d ->
            val list = tasks.filter { it.epochDay == d && it.state != TaskState.RESCHEDULED }
            val done = list.count { it.state == TaskState.COMPLETED }
            DPCard(onClick = { onPick(d) }, container = if (d == today) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.width(56.dp)) {
                        Text(DayTime.dayOfWeekShort(d), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(LocalDate.ofEpochDay(d).dayOfMonth.toString(), style = MaterialTheme.typography.headlineSmall)
                    }
                    Column(Modifier.weight(1f)) {
                        if (list.isEmpty()) Text("No tasks", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        list.take(3).forEach {
                            Text("${DayTime.formatMinute(it.startMinute, s.use24h)}  ${it.title}", style = MaterialTheme.typography.bodySmall, maxLines = 1,
                                color = if (it.state == TaskState.COMPLETED) DP.Success else MaterialTheme.colorScheme.onSurface)
                        }
                        if (list.size > 3) Text("+${list.size - 3} more", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    if (list.isNotEmpty()) Text("$done/${list.size}", style = MaterialTheme.typography.titleSmall)
                }
                if (list.isNotEmpty()) LinearProgressIndicator(progress = { done.toFloat() / list.size }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun MonthView(day: Long, counts: List<DayCount>, today: Long, onPick: (Long) -> Unit) {
    val ym = YearMonth.from(LocalDate.ofEpochDay(day))
    val first = ym.atDay(1)
    val lead = first.dayOfWeek.value - 1
    val byDay = counts.associateBy { it.epochDay }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(DayTime.formatDate(first.toEpochDay(), "MMMM yyyy"), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Row { (1..7).forEach { Text(com.daypilot.domain.DayMask.letter(it), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        val cells = lead + ym.lengthOfMonth()
        val rows = (cells + 6) / 7
        for (r in 0 until rows) {
            Row {
                for (col in 0 until 7) {
                    val idx = r * 7 + col
                    val dom = idx - lead + 1
                    Box(Modifier.weight(1f).aspectRatio(0.85f).padding(2.dp)) {
                        if (dom in 1..ym.lengthOfMonth()) {
                            val d = ym.atDay(dom).toEpochDay()
                            val cnt = byDay[d]
                            val sel = d == day
                            Column(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
                                    .background(if (sel) MaterialTheme.colorScheme.primary else if (d == today) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface)
                                    .clickable { onPick(d) }.padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text("$dom", style = MaterialTheme.typography.labelLarge, color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, fontWeight = if (d == today) FontWeight.Bold else FontWeight.Normal)
                                if (cnt != null && cnt.total > 0) {
                                    Spacer(Modifier.height(2.dp))
                                    val allDone = cnt.done == cnt.total
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (allDone) DP.Success else if (d < today) DP.Danger else if (sel) Color.White else MaterialTheme.colorScheme.primary))
                                    Text("${cnt.total}", style = MaterialTheme.typography.labelSmall, color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("● green: all done · red: unfinished past day · number: tasks planned", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(80.dp))
    }
}

@Composable
private fun ChecklistView(
    tasks: List<TaskEntity>, byPriority: Boolean, setByPriority: (Boolean) -> Unit, today: Long, nowMinute: Int,
    onToggle: (TaskEntity) -> Unit, onOpen: (TaskEntity) -> Unit,
) {
    val s = LocalSettings.current
    val list = tasks.filter { it.state != TaskState.RESCHEDULED }.let { l ->
        if (byPriority) l.sortedWith(compareByDescending<TaskEntity> { it.priority.weight }.thenBy { it.startMinute }) else l
    }
    LazyColumn(contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!byPriority, { setByPriority(false) }, { Text("By time") })
                FilterChip(byPriority, { setByPriority(true) }, { Text("By priority") })
            }
        }
        items(list, key = { it.id }) { t ->
            val done = t.state == TaskState.COMPLETED
            Row(Modifier.fillMaxWidth().clickable { onOpen(t) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(done, { onToggle(t) })
                Column(Modifier.weight(1f)) {
                    Text(t.title, style = MaterialTheme.typography.bodyLarge, textDecoration = if (done) TextDecoration.LineThrough else null)
                    Text("${DayTime.formatMinute(t.startMinute, s.use24h)} · ${displayStatus(t, today, nowMinute).label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                PriorityIcon(t.priority)
            }
        }
    }
}
