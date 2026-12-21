package com.daypilot

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.daypilot.data.db.AppDatabase
import com.daypilot.data.db.TaskEntity
import com.daypilot.data.repo.TaskRepository
import com.daypilot.domain.RepeatRule
import com.daypilot.domain.TaskState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: TaskRepository
    private var changes = 0
    private val day = 20_000L

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = TaskRepository(db) { changes++ }
        runBlocking { repo.seedIfNeeded() }
    }

    @After fun tearDown() = db.close()

    private fun task(title: String, start: Int, dur: Int = 60, d: Long = day) = TaskEntity(title = title, epochDay = d, startMinute = start, durationMinutes = dur)

    @Test fun seedsDefaultCategoriesAndTemplates() = runBlocking {
        assertEquals(11, repo.categoriesNow().size)
        assertTrue(repo.observeTemplates().first().map { it.name }.containsAll(listOf("College Day", "Office Day", "Study Day", "Interview Preparation Day", "Weekend")))
    }

    @Test fun saveEditDeleteAndUndo() = runBlocking {
        val id = repo.save(task("DSA", 480))
        repo.save(repo.get(id)!!.copy(title = "DSA practice", startMinute = 500))
        assertEquals("DSA practice", repo.get(id)!!.title)
        val removed = repo.delete(repo.get(id)!!, today = day)
        assertTrue(repo.getDay(day).isEmpty())
        repo.restore(removed)
        assertEquals(500, repo.get(id)!!.startMinute)
        assertTrue(changes >= 4)
    }

    @Test fun recurringSeriesMaterialisesAndRespectsDeletedOccurrences() = runBlocking {
        val masterId = repo.save(task("Gym", 360).copy(repeat = RepeatRule.DAILY))
        assertEquals(6, repo.materialize(day, day + 6))
        assertEquals(0, repo.materialize(day, day + 6)) // idempotent
        val occurrence = repo.getDay(day + 2).single()
        assertEquals(masterId, occurrence.seriesId)
        repo.delete(occurrence, wholeSeries = false, today = day)
        repo.materialize(day, day + 6)
        assertTrue("deleted occurrence must not come back", repo.getDay(day + 2).isEmpty())
        repo.delete(repo.getDay(day + 3).single(), wholeSeries = true, today = day)
        assertTrue(repo.getRange(day, day + 6).isEmpty())
        assertEquals(0, repo.materialize(day, day + 30))
    }

    @Test fun carryForwardMovesOnlyUnfinished() = runBlocking {
        val a = repo.save(task("Done", 480)); repo.setState(a, TaskState.COMPLETED)
        val b = repo.save(task("Open", 600))
        assertEquals(1, repo.carryForward(day, day + 1))
        assertEquals(TaskState.RESCHEDULED, repo.get(b)!!.state)
        val moved = repo.getDay(day + 1).single()
        assertEquals("Open", moved.title); assertEquals(TaskState.PENDING, moved.state)
    }

    @Test fun copyDayAndTemplates() = runBlocking {
        repo.save(task("A", 480)); repo.save(task("B", 600))
        assertEquals(2, repo.copyDay(day, day + 1))
        val tid = repo.saveDayAsTemplate(day, "My day")
        assertEquals(2, repo.applyTemplate(tid, day + 5, 10))
        assertEquals(listOf("A", "B"), repo.getDay(day + 5).map { it.title })
        val office = repo.observeTemplates().first().first { it.name == "Office Day" }
        assertTrue(repo.applyTemplate(office.id, day + 6, 10) > 0)
        assertTrue(repo.getDay(day + 6).all { it.categoryId != null })
    }

    @Test fun reorderSwapsTimeSlots() = runBlocking {
        val a = repo.save(task("A", 480, 30)); val b = repo.save(task("B", 540, 60)); val c = repo.save(task("C", 660, 30))
        repo.reorder(day, listOf(c, a, b))
        assertEquals(480, repo.get(c)!!.startMinute); assertEquals(540, repo.get(a)!!.startMinute); assertEquals(660, repo.get(b)!!.startMinute)
    }

    @Test fun moveToDayKeepsHistory() = runBlocking {
        val id = repo.save(task("Read", 1200))
        val newId = repo.moveToDay(id, day + 1)!!
        assertEquals(TaskState.RESCHEDULED, repo.get(id)!!.state)
        assertEquals(day + 1, repo.get(newId)!!.epochDay)
    }
}

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test fun schemaVersion1IsValidAndOpens() {
        helper.createDatabase("migration-test", 1).use { db ->
            db.execSQL("INSERT INTO tasks (title, description, epochDay, startMinute, durationMinutes, priority, reminderOffset, repeat, repeatDays, state, notes, icon, isFixed, focusMinutes, createdAt, updatedAt) VALUES ('x','',1,480,60,'HIGH',10,'NONE',0,'PENDING','','',0,0,0,0)")
        }
        // Opening with Room validates the schema against the entities.
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, "migration-test").build()
        runBlocking { assertEquals("x", db.taskDao().getDay(1).single().title) }
        db.close()
    }
}
