package com.daypilot

import android.app.Application
import android.content.Context
import com.daypilot.data.BackupManager
import com.daypilot.data.db.AppDatabase
import com.daypilot.data.prefs.SettingsRepository
import com.daypilot.data.repo.AlarmRepository
import com.daypilot.data.repo.FocusRepository
import com.daypilot.data.repo.HabitRepository
import com.daypilot.data.repo.ImportantDateRepository
import com.daypilot.data.repo.TaskRepository
import com.daypilot.domain.DayTime
import com.daypilot.scheduling.AlarmScheduler
import com.daypilot.scheduling.FocusEngine
import com.daypilot.scheduling.MaintenanceWorker
import com.daypilot.scheduling.Notifier
import com.daypilot.scheduling.ReminderScheduler
import com.daypilot.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

class DayPilotApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.notifier.createChannels()
        container.start()
    }
}

val Context.container: AppContainer get() = (applicationContext as DayPilotApp).container

/** Manual dependency container — no DI framework needed for an app this size. */
class AppContainer(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db: AppDatabase by lazy { AppDatabase.build(app) }
    val settings = SettingsRepository(app)
    val notifier = Notifier(app)
    val alarmScheduler = AlarmScheduler(app)
    val reminderScheduler by lazy { ReminderScheduler(app, db, settings) }

    val tasks by lazy { TaskRepository(db, ::requestRefresh) }
    val alarms by lazy { AlarmRepository(db, alarmScheduler) }
    val habits by lazy { HabitRepository(db, ::requestRefresh) }
    val focusRepo by lazy { FocusRepository(db) }
    val dates by lazy { ImportantDateRepository(db, ::requestRefresh) }
    val focus by lazy { FocusEngine(app, notifier, tasks, focusRepo) }
    val backup by lazy { BackupManager(app, db, settings) }

    private val refreshSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    @OptIn(FlowPreview::class)
    fun start() {
        scope.launch {
            runCatching {
                tasks.seedIfNeeded()
                alarms.rescheduleAll()
                refreshNow()
            }
        }
        scope.launch { refreshSignal.debounce(400).collect { runCatching { refreshNow() } } }
        MaintenanceWorker.enqueue(app)
    }

    /** Debounced: re-arms reminders and refreshes widgets after data changes. */
    fun requestRefresh() { refreshSignal.tryEmit(Unit) }

    suspend fun refreshNow() {
        val today = DayTime.today()
        tasks.materialize(today - 1, today + 7)
        reminderScheduler.rescheduleAll()
        WidgetUpdater.updateAll(app)
    }
}
