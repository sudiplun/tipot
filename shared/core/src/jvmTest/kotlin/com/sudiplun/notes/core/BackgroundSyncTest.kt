package com.sudiplun.notes.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class BackgroundSyncTest {
    private var runs = 0
    private val interval = PeriodicBackgroundSync.DEFAULT_INTERVAL_MILLIS

    @Test
    fun triggersEveryInterval() = runTest {
        val sync = PeriodicBackgroundSync(backgroundScope, interval) { runs++ }
        sync.enable()

        advanceTimeBy(interval - 1)
        runCurrent()
        assertEquals(0, runs)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(1, runs)

        advanceTimeBy(interval)
        runCurrent()
        assertEquals(2, runs)
    }

    @Test
    fun enableIsIdempotent() = runTest {
        val sync = PeriodicBackgroundSync(backgroundScope, interval) { runs++ }
        sync.enable()
        sync.enable()

        advanceTimeBy(interval)
        runCurrent()
        assertEquals(1, runs, "a second enable must not start a second loop")
    }

    @Test
    fun disableStopsTheLoopAndEnableRearmsIt() = runTest {
        val sync = PeriodicBackgroundSync(backgroundScope, interval) { runs++ }
        sync.enable()
        sync.disable()

        advanceTimeBy(interval * 2)
        runCurrent()
        assertEquals(0, runs)

        sync.enable()
        advanceTimeBy(interval)
        runCurrent()
        assertEquals(1, runs)
    }

    @Test
    fun aFailingRunDoesNotKillTheLoop() = runTest {
        var attempts = 0
        val sync =
            PeriodicBackgroundSync(backgroundScope, interval) {
                attempts++
                if (attempts == 1) error("offline")
            }
        sync.enable()

        advanceTimeBy(interval)
        runCurrent()
        assertEquals(1, attempts)

        advanceTimeBy(interval)
        runCurrent()
        assertEquals(2, attempts)
        Unit
    }
}
