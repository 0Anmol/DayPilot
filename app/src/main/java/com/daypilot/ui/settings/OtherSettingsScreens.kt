package com.daypilot.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import com.daypilot.container
import com.daypilot.data.db.CategoryEntity
import com.daypilot.data.db.ImportantDateEntity
import com.daypilot.domain.DayTime
import com.daypilot.scheduling.StatusItem
import com.daypilot.scheduling.SystemStatus
import com.daypilot.ui.DPScaffold
import com.daypilot.ui.common.ConfirmDialog
import com.daypilot.ui.common.DPCard
import com.daypilot.ui.common.DatePickerDialogFor
import com.daypilot.ui.common.EmptyState
import com.daypilot.ui.editor.NewCategoryDialog
import com.daypilot.ui.theme.DP
import com.daypilot.ui.theme.LocalSettings
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun StatusScreen(nav: NavController) {
    val ctx = LocalContext.current
    val c = ctx.container
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var items by remember { mutableStateOf<List<StatusItem>>(emptyList()) }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { items = SystemStatus.check(ctx) }
    // Re-check every time the user comes back from a system settings page.
    LaunchedEffect(Unit) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { items = SystemStatus.check(ctx); c.alarms.rescheduleAll(); c.refreshNow() } }
    val allOk = items.filter { it.required }.all { it.ok }

    DPScaffold("System status", onBack = { nav.popBackStack() }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                DPCard(Modifier.fillMaxWidth(), container = (if (allOk) DP.Success else DP.Warning).copy(alpha = 0.15f)) {
                    Text(if (allOk) "Alarms and reminders are set up correctly ✓" else "Some settings need attention", style = MaterialTheme.typography.titleMedium)
                }
            }
            items(items, key = { it.title }) { item ->
                DPCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (item.ok) Icons.Outlined.CheckCircle else if (item.required) Icons.Outlined.ErrorOutline else Icons.Outlined.Info, null,
                            tint = if (item.ok) DP.Success else if (item.required) DP.Danger else DP.Warning,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(item.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    }
                    Text(item.detail, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                    if (!item.ok && item.fix != null) FilledTonalButton(onClick = {
                        if (item.title == "Notifications" && Build.VERSION.SDK_INT >= 33 && !c.notifier.permissionGranted()) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else runCatching { ctx.startActivity(item.fix) }
                    }, modifier = Modifier.padding(top = 8.dp)) { Text(item.fixLabel) }
                }
            }
            item {
                DPCard(Modifier.fillMaxWidth()) {
                    Text("Honest Android limitations", style = MaterialTheme.typography.titleMedium)
                    val notes = listOf(
                        "Force stop: if you force-stop DayPilot (or a “cleaner” app does), Android cancels all its alarms and blocks them until you open the app again. Opening DayPilot restores everything.",
                        "After a restart, alarms are restored when you unlock the phone for the first time (your data is encrypted until then).",
                        "Some manufacturers (Xiaomi/MIUI, Oppo/ColorOS, Vivo, Realme, OnePlus, Huawei, Samsung “sleeping apps”) add their own battery killers. Set DayPilot to “No restrictions/Unrestricted” and allow Autostart if your phone has it.",
                        "When the phone is idle (Doze), Android limits how often an app may fire exact reminders (about once every 9 minutes). Wake-up alarms are not affected.",
                        "On Android 14+, full-screen alarms over the lock screen need the “full-screen notifications” permission; without it the alarm still rings as a heads-up notification.",
                        "If notifications are blocked, reminders cannot be shown at all. Alarms still ring, but you'll only see controls when you open the app.",
                    )
                    notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
                }
            }
            item {
                OutlinedButton(onClick = { c.alarmScheduler.scheduleTest(0, 5) }, modifier = Modifier.fillMaxWidth()) { Text("Ring a test alarm in 5 seconds") }
            }
        }
    }
}

