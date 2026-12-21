package com.daypilot.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [
        TaskEntity::class, CategoryEntity::class, SeriesExceptionEntity::class, AlarmEntity::class,
        HabitEntity::class, HabitLogEntity::class, TemplateEntity::class, TemplateTaskEntity::class,
        DayReviewEntity::class, FocusSessionEntity::class, ImportantDateEntity::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun seriesExceptionDao(): SeriesExceptionDao
    abstract fun categoryDao(): CategoryDao
    abstract fun alarmDao(): AlarmDao
    abstract fun habitDao(): HabitDao
    abstract fun templateDao(): TemplateDao
    abstract fun reviewDao(): ReviewDao
    abstract fun focusDao(): FocusDao
    abstract fun importantDateDao(): ImportantDateDao

    companion object {
        const val VERSION = 1
        const val NAME = "daypilot.db"

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .addMigrations(*Migrations.ALL)
                .build()
    }
}

/**
 * Schema migrations. Version 1 is the first released schema (exported to app/schemas/1.json).
 * Every future schema change must bump [AppDatabase.VERSION] and add a Migration here — destructive
 * fallback is intentionally NOT enabled, because this database holds the user's only copy of their data.
 *
 * Example for the next change:
 * val MIGRATION_1_2 = object : Migration(1, 2) {
 *     override fun migrate(db: SupportSQLiteDatabase) {
 *         db.execSQL("ALTER TABLE tasks ADD COLUMN location TEXT NOT NULL DEFAULT ''")
 *     }
 * }
 */
object Migrations {
    val ALL: Array<Migration> = arrayOf()
}
