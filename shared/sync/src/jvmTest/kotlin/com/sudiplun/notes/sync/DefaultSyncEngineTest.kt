package com.sudiplun.notes.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.database.ChangeQueue
import com.sudiplun.notes.database.NoteSafeDatabase
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DefaultSyncEngineTest {
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var queue: ChangeQueue
    private lateinit var prefs: FakePreferences
    private lateinit var steps: FakeSteps
    private var now = 1_000L

    @BeforeTest
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        NoteSafeDatabase.Schema.create(driver)
        queue = ChangeQueue(NoteSafeDatabase(driver))
        prefs = FakePreferences()
        steps = FakeSteps()
    }

    @AfterTest fun tearDown() = driver.close()

    private fun CoroutineScope.engine(
        hasKey: Boolean = true,
        removed: Boolean = false,
        realtime: RealtimeSync? = null,
    ) =
        DefaultSyncEngine(
            steps = steps,
            changes = queue,
            preferences = prefs,
            hasMasterKey = { hasKey },
            deviceRemoved = { removed },
            realtime = realtime,
            scope = this,
            nowMillis = { now },
            debounceMillis = 1_000,
            heartbeatMillis = 60_000,
        )

    @Test
    fun runsPushThenFetchAndClearsHeartbeat() = runTest {
        val engine = backgroundScope.engine()

        engine.triggerSync()

        assertEquals(listOf("push", "fetch"), steps.calls)
        assertEquals(now, engine.status.value.lastSyncedAt)
        assertFalse(engine.status.value.running)
        assertNull(prefs.values[SyncPreferenceKeys.SYNC_RUNNING_AT])
    }

    @Test
    fun missingMasterKeySkipsCycle() = runTest {
        val engine = backgroundScope.engine(hasKey = false)
        engine.triggerSync()
        assertTrue(steps.calls.isEmpty())
        assertFalse(engine.status.value.running)
    }

    @Test
    fun removedDeviceSkipsCycle() = runTest {
        val engine = backgroundScope.engine(removed = true)
        engine.triggerSync()
        assertTrue(steps.calls.isEmpty())
    }

    @Test
    fun fullItemBatchRunsAnotherCycle() = runTest {
        steps.pushResults = ArrayDeque(listOf(PushResult(100, true), PushResult(3, false)))
        val engine = backgroundScope.engine()

        engine.triggerSync()

        assertEquals(listOf("push", "fetch", "push", "fetch"), steps.calls)
        assertFalse(engine.status.value.running)
    }

    @Test
    fun requestDuringCycleIsFoldedIntoSameRun() = runTest {
        lateinit var engine: DefaultSyncEngine
        steps.onPush = {
            steps.onPush = null
            engine.triggerSync()
        }
        engine = backgroundScope.engine()

        engine.triggerSync()

        assertEquals(2, steps.calls.count { it == "push" })
    }

    @Test
    fun failureIsReportedAndGuardIsReleased() = runTest {
        steps.fail = RemoteSyncException(400, "Plan expired")
        val events = mutableListOf<SyncEvent>()
        val engine = backgroundScope.engine()
        backgroundScope.launchCollect(engine, events)
        runCurrent()

        engine.triggerSync()
        runCurrent()

        assertEquals("Plan expired", engine.status.value.error)
        assertFalse(engine.status.value.offline)
        assertTrue(events.any { it is SyncEvent.Failed && it.reason == "Plan expired" })
        assertNull(prefs.values[SyncPreferenceKeys.SYNC_RUNNING_AT])

        steps.fail = null
        engine.triggerSync()
        assertEquals(2, steps.calls.count { it == "push" })
    }

    @Test
    fun connectionFailuresReportOfflineWithoutTheRawMessage() = runTest {
        steps.networkFailure = java.io.IOException("Unable to resolve host example.supabase.co")
        val engine = backgroundScope.engine()

        engine.triggerSync()

        assertTrue(engine.status.value.offline)
        assertNull(engine.status.value.error)

        steps.networkFailure = null
        engine.triggerSync()
        assertFalse(engine.status.value.offline)
        assertEquals(now, engine.status.value.lastSyncedAt)
    }

    @Test
    fun scheduleSyncDebouncesBursts() = runTest {
        val engine = backgroundScope.engine()
        engine.scheduleSync()
        advanceTimeBy(500)
        engine.scheduleSync()

        runCurrent()
        assertTrue(steps.calls.isEmpty(), "still inside the debounce window")

        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(listOf("push", "fetch"), steps.calls)
    }

    @Test
    fun realtimeIsArmedOnStartAndEveryCycleAndStoppedWithTheEngine() = runTest {
        val realtime = FakeRealtime()
        val engine = backgroundScope.engine(realtime = realtime)

        engine.start(SyncConfig("https://example.supabase.co", "key"))
        assertEquals(1, realtime.started)

        engine.triggerSync()
        assertEquals(2, realtime.started)

        engine.stop()
        assertEquals(1, realtime.stopped)
    }

    private class FakeRealtime : RealtimeSync {
        var started = 0
        var stopped = 0

        override suspend fun ensureStarted() {
            started++
        }

        override suspend fun stop() {
            stopped++
        }
    }

    private fun CoroutineScope.launchCollect(
        engine: DefaultSyncEngine,
        sink: MutableList<SyncEvent>,
    ) {
        launch { engine.events.collect { sink += it } }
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

    private class FakeSteps : MapSyncSteps {
        val calls = mutableListOf<String>()
        var pushResults = ArrayDeque(listOf(PushResult(1, false)))
        var fail: RemoteSyncException? = null
        var networkFailure: Throwable? = null
        var onPush: (suspend () -> Unit)? = null

        override suspend fun push(): PushResult {
            calls += "push"
            fail?.let { throw it }
            networkFailure?.let { throw it }
            onPush?.invoke()
            return pushResults.removeFirstOrNull() ?: PushResult(0, false)
        }

        override suspend fun fetch(): FetchResult {
            calls += "fetch"
            fail?.let { throw it }
            networkFailure?.let { throw it }
            return FetchResult(1, 0)
        }
    }
}
