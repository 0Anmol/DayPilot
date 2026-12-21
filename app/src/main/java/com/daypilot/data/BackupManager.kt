package com.daypilot.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.daypilot.data.db.AlarmEntity
import com.daypilot.data.db.AppDatabase
import com.daypilot.data.db.CategoryEntity
import com.daypilot.data.db.DayReviewEntity
import com.daypilot.data.db.FocusSessionEntity
import com.daypilot.data.db.HabitEntity
import com.daypilot.data.db.HabitLogEntity
import com.daypilot.data.db.ImportantDateEntity
import com.daypilot.data.db.SeriesExceptionEntity
import com.daypilot.data.db.TaskEntity
import com.daypilot.data.db.TemplateEntity
import com.daypilot.data.db.TemplateTaskEntity
import com.daypilot.data.prefs.SettingsRepository
import com.daypilot.domain.DayTime
import com.daypilot.domain.Priority
import com.daypilot.domain.RepeatRule
import com.daypilot.domain.TaskState
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Local backup / restore as a single JSON file the user stores wherever they like (via the system
 * file picker — no storage permission needed), plus CSV export of tasks for spreadsheets.
 */
class BackupManager(private val ctx: Context, private val db: AppDatabase, private val settings: SettingsRepository) {

    companion object {
        const val FORMAT = 1

        fun taskToJson(t: TaskEntity) = JSONObject().apply {
            put("id", t.id); put("title", t.title); put("description", t.description); put("epochDay", t.epochDay)
            put("date", LocalDate.ofEpochDay(t.epochDay).toString())
            put("startMinute", t.startMinute); put("durationMinutes", t.durationMinutes); put("priority", t.priority.name)
            put("categoryId", t.categoryId ?: JSONObject.NULL); put("reminderOffset", t.reminderOffset)
            put("repeat", t.repeat.name); put("repeatDays", t.repeatDays); put("seriesId", t.seriesId ?: JSONObject.NULL)
            put("state", t.state.name); put("notes", t.notes); put("color", t.color ?: JSONObject.NULL); put("icon", t.icon)
            put("isFixed", t.isFixed); put("startedAt", t.startedAt ?: JSONObject.NULL); put("completedAt", t.completedAt ?: JSONObject.NULL)
            put("focusMinutes", t.focusMinutes); put("createdAt", t.createdAt); put("updatedAt", t.updatedAt)
        }

        private fun JSONObject.optLongOrNull(k: String): Long? = if (isNull(k) || !has(k)) null else getLong(k)
        private fun JSONObject.optIntOrNull(k: String): Int? = if (isNull(k) || !has(k)) null else getInt(k)

        fun taskFromJson(o: JSONObject) = TaskEntity(
            id = o.getLong("id"), title = o.getString("title"), description = o.optString("description"),
            epochDay = o.getLong("epochDay"), startMinute = o.getInt("startMinute"), durationMinutes = o.getInt("durationMinutes"),
            priority = Priority.valueOf(o.optString("priority", "MEDIUM")), categoryId = o.optLongOrNull("categoryId"),
            reminderOffset = o.optInt("reminderOffset", 10), repeat = RepeatRule.valueOf(o.optString("repeat", "NONE")),
            repeatDays = o.optInt("repeatDays"), seriesId = o.optLongOrNull("seriesId"),
            state = TaskState.valueOf(o.optString("state", "PENDING")), notes = o.optString("notes"),
            color = o.optIntOrNull("color"), icon = o.optString("icon"), isFixed = o.optBoolean("isFixed"),
            startedAt = o.optLongOrNull("startedAt"), completedAt = o.optLongOrNull("completedAt"),
            focusMinutes = o.optInt("focusMinutes"), createdAt = o.optLong("createdAt"), updatedAt = o.optLong("updatedAt"),
        )

        fun csvEscape(s: String): String = if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

        fun tasksToCsv(tasks: List<TaskEntity>, categories: Map<Long, String>): String = buildString {
            append("date,start,end,duration_min,title,description,category,priority,status,focus_min,notes\n")
            for (t in tasks) {
                append(listOf(
                    LocalDate.ofEpochDay(t.epochDay).toString(),
                    DayTime.formatMinute(t.startMinute, true),
                    DayTime.formatMinute(t.endMinute, true),
                    t.durationMinutes.toString(),
                    t.title, t.description,
                    t.categoryId?.let { categories[it] } ?: "",
                    t.priority.label, t.state.name.lowercase(), t.focusMinutes.toString(), t.notes,
                ).joinToString(",") { csvEscape(it) })
                append('\n')
            }
        }
    }

