package com.daypilot.ui.onboarding

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.daypilot.container
import com.daypilot.data.db.AlarmEntity
import com.daypilot.data.prefs.ThemeMode
import com.daypilot.domain.DayMask
import com.daypilot.domain.DayTime
import com.daypilot.domain.Defaults
import com.daypilot.scheduling.SystemStatus
import com.daypilot.ui.common.DPCard
import com.daypilot.ui.common.TimePickerDialog
import com.daypilot.ui.theme.LocalSettings
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

private const val STEPS = 8

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val use24h = LocalSettings.current.use24h

    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    var wake by rememberSaveable { mutableIntStateOf(6 * 60) }
    var sleep by rememberSaveable { mutableIntStateOf(23 * 60) }
    var planning by rememberSaveable { mutableIntStateOf(21 * 60) }
    var goals by rememberSaveable { mutableStateOf(setOf<String>()) }
    var customGoal by rememberSaveable { mutableStateOf("") }
    var categories by rememberSaveable { mutableStateOf(Defaults.categories.map { it.name }.toSet()) }
    var alarmsOn by rememberSaveable { mutableStateOf(true) }
    var remindersOn by rememberSaveable { mutableStateOf(true) }
    var theme by rememberSaveable { mutableStateOf(ThemeMode.SYSTEM) }
    var picker by remember { mutableStateOf<String?>(null) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // Runs in the app scope: marking onboarding done removes this screen, which would cancel a
    // screen-scoped coroutine half-way (losing the wake alarm / category choices).
    fun finish() = c.scope.launch {
        val allGoals = (goals + customGoal.split(",").map { it.trim() }.filter { it.isNotEmpty() }).joinToString(", ")
        c.tasks.seedIfNeeded()
        c.tasks.categoriesNow().forEach { cat ->
            val hidden = cat.isDefault && cat.name !in categories && cat.name != "Other"
            if (hidden != cat.hidden) c.tasks.saveCategory(cat.copy(hidden = hidden))
        }
        if (alarmsOn && c.alarms.all().isEmpty()) {
            c.alarms.save(AlarmEntity(hour = wake / 60, minute = wake % 60, label = "Wake up", daysMask = DayMask.ALL))
        }
        c.settings.update {
            it.copy(
                name = name.trim(), wakeMinute = wake, sleepMinute = sleep, planningMinute = planning,
                planningEnabled = remindersOn, reviewEnabled = remindersOn, reviewMinute = (planning - 30).coerceAtLeast(0),
                goals = allGoals, theme = theme, firstScheduleHint = true,
            )
        }
        withContext(Dispatchers.Main) { onDone() } // queue "open tomorrow's planner" before the main UI appears
        c.settings.update { it.copy(onboarded = true) }
        c.refreshNow() // reminders are only scheduled once onboarding is complete
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(24.dp)) {
        LinearProgressIndicator(progress = { (step + 1f) / STEPS }, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Step ${step + 1} of $STEPS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            if (step < STEPS - 1) TextButton(onClick = { step++ }) { Text("Skip") }
        }
        AnimatedContent(
            targetState = step, modifier = Modifier.weight(1f),
            transitionSpec = { (slideInHorizontally { it / 4 } + fadeIn()) togetherWith fadeOut() }, label = "step",
        ) { s ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (s) {
                    0 -> {
                        Text("✈️", fontSize = 56.sp)
                        Text("Welcome to DayPilot", style = MaterialTheme.typography.headlineLarge)
                        Text("Plan tomorrow tonight. Wake up to a clear schedule. Everything stays on your phone.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(
                            value = name, onValueChange = { name = it.take(40) }, label = { Text("What is your name?") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                        )
                    }
                    1 -> TimeStep("🌅", "What time do you usually wake up?", "This sets your morning alarm and when your day starts.", wake, use24h,
                        listOf(300, 330, 360, 390, 420, 450, 480), { wake = it }) { picker = "wake" }
                    2 -> TimeStep("🌙", "What time do you usually sleep?", "We never schedule tasks past your bedtime.", sleep, use24h,
                        listOf(1290, 1320, 1350, 1380, 1410, 0, 30), { sleep = it }) { picker = "sleep" }
                    3 -> TimeStep("📝", "When would you like to plan tomorrow?", "You'll get a gentle reminder: \"Let's plan your tomorrow.\"", planning, use24h,
                        listOf(1140, 1200, 1230, 1260, 1290, 1320), { planning = it }) { picker = "planning" }
                    4 -> {
                        Text("🎯", fontSize = 48.sp)
                        Text("What are your main productivity goals?", style = MaterialTheme.typography.headlineSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Defaults.goalSuggestions.forEach { g ->
                                FilterChip(selected = g in goals, onClick = { goals = if (g in goals) goals - g else goals + g }, label = { Text(g) })
                            }
                        }
                        OutlinedTextField(customGoal, { customGoal = it }, label = { Text("Other goals (comma separated)") }, modifier = Modifier.fillMaxWidth())
                    }
                    5 -> {
                        Text("🗂️", fontSize = 48.sp)
                        Text("Which task categories do you use?", style = MaterialTheme.typography.headlineSmall)
                        Text("You can add your own categories later.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Defaults.categories.forEach { cat ->
                                FilterChip(
                                    selected = cat.name in categories,
                                    onClick = { categories = if (cat.name in categories) categories - cat.name else categories + cat.name },
                                    label = { Text("${cat.emoji} ${cat.name}") },
                                )
                            }
                        }
                    }
                    6 -> {
                        Text("⏰", fontSize = 48.sp)
                        Text("Enable alarms and reminders?", style = MaterialTheme.typography.headlineSmall)
                        DPCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Morning alarm", style = MaterialTheme.typography.titleSmall)
                                    Text("Every day at ${DayTime.formatMinute(wake, use24h)}, then your schedule.", style = MaterialTheme.typography.bodySmall)
                                }
                                Switch(alarmsOn, { alarmsOn = it })
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Planning & night review reminders", style = MaterialTheme.typography.titleSmall)
                                    Text("Plan at ${DayTime.formatMinute(planning, use24h)}, review just before.", style = MaterialTheme.typography.bodySmall)
                                }
                                Switch(remindersOn, { remindersOn = it })
                            }
                        }
                        if (Build.VERSION.SDK_INT >= 33) {
                            OutlinedButton(onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Allow notifications")
                            }
                        }
                        if (!c.alarmScheduler.canScheduleExact()) {
                            OutlinedButton(onClick = { SystemStatus.exactAlarmSettings(ctx)?.let { ctx.startActivity(it) } }, modifier = Modifier.fillMaxWidth()) {
                                Text("Allow exact alarms")
                            }
                        }
                        Text(
                            "Alarms keep working when the app is closed and after a restart. If you force-stop the app, Android cancels its alarms until you open it again.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    7 -> {
                        Text("🎨", fontSize = 48.sp)
                        Text("Which theme do you prefer?", style = MaterialTheme.typography.headlineSmall)
                        ThemeMode.entries.forEach { m ->
                            Row(Modifier.fillMaxWidth().clickable { theme = m }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(theme == m, { theme = m })
                                Text(m.label, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step > 0) OutlinedButton(onClick = { step-- }, modifier = Modifier.height(52.dp)) { Text("Back") }
            Button(
                onClick = { if (step < STEPS - 1) step++ else finish() },
                modifier = Modifier.weight(1f).height(52.dp),
            ) { Text(if (step < STEPS - 1) "Continue" else "Create my first schedule", fontWeight = FontWeight.SemiBold) }
        }
    }

    picker?.let { which ->
        TimePickerDialog(
            title = "Choose time",
            initialMinute = when (which) { "wake" -> wake; "sleep" -> sleep; else -> planning },
            onDismiss = { picker = null },
            onConfirm = { m ->
                when (which) { "wake" -> wake = m; "sleep" -> sleep = m; else -> planning = m }
                picker = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeStep(emoji: String, title: String, subtitle: String, value: Int, use24h: Boolean, presets: List<Int>, onPick: (Int) -> Unit, onCustom: () -> Unit) {
    Text(emoji, fontSize = 48.sp)
    Text(title, style = MaterialTheme.typography.headlineSmall)
    Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
    DPCard(onClick = onCustom, modifier = Modifier.fillMaxWidth()) {
        Text(DayTime.formatMinute(value, use24h), style = MaterialTheme.typography.displayMedium, color = MaterialTheme.colorScheme.primary)
        Text("Tap to choose another time", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.forEach { p -> FilterChip(selected = p == value, onClick = { onPick(p) }, label = { Text(DayTime.formatMinute(p, use24h)) }) }
    }
}
