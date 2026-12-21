package com.daypilot.data.repo

import androidx.room.withTransaction
import com.daypilot.data.db.AppDatabase
import com.daypilot.data.db.CategoryEntity
import com.daypilot.data.db.DayReviewEntity
import com.daypilot.data.db.SeriesExceptionEntity
import com.daypilot.data.db.TaskEntity
import com.daypilot.data.db.TemplateEntity
import com.daypilot.data.db.TemplateTaskEntity
import com.daypilot.domain.Defaults
import com.daypilot.domain.PlanChange
import com.daypilot.domain.Recurrence
import com.daypilot.domain.RepeatRule
import com.daypilot.domain.TaskState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * All task / category / template / review writes go through here so that every change triggers
 * [onChange] (alarm + widget refresh).
 */
class TaskRepository(private val db: AppDatabase, private val onChange: () -> Unit) {
    private val tasks = db.taskDao()
    private val categories = db.categoryDao()
    private val templates = db.templateDao()
    private val reviews = db.reviewDao()
    private val exceptions = db.seriesExceptionDao()
    private val materializeLock = Mutex()

    // ---------- reads
    fun observeDay(day: Long): Flow<List<TaskEntity>> = tasks.observeDay(day)
    fun observeRange(from: Long, to: Long): Flow<List<TaskEntity>> = tasks.observeRange(from, to)
    fun observeTask(id: Long): Flow<TaskEntity?> = tasks.observe(id)
    fun observeCounts(from: Long, to: Long) = tasks.observeCounts(from, to)
    fun search(q: String) = tasks.search(q)
    fun observeCategories(): Flow<List<CategoryEntity>> = categories.observeAll()
    fun observeTemplates() = templates.observeTemplates()
    fun observeTemplateTasks() = templates.observeTemplateTasks()
    fun observeReview(day: Long) = reviews.observe(day)
    fun observeReviews(from: Long, to: Long) = reviews.observeRange(from, to)
    suspend fun get(id: Long) = tasks.get(id)
    suspend fun getDay(day: Long) = tasks.getDay(day)
    suspend fun getRange(from: Long, to: Long) = tasks.getRange(from, to)
    suspend fun categoriesNow() = categories.all()

    // ---------- seeding
    suspend fun seedIfNeeded() {
        if (categories.count() == 0) categories.insertAll(Defaults.categories)
        if (templates.count() == 0) {
            Defaults.templates.forEach { (name, emoji, list) ->
                templates.create(TemplateEntity(name = name, emoji = emoji, builtIn = true), list)
            }
        }
    }

    // ---------- recurrence
    /** Creates occurrence rows of recurring series for every day in [from, to]. Idempotent. */
    suspend fun materialize(from: Long, to: Long): Int = materializeLock.withLock {
        var created = 0
        db.withTransaction {
            for (master in tasks.masters(to)) {
                val existing = tasks.instanceDays(master.id, from, to).toSet()
                val skipped = exceptions.days(master.id).toSet()
                val days = Recurrence.missingDays(master, from, to, existing, skipped)
                if (days.isNotEmpty()) {
                    tasks.insertAll(days.map { Recurrence.instanceFor(master, it) })
                    created += days.size
                }
            }
        }
        created
    }

    // ---------- task writes
    suspend fun save(task: TaskEntity): Long {
        val now = System.currentTimeMillis()
        val id = if (task.id == 0L) tasks.insert(task.copy(createdAt = now, updatedAt = now))
        else { tasks.update(task.copy(updatedAt = now)); task.id }
        onChange()
        return id
    }

    /** Deletes [task]. For a series, [wholeSeries] also removes the master and future open occurrences. Returns what to restore on undo. */
    suspend fun delete(task: TaskEntity, wholeSeries: Boolean = false, today: Long): List<TaskEntity> {
        val removed = ArrayList<TaskEntity>()
        db.withTransaction {
            val masterId = task.seriesId ?: if (task.isMaster) task.id else null
            if (wholeSeries && masterId != null) {
                tasks.get(masterId)?.let { removed += it; tasks.delete(it.id) }
                val future = tasks.getRange(today, today + 3650).filter { it.seriesId == masterId && it.state == TaskState.PENDING }
                removed += future
                tasks.deletePendingInstancesFrom(masterId, today)
                if (task.id != masterId && task !in removed) { removed += task; tasks.delete(task.id) }
            } else {
                task.seriesId?.let { exceptions.insert(SeriesExceptionEntity(it, task.epochDay)) }
                removed += task
                tasks.delete(task.id)
            }
        }
        onChange()
        return removed
    }

    suspend fun restore(removed: List<TaskEntity>) {
        db.withTransaction { removed.forEach { runCatching { tasks.insert(it) } } }
        onChange()
    }

    suspend fun setState(id: Long, state: TaskState) {
        val t = tasks.get(id) ?: return
        val now = System.currentTimeMillis()
        tasks.update(
            t.copy(
                state = state,
                startedAt = if (state == TaskState.IN_PROGRESS) (t.startedAt ?: now) else t.startedAt,
                completedAt = if (state == TaskState.COMPLETED) now else null,
                updatedAt = now,
            )
        )
        onChange()
    }

    suspend fun addFocusMinutes(id: Long, minutes: Int) {
        val t = tasks.get(id) ?: return
        tasks.update(t.copy(focusMinutes = t.focusMinutes + minutes, startedAt = t.startedAt ?: System.currentTimeMillis()))
        onChange()
    }