    suspend fun exportJson(): String {
        val root = JSONObject()
        root.put("app", "DayPilot"); root.put("format", FORMAT); root.put("schema", AppDatabase.VERSION)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("tasks", JSONArray(db.taskDao().all().map(::taskToJson)))
        root.put("categories", JSONArray(db.categoryDao().all().map {
            JSONObject().put("id", it.id).put("name", it.name).put("emoji", it.emoji).put("color", it.color)
                .put("productive", it.productive).put("isDefault", it.isDefault).put("hidden", it.hidden).put("sortOrder", it.sortOrder)
        }))
        root.put("seriesExceptions", JSONArray(db.seriesExceptionDao().all().map { JSONObject().put("seriesId", it.seriesId).put("epochDay", it.epochDay) }))
        root.put("alarms", JSONArray(db.alarmDao().all().map {
            JSONObject().put("id", it.id).put("hour", it.hour).put("minute", it.minute).put("label", it.label).put("enabled", it.enabled)
                .put("daysMask", it.daysMask).put("ringtoneUri", it.ringtoneUri ?: JSONObject.NULL).put("vibrate", it.vibrate)
                .put("gradualVolume", it.gradualVolume).put("snoozeMinutes", it.snoozeMinutes).put("morningBriefing", it.morningBriefing)
        }))
        root.put("habits", JSONArray(db.habitDao().all().map {
            JSONObject().put("id", it.id).put("name", it.name).put("emoji", it.emoji).put("color", it.color).put("targetPerWeek", it.targetPerWeek)
                .put("reminderEnabled", it.reminderEnabled).put("reminderMinute", it.reminderMinute).put("createdEpochDay", it.createdEpochDay)
                .put("archived", it.archived).put("sortOrder", it.sortOrder)
        }))
        root.put("habitLogs", JSONArray(db.habitDao().allLogs().map { JSONObject().put("habitId", it.habitId).put("epochDay", it.epochDay).put("createdAt", it.createdAt) }))
        root.put("templates", JSONArray(db.templateDao().all().map { JSONObject().put("id", it.id).put("name", it.name).put("emoji", it.emoji).put("builtIn", it.builtIn) }))
        root.put("templateTasks", JSONArray(db.templateDao().allTasks().map {
            JSONObject().put("id", it.id).put("templateId", it.templateId).put("title", it.title).put("startMinute", it.startMinute)
                .put("durationMinutes", it.durationMinutes).put("priority", it.priority.name).put("categoryName", it.categoryName ?: JSONObject.NULL)
                .put("isFixed", it.isFixed).put("icon", it.icon)
        }))
        root.put("reviews", JSONArray(db.reviewDao().all().map {
            JSONObject().put("epochDay", it.epochDay).put("mood", it.mood ?: JSONObject.NULL).put("reflection", it.reflection).put("finishedAt", it.finishedAt ?: JSONObject.NULL)
        }))
        root.put("focusSessions", JSONArray(db.focusDao().all().map {
            JSONObject().put("id", it.id).put("epochDay", it.epochDay).put("startedAt", it.startedAt).put("endedAt", it.endedAt)
                .put("minutes", it.minutes).put("taskId", it.taskId ?: JSONObject.NULL).put("kind", it.kind)
        }))
        root.put("importantDates", JSONArray(db.importantDateDao().all().map {
            JSONObject().put("id", it.id).put("title", it.title).put("kind", it.kind).put("month", it.month).put("day", it.day)
                .put("year", it.year ?: JSONObject.NULL).put("remindDaysBefore", it.remindDaysBefore)
        }))
        val s = settings.current()
        root.put("settings", JSONObject().put("name", s.name).put("wakeMinute", s.wakeMinute).put("sleepMinute", s.sleepMinute)
            .put("planningMinute", s.planningMinute).put("reviewMinute", s.reviewMinute).put("goals", s.goals))
        return root.toString(2)
    }

