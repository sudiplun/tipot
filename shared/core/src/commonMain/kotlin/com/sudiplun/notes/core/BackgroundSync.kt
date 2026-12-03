package com.sudiplun.notes.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Schedules sync work while the app is not in the foreground.
 *
 * Implementations:
 *  - Android: WorkManager periodic work (15 minutes, network + battery
 *    constraints), matching the Flutter `workmanager` registration;
 *  - Linux desktop: [PeriodicBackgroundSync] over a coroutine scope.
 */
interface BackgroundSync {
    /** Idempotent: repeatedly enabling keeps a single scheduled job. */
    suspend fun enable()

    /** Cancels the scheduled work. [enable] can arm it again. */
    suspend fun disable()
}

/**
 * Desktop periodic trigger, the KMP equivalent of Dart's
 * `SyncUtils.startAutoSync` / `workmanager` loop.
 *
 * A failing trigger must not kill the loop; the next interval still runs.
 */
class PeriodicBackgroundSync(
    private val scope: CoroutineScope,
    private val intervalMillis: Long,
    private val trigger: suspend () -> Unit,
) : BackgroundSync {

    private val mutex = Mutex()
    private var job: Job? = null

    override suspend fun enable() {
        mutex.withLock {
            if (job?.isActive == true) return
            job = scope.launch {
                while (isActive) {
                    delay(intervalMillis)
                    runCatching { trigger() }
                }
            }
        }
    }

    override suspend fun disable() = mutex.withLock {
        job?.cancel()
        job = null
    }

    companion object {
        /** Flutter's WorkManager registration and desktop auto-sync interval. */
        const val DEFAULT_INTERVAL_MILLIS = 15 * 60 * 1_000L
    }
}