@Composable
fun CategoriesScreen(nav: NavController) {
    val c = LocalContext.current.container
    val cats by remember { c.tasks.observeCategories() }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<CategoryEntity?>(null) }
    DPScaffold("Categories", onBack = { nav.popBackStack() }, fab = { FloatingActionButton(onClick = { creating = true }) { Icon(Icons.Outlined.Add, "New category") } }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(cats, key = { it.id }) { cat ->
                DPCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(cat.emoji, style = MaterialTheme.typography.titleLarge)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(cat.name, style = MaterialTheme.typography.titleSmall, color = Color(cat.color))
                            Text((if (cat.productive) "Counts as productive" else "Not productive time") + if (cat.hidden) " · hidden" else "", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { scope.launch { c.tasks.saveCategory(cat.copy(hidden = !cat.hidden)) } }) {
                            Icon(if (cat.hidden) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (cat.hidden) "Show category" else "Hide category")
                        }
                        IconButton(onClick = { editing = cat }) { Icon(Icons.Outlined.Edit, "Edit") }
                        if (!cat.isDefault) IconButton(onClick = { deleting = cat }) { Icon(Icons.Outlined.Delete, "Delete") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Productive time", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Switch(cat.productive, { v -> scope.launch { c.tasks.saveCategory(cat.copy(productive = v)) } })
                    }
                }
            }
        }
    }
    if (creating) NewCategoryDialog(onDismiss = { creating = false }) { n, e, col ->
        scope.launch { c.tasks.saveCategory(CategoryEntity(name = n, emoji = e, color = col, sortOrder = cats.size)) }; creating = false
    }
    editing?.let { cat -> NewCategoryDialog(cat, { editing = null }) { n, e, col -> scope.launch { c.tasks.saveCategory(cat.copy(name = n, emoji = e, color = col)) }; editing = null } }
    deleting?.let { cat -> ConfirmDialog("Delete “${cat.name}”?", "Tasks in this category become uncategorised.", "Delete", { deleting = null }) { scope.launch { c.tasks.deleteCategory(cat) } } }
}

@Composable
fun TemplatesScreen(nav: NavController) {
    val c = LocalContext.current.container
    val s = LocalSettings.current
    val templates by remember { c.tasks.observeTemplates() }.collectAsStateWithLifecycle(emptyList())
    val tasks by remember { c.tasks.observeTemplateTasks() }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var applying by remember { mutableStateOf<Long?>(null) }
    var deleting by remember { mutableStateOf<Long?>(null) }
    var expanded by remember { mutableStateOf<Long?>(null) }
    DPScaffold("Schedule templates", onBack = { nav.popBackStack() }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Create your own: plan a day in the Planner, then use ⋮ → “Save day as template”.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            items(templates, key = { it.id }) { t ->
                val list = tasks.filter { it.templateId == t.id }
                DPCard(Modifier.fillMaxWidth(), onClick = { expanded = if (expanded == t.id) null else t.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(t.emoji, style = MaterialTheme.typography.titleLarge)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(t.name, style = MaterialTheme.typography.titleSmall)
                            Text("${list.size} tasks · ${DayTime.formatDuration(list.sumOf { it.durationMinutes })}" + if (t.builtIn) " · built-in" else "", style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { deleting = t.id }) { Icon(Icons.Outlined.Delete, "Delete template") }
                    }
                    if (expanded == t.id) {
                        list.forEach { tt ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${DayTime.formatMinute(tt.startMinute, s.use24h)}  ${tt.icon} ${tt.title}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                IconButton(onClick = { scope.launch { c.tasks.deleteTemplateTask(tt.id) } }) { Icon(Icons.Outlined.Delete, "Remove from template") }
                            }
                        }
                    }
                    Button(onClick = { applying = t.id }, modifier = Modifier.padding(top = 6.dp)) { Text("Apply to a date…") }
                }
            }
        }
    }
    applying?.let { id ->
        DatePickerDialogFor(DayTime.today() + 1, { applying = null }) { day ->
            scope.launch { c.tasks.applyTemplate(id, day, c.settings.current().defaultReminder) }
            applying = null
            nav.navigate("planner?day=$day")
        }
    }
    deleting?.let { id -> ConfirmDialog("Delete template?", "This cannot be undone.", "Delete", { deleting = null }) { scope.launch { c.tasks.deleteTemplate(id) } } }
}