    private inline fun <T> JSONObject.list(key: String, map: (JSONObject) -> T): List<T> {
        val arr = optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).map { map(arr.getJSONObject(it)) }
    }

    /** Replaces all data with the backup. Validates the whole file before touching the database. */
    suspend fun importJson(text: String): Int {
        val root = JSONObject(text)
        require(root.optString("app") == "DayPilot") { "Not a DayPilot backup file" }
        require(root.optInt("format") <= FORMAT) { "Backup was made by a newer version of DayPilot" }
        fun JSONObject.lOrNull(k: String): Long? = if (!has(k) || isNull(k)) null else getLong(k)
        fun JSONObject.iOrNull(k: String): Int? = if (!has(k) || isNull(k)) null else getInt(k)
        fun JSONObject.sOrNull(k: String): String? = if (!has(k) || isNull(k)) null else getString(k)

        val tasks = root.list("tasks", ::taskFromJson)
        val cats = root.list("categories") { CategoryEntity(it.getLong("id"), it.getString("name"), it.getString("emoji"), it.getInt("color"), it.optBoolean("productive", true), it.optBoolean("isDefault"), it.optBoolean("hidden"), it.optInt("sortOrder")) }
        val exc = root.list("seriesExceptions") { SeriesExceptionEntity(it.getLong("seriesId"), it.getLong("epochDay")) }
        val alarms = root.list("alarms") { AlarmEntity(it.getLong("id"), it.getInt("hour"), it.getInt("minute"), it.optString("label"), it.optBoolean("enabled", true), it.optInt("daysMask"), it.sOrNull("ringtoneUri"), it.optBoolean("vibrate", true), it.optBoolean("gradualVolume", true), it.optInt("snoozeMinutes", 10), it.optBoolean("morningBriefing", true)) }
        val habits = root.list("habits") { HabitEntity(it.getLong("id"), it.getString("name"), it.optString("emoji", "✅"), it.optInt("color"), it.optInt("targetPerWeek", 7), it.optBoolean("reminderEnabled"), it.optInt("reminderMinute", 540), it.getLong("createdEpochDay"), it.optBoolean("archived"), it.optInt("sortOrder")) }
        val logs = root.list("habitLogs") { HabitLogEntity(it.getLong("habitId"), it.getLong("epochDay"), it.optLong("createdAt")) }
        val templates = root.list("templates") { TemplateEntity(it.getLong("id"), it.getString("name"), it.optString("emoji", "🗂️"), it.optBoolean("builtIn")) }
        val ttasks = root.list("templateTasks") { TemplateTaskEntity(it.getLong("id"), it.getLong("templateId"), it.getString("title"), it.getInt("startMinute"), it.getInt("durationMinutes"), Priority.valueOf(it.optString("priority", "MEDIUM")), it.sOrNull("categoryName"), it.optBoolean("isFixed"), it.optString("icon")) }
        val reviews = root.list("reviews") { DayReviewEntity(it.getLong("epochDay"), it.iOrNull("mood"), it.optString("reflection"), it.lOrNull("finishedAt")) }
        val sessions = root.list("focusSessions") { FocusSessionEntity(it.getLong("id"), it.getLong("epochDay"), it.getLong("startedAt"), it.getLong("endedAt"), it.getInt("minutes"), it.lOrNull("taskId"), it.optString("kind")) }
        val dates = root.list("importantDates") { ImportantDateEntity(it.getLong("id"), it.getString("title"), it.optString("kind", "Birthday"), it.getInt("month"), it.getInt("day"), it.iOrNull("year"), it.optInt("remindDaysBefore", 1)) }

        db.withTransaction {
            db.taskDao().deleteAll(); db.categoryDao().deleteAll(); db.seriesExceptionDao().deleteAll(); db.alarmDao().deleteAll()
            db.habitDao().deleteAllLogs(); db.habitDao().deleteAll(); db.templateDao().deleteAllTasks(); db.templateDao().deleteAll()
            db.reviewDao().deleteAll(); db.focusDao().deleteAll(); db.importantDateDao().deleteAll()
            if (tasks.isNotEmpty()) db.taskDao().insertAll(tasks)
            if (cats.isNotEmpty()) db.categoryDao().insertAll(cats)
            exc.forEach { db.seriesExceptionDao().insert(it) }
            alarms.forEach { db.alarmDao().upsert(it) }
            habits.forEach { db.habitDao().upsert(it) }
            if (logs.isNotEmpty()) db.habitDao().insertLogs(logs)
            templates.forEach { db.templateDao().insert(it) }
            if (ttasks.isNotEmpty()) db.templateDao().insertTasks(ttasks)
            reviews.forEach { db.reviewDao().upsert(it) }
            if (sessions.isNotEmpty()) db.focusDao().insertAll(sessions)
            dates.forEach { db.importantDateDao().upsert(it) }
        }
        root.optJSONObject("settings")?.let { o ->
            settings.update {
                it.copy(
                    name = o.optString("name", it.name), wakeMinute = o.optInt("wakeMinute", it.wakeMinute),
                    sleepMinute = o.optInt("sleepMinute", it.sleepMinute), planningMinute = o.optInt("planningMinute", it.planningMinute),
                    reviewMinute = o.optInt("reviewMinute", it.reviewMinute), goals = o.optString("goals", it.goals),
                )
            }
        }
        return tasks.size
    }

    suspend fun exportCsv(): String {
        val cats = db.categoryDao().all().associate { it.id to it.name }
        return tasksToCsv(db.taskDao().all(), cats)
    }

    fun write(uri: Uri, text: String) {
        ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    fun read(uri: Uri): String = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
}
