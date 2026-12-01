package com.fittrack.notifications

import android.content.Context
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fittrack.FitTrackApp
import com.fittrack.data.prefs.AppSettings
import java.util.concurrent.TimeUnit

/**
 * Background jobs on WorkManager (spec §14.3): an hourly Health Connect sync and a daily automatic backup.
 * Android decides the exact timing; both are skipped quietly when their feature is off.
 */
object BackgroundWork {
    private const val HEALTH = "health-sync"
    private const val BACKUP = "auto-backup"

    fun schedule(context: Context, s: AppSettings) {
        val wm = WorkManager.getInstance(context)
        if (s.healthConnectEnabled) {
            wm.enqueueUniquePeriodicWork(HEALTH, ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<HealthSyncWorker>(1, TimeUnit.HOURS).build())
        } else {
            wm.cancelUniqueWork(HEALTH)
        }
        if (s.autoBackupUri != null) {
            val req = PeriodicWorkRequestBuilder<AutoBackupWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build()
            wm.enqueueUniquePeriodicWork(BACKUP, ExistingPeriodicWorkPolicy.KEEP, req)
        } else {
            wm.cancelUniqueWork(BACKUP)
        }
    }

    fun backupNow(context: Context) {
        WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<AutoBackupWorker>().build())
    }
}

class HealthSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as FitTrackApp).container
        if (!c.settings.get().healthConnectEnabled) return Result.success()
        // Without background permission Health Connect refuses the read; that's fine, the app syncs on open instead.
        runCatching { c.health.sync(3) }
        return Result.success()
    }
}

class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as FitTrackApp).container
        val uri = c.settings.get().autoBackupUri ?: return Result.success()
        return try {
            c.backup.exportJson(Uri.parse(uri))
            c.settings.update { it.copy(autoBackupLastMs = System.currentTimeMillis(), autoBackupError = null) }
            Result.success()
        } catch (e: Exception) {
            c.settings.update { it.copy(autoBackupError = e.message ?: e.javaClass.simpleName) }
            if (runAttemptCount < 2) Result.retry() else Result.success()
        }
    }
}
