package com.sudiplun.notes.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface BackgroundSync {
    suspend fun enable()

    suspend fun disable()
}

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
            job =
                scope.launch {
                    while (isActive) {
                        delay(intervalMillis)
                        runCatching { trigger() }
                    }
                }
        }
    }

    override suspend fun disable() =
        mutex.withLock {
            job?.cancel()
            job = null
        }

    companion object {
        const val DEFAULT_INTERVAL_MILLIS = 15 * 60 * 1_000L
    }
}