    /** Same-day move of the start time; keeps state. */
    suspend fun moveTime(id: Long, newStart: Int, startNow: Boolean = false) {
        val t = tasks.get(id) ?: return
        val now = System.currentTimeMillis()
        tasks.update(
            t.copy(
                startMinute = newStart,
                state = if (startNow) TaskState.IN_PROGRESS else if (t.state == TaskState.IN_PROGRESS) t.state else TaskState.PENDING,
                startedAt = if (startNow) now else t.startedAt,
                updatedAt = now,
            )
        )
        onChange()
    }

    /** Moves a task to another day: the original stays as "Rescheduled" history, a fresh copy is created. */
    suspend fun moveToDay(id: Long, day: Long, startMinute: Int? = null): Long? {
        val t = tasks.get(id) ?: return null
        if (t.epochDay == day) { moveTime(id, startMinute ?: t.startMinute); return id }
        var newId = 0L
        db.withTransaction {
            tasks.update(t.copy(state = TaskState.RESCHEDULED, updatedAt = System.currentTimeMillis()))
            newId = tasks.insert(copyFor(t, day, startMinute ?: t.startMinute))
        }
        onChange()
        return newId
    }

    private fun copyFor(t: TaskEntity, day: Long, start: Int) = t.copy(
        id = 0, epochDay = day, startMinute = start, state = TaskState.PENDING, seriesId = null,
        repeat = RepeatRule.NONE, repeatDays = 0, startedAt = null, completedAt = null, focusMinutes = 0,
        createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis(),
    )

    /** Applies a confirmed automatic re-plan. */
    suspend fun applyPlan(changes: List<PlanChange>, tomorrow: Long) {
        db.withTransaction {
            for (c in changes) {
                val t = tasks.get(c.task.id) ?: continue
                if (c.newStart == null) {
                    tasks.update(t.copy(state = TaskState.RESCHEDULED, updatedAt = System.currentTimeMillis()))
                    tasks.insert(copyFor(t, tomorrow, t.startMinute))
                } else tasks.update(t.copy(startMinute = c.newStart, updatedAt = System.currentTimeMillis()))
            }
        }
        onChange()
    }

    /** Copies every task of [from] onto [to] as fresh open tasks. */
    suspend fun copyDay(from: Long, to: Long): Int {
        val src = tasks.getDay(from).filter { it.state != TaskState.RESCHEDULED }
        if (src.isEmpty()) return 0
        tasks.insertAll(src.map { copyFor(it, to, it.startMinute) })
        onChange()
        return src.size
    }

    /** Moves unfinished tasks (open or missed) of [from] to [to]. */
    suspend fun carryForward(from: Long, to: Long, ids: Set<Long>? = null): Int {
        val open = tasks.getDay(from).filter { it.isOpen && (ids == null || it.id in ids) }
        if (open.isEmpty()) return 0
        db.withTransaction {
            open.forEach {
                tasks.update(it.copy(state = TaskState.RESCHEDULED, updatedAt = System.currentTimeMillis()))
                tasks.insert(copyFor(it, to, it.startMinute))
            }
        }
        onChange()
        return open.size
    }

    /**
     * Reorders a day's tasks: the time slots (sorted start times) stay where they were and are
     * handed out in the new order, so dragging task C above task A gives C A's old start time.
     */
    suspend fun reorder(day: Long, orderedIds: List<Long>) {
        val dayTasks = tasks.getDay(day).associateBy { it.id }
        val ordered = orderedIds.mapNotNull { dayTasks[it] }
        val slots = ordered.map { it.startMinute }.sorted()
        tasks.updateAll(ordered.mapIndexed { i, t -> t.copy(startMinute = slots[i], updatedAt = System.currentTimeMillis()) })
        onChange()
    }

    // ---------- templates
    suspend fun applyTemplate(templateId: Long, day: Long, defaultReminder: Int): Int {
        val list = templates.tasksFor(templateId)
        val cats = categories.all()
        tasks.insertAll(list.map { tt ->
            TaskEntity(
                title = tt.title, epochDay = day, startMinute = tt.startMinute, durationMinutes = tt.durationMinutes,
                priority = tt.priority, isFixed = tt.isFixed, icon = tt.icon, reminderOffset = defaultReminder,
                categoryId = cats.firstOrNull { it.name.equals(tt.categoryName, true) }?.id,
            )
        })
        onChange()
        return list.size
    }

    suspend fun saveDayAsTemplate(day: Long, name: String, emoji: String = "🗂️"): Long {
        val cats = categories.all().associateBy { it.id }
        val list = tasks.getDay(day).filter { it.state != TaskState.RESCHEDULED }.map {
            TemplateTaskEntity(
                templateId = 0, title = it.title, startMinute = it.startMinute, durationMinutes = it.durationMinutes,
                priority = it.priority, categoryName = it.categoryId?.let { c -> cats[c]?.name }, isFixed = it.isFixed, icon = it.icon,
            )
        }
        return templates.create(TemplateEntity(name = name, emoji = emoji), list)
    }

    suspend fun deleteTemplate(id: Long) = templates.delete(id)
    suspend fun deleteTemplateTask(id: Long) = templates.deleteTask(id)

    // ---------- categories
    suspend fun saveCategory(c: CategoryEntity) { categories.upsert(c); onChange() }
    suspend fun deleteCategory(c: CategoryEntity) {
        db.withTransaction { tasks.clearCategory(c.id); categories.delete(c) }
        onChange()
    }

    // ---------- reviews
    suspend fun saveReview(r: DayReviewEntity) = reviews.upsert(r)
    suspend fun review(day: Long) = reviews.get(day)
}
