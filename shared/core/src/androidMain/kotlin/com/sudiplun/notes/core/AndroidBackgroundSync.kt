package com.sudiplun.notes.core

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Android [BackgroundSync] over WorkManager.
 *
 * Mirrors the Flutter registration: unique periodic work every 15 minutes,
 * requiring a network and a non-low battery, linear 15-minute backoff, keep
 * the existing schedule. The worker calls [BackgroundSyncTrigger], which the
 * app must set to `{ syncEngine.triggerSync() }` at startup.
 */
class AndroidBackgroundSync(context: Context) : BackgroundSync {

    private val workManager = WorkManager.getInstance(context.applicationContext)

    override suspend fun enable() {
        workManager.enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request(),
        )
    }

    override suspend fun disable() {
        workManager.cancelUniqueWork(WORK_NAME)
    }

    private fun request() = PeriodicWorkRequestBuilder<SyncWorker>(
        INTERVAL_MINUTES,
        TimeUnit.MINUTES,
    )
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build(),
        )
        .setBackoffCriteria(BackoffPolicy.LINEAR, INTERVAL_MINUTES, TimeUnit.MINUTES)
        .build()

    private companion object {
        const val WORK_NAME = "dataSync"
        const val INTERVAL_MINUTES = 15L
    }
}

/**
 * The app's background sync entry point. Set [handler] once at startup; until
 * then (or when the process was restarted without initialization) the worker
 * succeeds without doing anything.
 */
object BackgroundSyncTrigger {
    @Volatile
    var handler: (suspend () -> Unit)? = null
}

/** WorkManager worker for the periodic `dataSync` job. */
class SyncWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val handler = BackgroundSyncTrigger.handler ?: return Result.success()
        return runCatching { handler() }
            .fold(onSuccess = { Result.success() }, onFailure = { Result.retry() })
    }
}
