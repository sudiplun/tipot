package com.sudiplun.notes.sync

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RealtimeSyncTest {
    private val listener = FakeListener()
    private val prefs = FakePreferences()
    private var changes = 0
    private var userId: String? = "user-1"

    @BeforeTest
    fun setUp() {
        prefs.values[SyncPreferenceKeys.DEVICE_ID] = "device-a"
    }

    private fun CoroutineScope.coordinator() =
        RealtimeSyncCoordinator(
            listener = listener,
            preferences = prefs,
            scope = this,
            currentUserId = { userId },
            onRemoteChange = { changes++ },
            fallbackMillis = 60_000,
            initialRetryMillis = 5_000,
            maxRetryMillis = 60_000,
        )

    @Test
    fun subscribesToSyncEventsForTheSignedInUser() = runTest {
        backgroundScope.coordinator().ensureStarted()

        assertEquals(listOf("user-1"), listener.subscriptions)
    }

    @Test
    fun foreignDeviceEventRequestsSyncAndOwnEventDoesNot() = runTest {
        val sync = backgroundScope.coordinator()
        sync.ensureStarted()

        listener.emit("device-b")
        assertEquals(1, changes)

        listener.emit("device-a")
        assertEquals(1, changes)
    }

    @Test
    fun fallbackPollsEverySixtySeconds() = runTest {
        val sync = backgroundScope.coordinator()
        sync.ensureStarted()

        advanceTimeBy(59_000)
        runCurrent()
        assertEquals(0, changes, "no fallback before the first minute")

        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, changes)

        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(2, changes)
    }

    @Test
    fun errorRetriesWithDoublingDelays() = runTest {
        val sync = backgroundScope.coordinator()
        sync.ensureStarted()

        listener.emitStatus(RealtimeStatus.Error)
        runCurrent()
        assertTrue(listener.unsubscribes >= 1, "broken channel is dropped")

        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(2, listener.subscriptions.size, "retry after 5 s")

        listener.emitStatus(RealtimeStatus.Error)
        runCurrent()
        advanceTimeBy(9_999)
        runCurrent()
        assertEquals(2, listener.subscriptions.size, "second retry waits 10 s")

        advanceTimeBy(1)
        runCurrent()
        assertEquals(3, listener.subscriptions.size)
    }

    @Test
    fun subscribedStatusResetsTheBackoff() = runTest {
        val sync = backgroundScope.coordinator()
        sync.ensureStarted()

        listener.emitStatus(RealtimeStatus.Error)
        runCurrent()
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(2, listener.subscriptions.size)

        listener.emitStatus(RealtimeStatus.Subscribed)
        listener.emitStatus(RealtimeStatus.Error)
        runCurrent()

        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(3, listener.subscriptions.size, "back to the 5 s delay")
    }

    @Test
    fun failedSubscribeSchedulesARetry() = runTest {
        listener.failNext = true
        val sync = backgroundScope.coordinator()
        sync.ensureStarted()

        assertEquals(1, listener.subscriptions.size)

        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(2, listener.subscriptions.size)
    }

    @Test
    fun missingUserDoesNothing() = runTest {
        userId = null
        val sync = backgroundScope.coordinator()
        sync.ensureStarted()

        advanceTimeBy(120_000)
        runCurrent()

        assertTrue(listener.subscriptions.isEmpty())
        assertEquals(0, changes)
    }

    @Test
    fun ensureStartedIsIdempotent() = runTest {
        val sync = backgroundScope.coordinator()
        sync.ensureStarted()
        sync.ensureStarted()

        assertEquals(1, listener.subscriptions.size)
    }

    @Test
    fun stopCancelsTheFallbackAndTheRetry() = runTest {
        val sync = backgroundScope.coordinator()
        sync.ensureStarted()

        listener.emitStatus(RealtimeStatus.Error)
        runCurrent()
        sync.stop()

        advanceTimeBy(120_000)
        runCurrent()

        assertEquals(0, changes)
        assertEquals(1, listener.subscriptions.size)
    }

    @Test
    fun stopThenEnsureStartedSubscribesAgain() = runTest {
        val sync = backgroundScope.coordinator()
        sync.ensureStarted()
        sync.stop()
        sync.ensureStarted()

        assertEquals(listOf("user-1", "user-1"), listener.subscriptions)
    }

    private class FakeListener : RealtimeListener {
        val subscriptions = mutableListOf<String>()
        var unsubscribes = 0
        var failNext = false
        private var onInsert: (suspend (String?) -> Unit)? = null
        private var onStatus: ((RealtimeStatus) -> Unit)? = null

        override suspend fun subscribe(
            userId: String,
            onInsert: suspend (deviceId: String?) -> Unit,
            onStatus: (RealtimeStatus) -> Unit,
        ) {
            subscriptions += userId
            if (failNext) {
                failNext = false
                throw IllegalStateException("subscribe failed")
            }
            this.onInsert = onInsert
            this.onStatus = onStatus
        }

        override suspend fun unsubscribe() {
            unsubscribes++
            onInsert = null
            onStatus = null
        }

        suspend fun emit(deviceId: String?) {
            onInsert?.invoke(deviceId)
        }

        fun emitStatus(status: RealtimeStatus) {
            onStatus?.invoke(status)
        }
    }

    private class FakePreferences : SyncPreferences {
        val values = mutableMapOf<String, String>()

        override suspend fun get(key: String): String? = values[key]

        override suspend fun put(key: String, value: String) {
            values[key] = value
        }

        override suspend fun delete(key: String) {
            values.remove(key)
        }
    }
}
