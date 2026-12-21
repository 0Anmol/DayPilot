package com.daypilot.data.repo

import com.daypilot.data.db.AlarmEntity
import com.daypilot.data.db.AppDatabase
import com.daypilot.data.db.FocusSessionEntity
import com.daypilot.data.db.HabitEntity
import com.daypilot.data.db.HabitLogEntity
import com.daypilot.data.db.ImportantDateEntity
import com.daypilot.scheduling.AlarmScheduler
import kotlinx.coroutines.flow.Flow

class AlarmRepository(private val db: AppDatabase, private val scheduler: AlarmScheduler) {
    private val dao = db.alarmDao()
    fun observeAll(): Flow<List<AlarmEntity>> = dao.observeAll()
    suspend fun all() = dao.all()
    suspend fun get(id: Long) = dao.get(id)

    suspend fun save(alarm: AlarmEntity): Long {
        val id = dao.upsert(alarm.copy(snoozedUntil = null)).let { if (alarm.id != 0L) alarm.id else it }
        scheduler.schedule(alarm.copy(id = id, snoozedUntil = null))
        return id
    }

    suspend fun setEnabled(alarm: AlarmEntity, enabled: Boolean) = save(alarm.copy(enabled = enabled))

    suspend fun delete(id: Long) {
        scheduler.cancel(id)
        dao.delete(id)
    }

    suspend fun snooze(id: Long, minutes: Int) {
        val a = dao.get(id) ?: return
        val until = System.currentTimeMillis() + minutes * 60_000L
        val snoozed = a.copy(snoozedUntil = until)
        dao.upsert(snoozed)
        scheduler.schedule(snoozed)
    }

    /** Called after an alarm was dismissed: one-off alarms switch off, repeating ones move to their next day. */
    suspend fun onDismissed(id: Long) {
        val a = dao.get(id) ?: return
        val next = a.copy(snoozedUntil = null, enabled = a.enabled && a.daysMask != 0)
        dao.upsert(next)
        scheduler.schedule(next)
    }

    suspend fun rescheduleAll() = dao.all().forEach { scheduler.schedule(it) }
}

class HabitRepository(private val db: AppDatabase, private val onChange: () -> Unit) {
    private val dao = db.habitDao()
    fun observeActive(): Flow<List<HabitEntity>> = dao.observeActive()
    fun observeLogs(from: Long, to: Long): Flow<List<HabitLogEntity>> = dao.observeLogs(from, to)
    fun observeLogsFor(id: Long) = dao.observeLogsFor(id)
    suspend fun get(id: Long) = dao.get(id)
    suspend fun isDone(id: Long, day: Long) = dao.isDone(id, day) > 0

    suspend fun save(h: HabitEntity): Long {
        val id = dao.upsert(h).let { if (h.id != 0L) h.id else it }
        onChange()
        return id
    }

    suspend fun delete(id: Long) {
        dao.deleteLogs(id); dao.delete(id); onChange()
    }

    suspend fun setDone(habitId: Long, day: Long, done: Boolean) {
        if (done) dao.insertLog(HabitLogEntity(habitId, day)) else dao.deleteLog(habitId, day)
        onChange()
    }

    suspend fun toggle(habitId: Long, day: Long) = setDone(habitId, day, !isDone(habitId, day))
}

class FocusRepository(private val db: AppDatabase) {
    private val dao = db.focusDao()
    fun observeRange(from: Long, to: Long): Flow<List<FocusSessionEntity>> = dao.observeRange(from, to)
    suspend fun log(s: FocusSessionEntity) = dao.insert(s)
}

class ImportantDateRepository(private val db: AppDatabase, private val onChange: () -> Unit) {
    private val dao = db.importantDateDao()
    fun observeAll() = dao.observeAll()
    suspend fun get(id: Long) = dao.get(id)
    suspend fun save(d: ImportantDateEntity) { dao.upsert(d); onChange() }
    suspend fun delete(id: Long) { dao.delete(id); onChange() }
}
