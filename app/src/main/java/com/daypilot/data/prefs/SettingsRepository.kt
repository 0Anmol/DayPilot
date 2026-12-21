package com.daypilot.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) { SYSTEM("System default"), LIGHT("Light"), DARK("Dark"), AMOLED("AMOLED black") }

/** Notification types the user can mute individually. */
enum class NotifType(val label: String) {
    TASK_REMINDER("Upcoming task reminders"),
    TASK_START("Task start"),
    TASK_END("Task end / incomplete task"),
    PLANNING("Evening planning reminder"),
    REVIEW("Daily performance summary"),
    HABIT("Habit reminders"),
    IMPORTANT_DATE("Birthdays & important dates"),
}

data class UserSettings(
    val onboarded: Boolean = false,
    val name: String = "",
    val wakeMinute: Int = 6 * 60,
    val sleepMinute: Int = 23 * 60,
    val planningEnabled: Boolean = true,
    val planningMinute: Int = 21 * 60,
    val reviewEnabled: Boolean = true,
    val reviewMinute: Int = 22 * 60,
    val goals: String = "",
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val accent: Int = 0,
    val use24h: Boolean = false,
    val defaultReminder: Int = 10,
    val defaultDuration: Int = 60,
    val muted: Set<NotifType> = emptySet(),
    val quietEnabled: Boolean = false,
    val quietStart: Int = 23 * 60,
    val quietEnd: Int = 6 * 60,
    val pomodoroWork: Int = 25,
    val shortBreak: Int = 5,
    val longBreak: Int = 15,
    val sessionsBeforeLong: Int = 4,
    val autoStartBreaks: Boolean = false,
    val focusSilence: Boolean = false,
    val focusGoalMinutes: Int = 240,
    val dailyTaskGoal: Int = 80,
    val biometricLock: Boolean = false,
    /** Set when a morning alarm is dismissed; the app shows the morning dashboard once for this day. */
    val pendingMorningDay: Long = -1,
    val firstScheduleHint: Boolean = false,
) {
    val displayName: String get() = name.ifBlank { "there" }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object K {
        val onboarded = booleanPreferencesKey("onboarded")
        val name = stringPreferencesKey("name")
        val wake = intPreferencesKey("wake")
        val sleep = intPreferencesKey("sleep")
        val planningEnabled = booleanPreferencesKey("planning_enabled")
        val planning = intPreferencesKey("planning")
        val reviewEnabled = booleanPreferencesKey("review_enabled")
        val review = intPreferencesKey("review")
        val goals = stringPreferencesKey("goals")
        val theme = stringPreferencesKey("theme")
        val accent = intPreferencesKey("accent")
        val use24h = booleanPreferencesKey("use24h")
        val defaultReminder = intPreferencesKey("default_reminder")
        val defaultDuration = intPreferencesKey("default_duration")
        val muted = stringSetPreferencesKey("muted")
        val quietEnabled = booleanPreferencesKey("quiet_enabled")
        val quietStart = intPreferencesKey("quiet_start")
        val quietEnd = intPreferencesKey("quiet_end")
        val pomodoroWork = intPreferencesKey("pomo_work")
        val shortBreak = intPreferencesKey("pomo_short")
        val longBreak = intPreferencesKey("pomo_long")
        val sessionsBeforeLong = intPreferencesKey("pomo_sessions")
        val autoStartBreaks = booleanPreferencesKey("auto_breaks")
        val focusSilence = booleanPreferencesKey("focus_silence")
        val focusGoal = intPreferencesKey("focus_goal")
        val dailyTaskGoal = intPreferencesKey("daily_task_goal")
        val biometric = booleanPreferencesKey("biometric")
        val pendingMorning = longPreferencesKey("pending_morning")
        val firstScheduleHint = booleanPreferencesKey("first_schedule_hint")
    }

    val flow: Flow<UserSettings> = context.dataStore.data.map { toSettings(it) }

    suspend fun current(): UserSettings = flow.first()

    /** Writes every field of [s]. Callers use `update { it.copy(...) }`. */
    suspend fun update(transform: (UserSettings) -> UserSettings) {
        context.dataStore.edit { p ->
            val cur = toSettings(p)
            val s = transform(cur)
            p[K.onboarded] = s.onboarded
            p[K.name] = s.name
            p[K.wake] = s.wakeMinute
            p[K.sleep] = s.sleepMinute
            p[K.planningEnabled] = s.planningEnabled
            p[K.planning] = s.planningMinute
            p[K.reviewEnabled] = s.reviewEnabled
            p[K.review] = s.reviewMinute
            p[K.goals] = s.goals
            p[K.theme] = s.theme.name
            p[K.accent] = s.accent
            p[K.use24h] = s.use24h
            p[K.defaultReminder] = s.defaultReminder
            p[K.defaultDuration] = s.defaultDuration
            p[K.muted] = s.muted.map { it.name }.toSet()
            p[K.quietEnabled] = s.quietEnabled
            p[K.quietStart] = s.quietStart
            p[K.quietEnd] = s.quietEnd
            p[K.pomodoroWork] = s.pomodoroWork
            p[K.shortBreak] = s.shortBreak
            p[K.longBreak] = s.longBreak
            p[K.sessionsBeforeLong] = s.sessionsBeforeLong
            p[K.autoStartBreaks] = s.autoStartBreaks
            p[K.focusSilence] = s.focusSilence
            p[K.focusGoal] = s.focusGoalMinutes
            p[K.dailyTaskGoal] = s.dailyTaskGoal
            p[K.biometric] = s.biometricLock
            p[K.pendingMorning] = s.pendingMorningDay
            p[K.firstScheduleHint] = s.firstScheduleHint
        }
    }

    private fun toSettings(p: Preferences): UserSettings {
        val d = UserSettings()
        return d.copy(
            onboarded = p[K.onboarded] ?: d.onboarded,
            name = p[K.name] ?: d.name,
            wakeMinute = p[K.wake] ?: d.wakeMinute,
            sleepMinute = p[K.sleep] ?: d.sleepMinute,
            planningEnabled = p[K.planningEnabled] ?: d.planningEnabled,
            planningMinute = p[K.planning] ?: d.planningMinute,
            reviewEnabled = p[K.reviewEnabled] ?: d.reviewEnabled,
            reviewMinute = p[K.review] ?: d.reviewMinute,
            goals = p[K.goals] ?: d.goals,
            theme = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.theme,
            accent = p[K.accent] ?: d.accent,
            use24h = p[K.use24h] ?: d.use24h,
            defaultReminder = p[K.defaultReminder] ?: d.defaultReminder,
            defaultDuration = p[K.defaultDuration] ?: d.defaultDuration,
            muted = p[K.muted]?.mapNotNull { runCatching { NotifType.valueOf(it) }.getOrNull() }?.toSet() ?: d.muted,
            quietEnabled = p[K.quietEnabled] ?: d.quietEnabled,
            quietStart = p[K.quietStart] ?: d.quietStart,
            quietEnd = p[K.quietEnd] ?: d.quietEnd,
            pomodoroWork = p[K.pomodoroWork] ?: d.pomodoroWork,
            shortBreak = p[K.shortBreak] ?: d.shortBreak,
            longBreak = p[K.longBreak] ?: d.longBreak,
            sessionsBeforeLong = p[K.sessionsBeforeLong] ?: d.sessionsBeforeLong,
            autoStartBreaks = p[K.autoStartBreaks] ?: d.autoStartBreaks,
            focusSilence = p[K.focusSilence] ?: d.focusSilence,
            focusGoalMinutes = p[K.focusGoal] ?: d.focusGoalMinutes,
            dailyTaskGoal = p[K.dailyTaskGoal] ?: d.dailyTaskGoal,
            biometricLock = p[K.biometric] ?: d.biometricLock,
            pendingMorningDay = p[K.pendingMorning] ?: d.pendingMorningDay,
            firstScheduleHint = p[K.firstScheduleHint] ?: d.firstScheduleHint,
        )
    }
}
