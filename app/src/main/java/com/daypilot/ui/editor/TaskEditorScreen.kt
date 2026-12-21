package com.daypilot.ui.editor

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.daypilot.AppContainer
import com.daypilot.container
import com.daypilot.data.db.CategoryEntity
import com.daypilot.data.db.TaskEntity
import com.daypilot.domain.DayMask
import com.daypilot.domain.DayTime
import com.daypilot.domain.Defaults
import com.daypilot.domain.NaturalLanguageParser
import com.daypilot.domain.Priority
import com.daypilot.domain.ReminderOffset
import com.daypilot.domain.RepeatRule
import com.daypilot.domain.ScheduleLogic
import com.daypilot.domain.TaskState
import com.daypilot.ui.DPScaffold
import com.daypilot.ui.common.ColorRow
import com.daypilot.ui.common.DPCard
import com.daypilot.ui.common.DatePickerDialogFor
import com.daypilot.ui.common.EmojiRow
import com.daypilot.ui.common.QuickAction
import com.daypilot.ui.common.TaskOps
import com.daypilot.ui.common.TimePickerDialog
import com.daypilot.ui.common.VoiceButton
import com.daypilot.ui.theme.DP
import com.daypilot.ui.theme.LocalSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModel(private val c: AppContainer, private val taskId: Long, day: Long?, start: Int?) : ViewModel() {
    val form = MutableStateFlow<TaskEntity?>(null)
    private var original: TaskEntity? = null
    val categories = c.tasks.observeCategories().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val dayTasks = form.filterNotNull().map { it.epochDay }.distinctUntilChanged().flatMapLatest { c.tasks.observeDay(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val ops = TaskOps(c)

    init {
        viewModelScope.launch {
            if (taskId > 0) {
                val t = c.tasks.get(taskId)
                original = t; form.value = t
            } else {
                val s = c.settings.current()
                val d = day ?: DayTime.today()
                val from = if (d == DayTime.today()) maxOf(DayTime.nowMinute(), s.wakeMinute) else s.wakeMinute
                val probe = TaskEntity(title = "", epochDay = d, startMinute = 0, durationMinutes = s.defaultDuration)
                val st = start ?: ScheduleLogic.nextFreeSlot(probe, c.tasks.getDay(d), from, DayTime.normalizedSleep(s.wakeMinute, s.sleepMinute)) ?: DayTime.roundUp(from, 15)
                val t = probe.copy(startMinute = st, reminderOffset = s.defaultReminder)
                original = t; form.value = t
            }
        }
    }

    val isNew get() = taskId == 0L
    fun update(f: (TaskEntity) -> TaskEntity) { form.value = form.value?.let(f) }
    fun changed(): Boolean = form.value != original

    fun applyText(text: String) = viewModelScope.launch {
        val cats = c.tasks.categoriesNow()
        val p = NaturalLanguageParser(cats.map { it.name }).parse(text, LocalDate.now(), DayTime.nowMinute())
        update { t ->
            t.copy(
                title = p.title, epochDay = p.epochDay, startMinute = p.startMinute ?: t.startMinute,
                durationMinutes = p.durationMinutes ?: t.durationMinutes, priority = p.priority ?: t.priority,
                categoryId = cats.firstOrNull { it.name.equals(p.categoryName, true) }?.id ?: t.categoryId,
                repeat = p.repeat, repeatDays = p.repeatDays,
            )
        }
    }

    suspend fun save(): Long? {
        val t = form.value ?: return null
        if (t.title.isBlank()) return null
        val clean = t.copy(title = t.title.trim(), completedAt = if (t.state == TaskState.COMPLETED) (t.completedAt ?: System.currentTimeMillis()) else null)
        val id = c.tasks.save(clean)
        original = clean.copy(id = id); form.value = original
        return id
    }

    suspend fun delete(series: Boolean) { form.value?.takeIf { it.id != 0L }?.let { c.tasks.delete(it, series, DayTime.today()) } }

    suspend fun addCategory(name: String, emoji: String, color: Int): Long {
        val cats = c.tasks.categoriesNow()
        c.tasks.saveCategory(CategoryEntity(name = name, emoji = emoji, color = color, sortOrder = cats.size))
        return c.tasks.categoriesNow().last { it.name == name }.id
    }

    suspend fun quick(a: QuickAction): String {
        save()
        val t = form.value ?: return ""
        val m = ops.perform(t, a)
        c.tasks.get(t.id)?.let { original = it; form.value = it }
        return m
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskEditorScreen(nav: NavController, taskId: Long, day: Long?, start: Int?, reschedule: Boolean) {
    val ctx = LocalContext.current
    val c = ctx.container
    val vm: EditorViewModel = viewModel(key = "editor-$taskId-$day-$start") { EditorViewModel(c, taskId, day, start) }
    val s = LocalSettings.current
    val form by vm.form.collectAsStateWithLifecycle()
    val cats by vm.categories.collectAsStateWithLifecycle()
    val dayTasks by vm.dayTasks.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var picker by remember { mutableStateOf<String?>(null) }
    var numberDialog by remember { mutableStateOf<String?>(null) }
    var newCategory by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var nlText by remember { mutableStateOf("") }
    var titleError by remember { mutableStateOf(false) }

    fun leave() {
        scope.launch {
            if (vm.changed() && form?.title?.isNotBlank() == true) {
                vm.save(); Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show()
            }
            nav.popBackStack()
        }
    }
    BackHandler { leave() }

    val t = form ?: return
    val overlaps = ScheduleLogic.overlapsWith(t, dayTasks)
    val isSeriesPart = t.seriesId != null

    DPScaffold(
        title = if (vm.isNew) "New task" else "Edit task",
        onBack = ::leave,
        actions = {
            if (!vm.isNew) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete task") }
            TextButton(onClick = {
                scope.launch {
                    if (t.title.isBlank()) { titleError = true; return@launch }
                    vm.save(); Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show(); nav.popBackStack()
                }
            }) { Text("Save") }
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (vm.isNew) {
                OutlinedTextField(
                    value = nlText, onValueChange = { nlText = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Type naturally (optional)") },
                    placeholder = { Text("Study Python tomorrow at 8 AM for 2 hours") },
                    trailingIcon = {
                        Row {
                            VoiceButton { nlText = it; vm.applyText(it) }
                            IconButton(onClick = { vm.applyText(nlText) }, enabled = nlText.isNotBlank()) { Icon(Icons.AutoMirrored.Outlined.Send, "Fill in from text") }
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                )
            }
            if (!vm.isNew && t.isOpen) {
                DPCard(container = if (reschedule) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
                    Text(if (reschedule) "Reschedule this task" else "Quick actions", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            QuickAction.START_NOW to "Start now", QuickAction.NEXT_FREE to "Next free slot", QuickAction.POSTPONE_15 to "+15 min",
                            QuickAction.POSTPONE_30 to "+30 min", QuickAction.TOMORROW to "Tomorrow", QuickAction.SKIP to "Skip", QuickAction.COMPLETE to "Complete",
                        ).forEach { (a, label) ->
                            AssistChip(onClick = {
                                scope.launch {
                                    val m = vm.quick(a); Toast.makeText(ctx, m, Toast.LENGTH_SHORT).show()
                                    if (a == QuickAction.TOMORROW || a == QuickAction.COMPLETE || a == QuickAction.SKIP) nav.popBackStack()
                                }
                            }, label = { Text(label) })
                        }
                    }
                }
            }

            OutlinedTextField(
                value = t.title, onValueChange = { v -> titleError = false; vm.update { it.copy(title = v) } },
                label = { Text("Task title") }, singleLine = true, isError = titleError,
                supportingText = { if (titleError) Text("Please enter a title") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            OutlinedTextField(
                value = t.description, onValueChange = { v -> vm.update { it.copy(description = v) } },
                label = { Text("Description") }, modifier = Modifier.fillMaxWidth(), minLines = 2,
            )

            Label("When")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { picker = "date" }, Modifier.weight(1.2f)) {
                    Icon(Icons.Outlined.Event, null); Spacer(Modifier.width(6.dp)); Text(DayTime.relativeDayName(t.epochDay))
                }
                OutlinedButton(onClick = { picker = "start" }, Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Schedule, null); Spacer(Modifier.width(4.dp)); Text(DayTime.formatMinute(t.startMinute, s.use24h))
                }
                OutlinedButton(onClick = { picker = "end" }, Modifier.weight(1f)) {
                    Text("→ " + DayTime.formatMinute(t.endMinute, s.use24h))
                }
            }
            if (t.endMinute > DayTime.MINUTES_PER_DAY) Text("Ends after midnight (next day).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Estimated duration: ${DayTime.formatDuration(t.durationMinutes)}", style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 45, 60, 90, 120, 180).forEach { d ->
                    FilterChip(t.durationMinutes == d, { vm.update { it.copy(durationMinutes = d) } }, { Text(DayTime.formatDuration(d)) })
                }
                FilterChip(false, { numberDialog = "duration" }, { Text("Custom") })
            }
            if (overlaps.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(DP.Warning.copy(alpha = 0.14f)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.WarningAmber, null, tint = DP.Warning)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Overlaps with " + overlaps.joinToString { "“${it.title}” (${DayTime.formatRange(it.startMinute, it.durationMinutes, s.use24h)})" },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            Label("Priority")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Priority.entries.forEachIndexed { i, p ->
                    SegmentedButton(t.priority == p, { vm.update { it.copy(priority = p) } }, SegmentedButtonDefaults.itemShape(i, Priority.entries.size)) { Text(p.label) }
                }
            }

            Label("Category")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                cats.filter { !it.hidden || it.id == t.categoryId }.forEach { cat ->
                    FilterChip(t.categoryId == cat.id, { vm.update { it.copy(categoryId = if (it.categoryId == cat.id) null else cat.id) } }, { Text("${cat.emoji} ${cat.name}") })
                }
                AssistChip(onClick = { newCategory = true }, label = { Text("+ New category") })
            }

            Label("Reminder")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf(ReminderOffset.NONE) + ReminderOffset.presets).forEach { r ->
                    FilterChip(t.reminderOffset == r, { vm.update { it.copy(reminderOffset = r) } }, { Text(ReminderOffset.label(r)) })
                }
                val custom = t.reminderOffset !in ReminderOffset.presets && t.reminderOffset != ReminderOffset.NONE
                FilterChip(custom, { numberDialog = "reminder" }, { Text(if (custom) "${t.reminderOffset} min before" else "Custom") })
            }

            Label("Repeat")
            if (isSeriesPart) {
                Text("This is one occurrence of a repeating task. Changes here only affect this day; edit the first occurrence to change the series.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RepeatRule.entries.forEach { r ->
                        FilterChip(t.repeat == r, {
                            vm.update {
                                it.copy(repeat = r, repeatDays = if (r == RepeatRule.CUSTOM_DAYS && it.repeatDays == 0) DayMask.bit(LocalDate.ofEpochDay(it.epochDay).dayOfWeek.value) else it.repeatDays)
                            }
                        }, { Text(r.label) })
                    }
                }
                if (t.repeat == RepeatRule.CUSTOM_DAYS) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..7).forEach { d ->
                        FilterChip(DayMask.has(t.repeatDays, d), { vm.update { it.copy(repeatDays = it.repeatDays xor DayMask.bit(d)) } }, { Text(DayMask.shortName(d)) })
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Fixed appointment", style = MaterialTheme.typography.titleSmall)
                    Text("Never moved by automatic rescheduling", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(t.isFixed, { v -> vm.update { it.copy(isFixed = v) } })
            }

            if (!vm.isNew) {
                Label("Status")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(TaskState.PENDING to "Not started", TaskState.IN_PROGRESS to "In progress", TaskState.COMPLETED to "Completed", TaskState.SKIPPED to "Skipped").forEach { (st, label) ->
                        FilterChip(t.state == st, { vm.update { it.copy(state = st, startedAt = if (st == TaskState.IN_PROGRESS) (it.startedAt ?: System.currentTimeMillis()) else it.startedAt) } }, { Text(label) })
                    }
                }
            }

            Label("Colour")
            ColorRow(t.color, Defaults.taskColors, allowNone = true) { col -> vm.update { it.copy(color = col) } }
            Label("Icon")
            EmojiRow(t.icon, Defaults.emojis) { e -> vm.update { it.copy(icon = e) } }

            OutlinedTextField(
                value = t.notes, onValueChange = { v -> vm.update { it.copy(notes = v) } },
                label = { Text("Notes (optional)") }, modifier = Modifier.fillMaxWidth(), minLines = 2,
            )
            Button(
                onClick = {
                    scope.launch {
                        if (t.title.isBlank()) { titleError = true; return@launch }
                        vm.save(); Toast.makeText(ctx, "Saved", Toast.LENGTH_SHORT).show(); nav.popBackStack()
                    }
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text(if (vm.isNew) "Add task" else "Save changes") }
            Spacer(Modifier.height(32.dp))
        }
    }

    when (picker) {
        "date" -> DatePickerDialogFor(t.epochDay, { picker = null }) { d -> vm.update { it.copy(epochDay = d) }; picker = null }
        "start" -> TimePickerDialog("Start time", t.startMinute, { picker = null }) { m -> vm.update { it.copy(startMinute = m) }; picker = null }
        "end" -> TimePickerDialog("End time", t.endMinute, { picker = null }) { m ->
            var dur = m - t.startMinute
            if (dur <= 0) dur += DayTime.MINUTES_PER_DAY
            vm.update { it.copy(durationMinutes = dur) }; picker = null
        }
    }
    numberDialog?.let { which ->
        NumberDialog(
            title = if (which == "duration") "Duration (minutes)" else "Remind me … minutes before",
            initial = if (which == "duration") t.durationMinutes else maxOf(t.reminderOffset, 0),
            range = if (which == "duration") 1..1440 else 0..1440,
            onDismiss = { numberDialog = null },
        ) { n -> vm.update { if (which == "duration") it.copy(durationMinutes = n) else it.copy(reminderOffset = n) }; numberDialog = null }
    }
    if (newCategory) NewCategoryDialog(onDismiss = { newCategory = false }) { name, emoji, color ->
        scope.launch { val id = vm.addCategory(name, emoji, color); vm.update { it.copy(categoryId = id) } }
        newCategory = false
    }
    if (confirmDelete) {
        val series = t.seriesId != null || t.isMaster
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete task?") },
            text = { Text(if (series) "This task repeats. Delete only this occurrence, or the whole series (future open occurrences included)?" else "“${t.title}” will be deleted.") },
            confirmButton = {
                Row {
                    if (series && !t.isMaster) TextButton(onClick = { scope.launch { vm.delete(false); confirmDelete = false; nav.popBackStack() } }) { Text("This one") }
                    TextButton(onClick = { scope.launch { vm.delete(series); confirmDelete = false; nav.popBackStack() } }) { Text(if (series) "Whole series" else "Delete") }
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable
fun NumberDialog(title: String, initial: Int, range: IntRange, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var text by remember { mutableStateOf(initial.toString()) }
    val value = text.toIntOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                text, { text = it.filter(Char::isDigit).take(4) }, singleLine = true,
                isError = value == null || value !in range,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                supportingText = { Text("${range.first}–${range.last}") },
            )
        },
        confirmButton = { TextButton(enabled = value != null && value in range, onClick = { onConfirm(value!!) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun NewCategoryDialog(initial: CategoryEntity? = null, onDismiss: () -> Unit, onConfirm: (String, String, Int) -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var emoji by remember { mutableStateOf(initial?.emoji ?: "📌") }
    var color by remember { mutableStateOf(initial?.color ?: Defaults.taskColors.first()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New category" else "Edit category") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(24) }, label = { Text("Name") }, singleLine = true)
                EmojiRow(emoji, Defaults.emojis) { if (it.isNotEmpty()) emoji = it }
                ColorRow(color, Defaults.taskColors, allowNone = false) { it?.let { c -> color = c } }
                Text("Preview: $emoji $name", color = Color(color))
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim(), emoji, color) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
