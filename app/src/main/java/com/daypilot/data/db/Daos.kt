package com.daypilot.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class DayCount(val epochDay: Long, val total: Int, val done: Int)

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks WHERE epochDay = :day ORDER BY startMinute, id")
    fun observeDay(day: Long): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE epochDay BETWEEN :from AND :to ORDER BY epochDay, startMinute, id")
    fun observeRange(from: Long, to: Long): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE epochDay = :day ORDER BY startMinute, id")
    suspend fun getDay(day: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE epochDay BETWEEN :from AND :to ORDER BY epochDay, startMinute, id")
    suspend fun getRange(from: Long, to: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun get(id: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE id = :id")
    fun observe(id: Long): Flow<TaskEntity?>

    @Query("SELECT * FROM tasks ORDER BY epochDay, startMinute")
    suspend fun all(): List<TaskEntity>

    @Insert
    suspend fun insert(task: TaskEntity): Long

    @Insert
    suspend fun insertAll(tasks: List<TaskEntity>): List<Long>

    @Update
    suspend fun update(task: TaskEntity)

    @Update
    suspend fun updateAll(tasks: List<TaskEntity>)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM tasks WHERE repeat != 'NONE' AND seriesId IS NULL AND epochDay <= :to")
    suspend fun masters(to: Long): List<TaskEntity>

    @Query("SELECT epochDay FROM tasks WHERE seriesId = :seriesId AND epochDay BETWEEN :from AND :to")
    suspend fun instanceDays(seriesId: Long, from: Long, to: Long): List<Long>

    @Query("DELETE FROM tasks WHERE seriesId = :seriesId AND epochDay >= :fromDay AND state = 'PENDING'")
    suspend fun deletePendingInstancesFrom(seriesId: Long, fromDay: Long)

    @Query(
        """SELECT * FROM tasks WHERE (title LIKE '%' || :q || '%' OR description LIKE '%' || :q || '%'
           OR notes LIKE '%' || :q || '%') ORDER BY epochDay DESC, startMinute LIMIT 300"""
    )
    fun search(q: String): Flow<List<TaskEntity>>

    @Query(
        """SELECT epochDay, COUNT(*) AS total, SUM(CASE WHEN state = 'COMPLETED' THEN 1 ELSE 0 END) AS done
           FROM tasks WHERE epochDay BETWEEN :from AND :to AND state != 'RESCHEDULED' GROUP BY epochDay"""
    )
    fun observeCounts(from: Long, to: Long): Flow<List<DayCount>>

    @Query("UPDATE tasks SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun clearCategory(categoryId: Long)

    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}

@Dao
interface SeriesExceptionDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(e: SeriesExceptionEntity)

    @Query("SELECT epochDay FROM series_exceptions WHERE seriesId = :seriesId")
    suspend fun days(seriesId: Long): List<Long>

    @Query("SELECT * FROM series_exceptions")
    suspend fun all(): List<SeriesExceptionEntity>

    @Query("DELETE FROM series_exceptions")
    suspend fun deleteAll()
}

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder, id")
    fun observeAll(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder, id")
    suspend fun all(): List<CategoryEntity>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Upsert
    suspend fun upsert(c: CategoryEntity): Long

    @Insert
    suspend fun insertAll(c: List<CategoryEntity>)

    @Delete
    suspend fun delete(c: CategoryEntity)

    @Query("DELETE FROM categories")
    suspend fun deleteAll()
}

@Dao
interface AlarmDao {
    @Query("SELECT * FROM alarms ORDER BY hour, minute")
    fun observeAll(): Flow<List<AlarmEntity>>

    @Query("SELECT * FROM alarms ORDER BY hour, minute")
    suspend fun all(): List<AlarmEntity>

    @Query("SELECT * FROM alarms WHERE id = :id")
    suspend fun get(id: Long): AlarmEntity?

    @Upsert
    suspend fun upsert(a: AlarmEntity): Long

    @Query("DELETE FROM alarms WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM alarms")
    suspend fun deleteAll()
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits WHERE archived = 0 ORDER BY sortOrder, id")
    fun observeActive(): Flow<List<HabitEntity>>

    @Query("SELECT * FROM habits ORDER BY sortOrder, id")
    suspend fun all(): List<HabitEntity>

    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun get(id: Long): HabitEntity?

    @Upsert
    suspend fun upsert(h: HabitEntity): Long

    @Query("DELETE FROM habits WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM habit_logs WHERE habitId = :id")
    suspend fun deleteLogs(id: Long)

    @Query("SELECT * FROM habit_logs WHERE epochDay BETWEEN :from AND :to")
    fun observeLogs(from: Long, to: Long): Flow<List<HabitLogEntity>>

    @Query("SELECT * FROM habit_logs WHERE habitId = :habitId ORDER BY epochDay")
    fun observeLogsFor(habitId: Long): Flow<List<HabitLogEntity>>

    @Query("SELECT * FROM habit_logs")
    suspend fun allLogs(): List<HabitLogEntity>

    @Query("SELECT COUNT(*) FROM habit_logs WHERE habitId = :habitId AND epochDay = :day")
    suspend fun isDone(habitId: Long, day: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLog(log: HabitLogEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLogs(logs: List<HabitLogEntity>)

    @Query("DELETE FROM habit_logs WHERE habitId = :habitId AND epochDay = :day")
    suspend fun deleteLog(habitId: Long, day: Long)

    @Query("DELETE FROM habits")
    suspend fun deleteAll()

    @Query("DELETE FROM habit_logs")
    suspend fun deleteAllLogs()
}

data class TemplateWithTasks(val template: TemplateEntity, val tasks: List<TemplateTaskEntity>)

@Dao
interface TemplateDao {
    @Query("SELECT * FROM templates ORDER BY builtIn DESC, name")
    fun observeTemplates(): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM template_tasks ORDER BY startMinute")
    fun observeTemplateTasks(): Flow<List<TemplateTaskEntity>>

    @Query("SELECT * FROM templates")
    suspend fun all(): List<TemplateEntity>

    @Query("SELECT * FROM template_tasks")
    suspend fun allTasks(): List<TemplateTaskEntity>

    @Query("SELECT COUNT(*) FROM templates")
    suspend fun count(): Int

    @Query("SELECT * FROM template_tasks WHERE templateId = :id ORDER BY startMinute")
    suspend fun tasksFor(id: Long): List<TemplateTaskEntity>

    @Insert
    suspend fun insert(t: TemplateEntity): Long

    @Insert
    suspend fun insertTasks(t: List<TemplateTaskEntity>)

    @Query("DELETE FROM template_tasks WHERE id = :id")
    suspend fun deleteTask(id: Long)

    @Transaction
    suspend fun create(t: TemplateEntity, tasks: List<TemplateTaskEntity>): Long {
        val id = insert(t)
        insertTasks(tasks.map { it.copy(id = 0, templateId = id) })
        return id
    }

    @Query("DELETE FROM templates WHERE id = :id")
    suspend fun deleteTemplateRow(id: Long)

    @Query("DELETE FROM template_tasks WHERE templateId = :id")
    suspend fun deleteTasksOf(id: Long)

    @Transaction
    suspend fun delete(id: Long) {
        deleteTasksOf(id); deleteTemplateRow(id)
    }

    @Query("DELETE FROM templates")
    suspend fun deleteAll()

    @Query("DELETE FROM template_tasks")
    suspend fun deleteAllTasks()
}

@Dao
interface ReviewDao {
    @Query("SELECT * FROM day_reviews WHERE epochDay = :day")
    fun observe(day: Long): Flow<DayReviewEntity?>

    @Query("SELECT * FROM day_reviews WHERE epochDay BETWEEN :from AND :to ORDER BY epochDay")
    fun observeRange(from: Long, to: Long): Flow<List<DayReviewEntity>>

    @Query("SELECT * FROM day_reviews WHERE epochDay = :day")
    suspend fun get(day: Long): DayReviewEntity?

    @Query("SELECT * FROM day_reviews")
    suspend fun all(): List<DayReviewEntity>

    @Upsert
    suspend fun upsert(r: DayReviewEntity)

    @Query("DELETE FROM day_reviews")
    suspend fun deleteAll()
}

@Dao
interface FocusDao {
    @Insert
    suspend fun insert(s: FocusSessionEntity): Long

    @Insert
    suspend fun insertAll(s: List<FocusSessionEntity>)

    @Query("SELECT * FROM focus_sessions WHERE epochDay BETWEEN :from AND :to ORDER BY startedAt")
    fun observeRange(from: Long, to: Long): Flow<List<FocusSessionEntity>>

    @Query("SELECT * FROM focus_sessions")
    suspend fun all(): List<FocusSessionEntity>

    @Query("DELETE FROM focus_sessions")
    suspend fun deleteAll()
}

@Dao
interface ImportantDateDao {
    @Query("SELECT * FROM important_dates ORDER BY month, day")
    fun observeAll(): Flow<List<ImportantDateEntity>>

    @Query("SELECT * FROM important_dates")
    suspend fun all(): List<ImportantDateEntity>

    @Query("SELECT * FROM important_dates WHERE id = :id")
    suspend fun get(id: Long): ImportantDateEntity?

    @Upsert
    suspend fun upsert(d: ImportantDateEntity): Long

    @Query("DELETE FROM important_dates WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM important_dates")
    suspend fun deleteAll()
}