@Composable
fun ImportantDatesScreen(nav: NavController) {
    val c = LocalContext.current.container
    val dates by remember { c.dates.observeAll() }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<ImportantDateEntity?>(null) }
    val today = LocalDate.now()
    DPScaffold(
        "Important dates", onBack = { nav.popBackStack() },
        fab = { FloatingActionButton(onClick = { editing = ImportantDateEntity(title = "", month = today.monthValue, day = today.dayOfMonth) }) { Icon(Icons.Outlined.Add, "Add date") } },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(16.dp, 0.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (dates.isEmpty()) item { EmptyState("🎂", "No dates yet", "Add birthdays and anniversaries to get a reminder before and on the day (9:00 AM).") }
            items(dates, key = { it.id }) { d ->
                DPCard(Modifier.fillMaxWidth(), onClick = { editing = d }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (d.kind == "Birthday") "🎂" else if (d.kind == "Anniversary") "💍" else "📅", style = MaterialTheme.typography.titleLarge)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(d.title, style = MaterialTheme.typography.titleSmall)
                            val next = runCatching { LocalDate.of(today.year, d.month, d.day).let { if (it.isBefore(today)) it.plusYears(1) else it } }.getOrNull()
                            Text(
                                "${java.time.Month.of(d.month).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())} ${d.day} · ${d.kind}" +
                                    (next?.let { " · in ${java.time.temporal.ChronoUnit.DAYS.between(today, it)} days" } ?: "") +
                                    (d.year?.let { y -> next?.let { " · turns ${it.year - y}" } } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        IconButton(onClick = { scope.launch { c.dates.delete(d.id) } }) { Icon(Icons.Outlined.Delete, "Delete") }
                    }
                }
            }
        }
    }
    editing?.let { d ->
        var title by remember(d) { mutableStateOf(d.title) }
        var kind by remember(d) { mutableStateOf(d.kind) }
        var date by remember(d) { mutableStateOf(runCatching { LocalDate.of(d.year ?: 2000, d.month, d.day) }.getOrDefault(LocalDate.of(2000, 1, 1))) }
        var hasYear by remember(d) { mutableStateOf(d.year != null) }
        var before by remember(d) { mutableIntStateOf(d.remindDaysBefore) }
        var picking by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (d.id == 0L) "Add important date" else "Edit date") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Name, e.g. Mom's birthday") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Birthday", "Anniversary", "Other").forEach { k -> FilterChip(kind == k, { kind = k }, { Text(k) }) }
                    }
                    OutlinedButton(onClick = { picking = true }) { Text(DayTime.formatDate(date.toEpochDay(), if (hasYear) "d MMMM yyyy" else "d MMMM")) }
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("I know the year", Modifier.weight(1f)); Switch(hasYear, { hasYear = it }) }
                    Text("Remind me before:", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0, 1, 3, 7).forEach { n -> FilterChip(before == n, { before = n }, { Text(if (n == 0) "On the day" else "${n}d") }) }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = title.isNotBlank(), onClick = {
                    scope.launch { c.dates.save(d.copy(title = title.trim(), kind = kind, month = date.monthValue, day = date.dayOfMonth, year = if (hasYear) date.year else null, remindDaysBefore = before)) }
                    editing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
        if (picking) DatePickerDialogFor(date.toEpochDay(), { picking = false }) { date = LocalDate.ofEpochDay(it); picking = false }
    }
}
