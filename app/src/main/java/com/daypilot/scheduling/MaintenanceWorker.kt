package com.daypilot.scheduling

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.daypilot.container
import java.util.concurrent.TimeUnit

/**
 * Deferrable safety net (WorkManager, ~every 12h, battery-friendly): re-materialises recurring tasks,
 * re-arms reminders and wake alarms in case the system dropped any (e.g. after a force-stop the user
 * later reversed by opening the app). Primary timing never depends on this worker.
 */
class MaintenanceWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext.container
        c.alarms.rescheduleAll()
        c.refreshNow()
        return Result.success()
    }

    companion object {
        fun enqueue(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<MaintenanceWorker>(12, TimeUnit.HOURS).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("maintenance", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
