package com.sudiplun.notes.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.core.SecureStorage
import com.sudiplun.notes.database.JvmDriverFactory
import com.sudiplun.notes.database.NoteSafeDatabase
import com.sudiplun.notes.database.schemaVersion
import io.github.jan.supabase.createSupabaseClient
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SyncContainerTest {
    private lateinit var root: java.io.File
    private lateinit var path: String
    private lateinit var storage: FakeSecureStorage
    private var session: SyncSession? = null

    @BeforeTest
    fun setUp() {
        root = Files.createTempDirectory("notesafe-container").toFile()
        java.io.File(root, "db").mkdirs()
        path = java.io.File(root, "db/notetoself.db").absolutePath
        storage = FakeSecureStorage()
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun kotlinx.coroutines.CoroutineScope.container(
        deviceStatus: DeviceStatusApi = DeviceStatusApi { 1 },
    ) = SyncContainer(
        config = SyncConfig("https://example.supabase.co", "test-anon-key"),
        driverFactory = JvmDriverFactory(path),
        secureStorage = storage,
        mediaPaths = { JvmMediaPaths(documentsDir = root) },
        fileSystem = JvmFileSystem(),
        scope = this,
        // No plugins: an installed client would reach the network.
        createClient = { createSupabaseClient(it.supabaseUrl, it.supabaseKey) {} },
        deviceStatuses = { deviceStatus },
        sessionFactory = { _, _ ->
            object : SyncSessionProvider {
                override suspend fun current(): SyncSession? = session
            }
        },
    )

    @Test
    fun startCreatesTheSchemaOnAFreshInstall() = runTest {
        val container = backgroundScope.container()

        container.start()

        val database = assertNotNull(container.database)
        assertEquals(0, database.notesQueries.selectAllCategories().executeAsList().size)
        assertNotNull(container.ftsBackend)
        // The version marker is what stops the next start from re-creating.
        JdbcSqliteDriver("jdbc:sqlite:$path").use { driver ->
            assertEquals(NoteSafeDatabase.Schema.version, schemaVersion(driver))
        }
    }

    @Test
    fun adoptsALegacyFlutterVersionMarker() = runTest {
        // The Flutter app left its v17 file behind; same columns, other marker.
        JdbcSqliteDriver("jdbc:sqlite:$path").use { legacy ->
            NoteSafeDatabase.Schema.create(legacy).value
            legacy.execute(null, "PRAGMA user_version = 17", 0)
        }

        val container = backgroundScope.container()
        container.start()

        val database = assertNotNull(container.database)
        assertEquals(0, database.notesQueries.selectAllCategories().executeAsList().size)
        JdbcSqliteDriver("jdbc:sqlite:$path").use { reopened ->
            assertEquals(NoteSafeDatabase.Schema.version, schemaVersion(reopened))
        }
    }

    @Test
    fun startIsIdempotent() = runTest {
        val container = backgroundScope.container()

        container.start()
        val first = container.database
        container.start()

        assertSame(first, container.database)
    }

    @Test
    fun withoutASessionThereIsNoEngineAndNoCycle() = runTest {
        val container = backgroundScope.container()

        container.syncOnce()

        assertNull(container.engine)
        assertNull(container.status.value.error)
        assertNull(container.status.value.lastSyncedAt)
        assertEquals(0, container.status.value.pendingChanges)
    }

    @Test
    fun aSignedInSessionBuildsAnEngineAndTheCycleReportsTheMissingTransport() = runTest {
        session = SyncSession("user-1", "device-1", ByteArray(32) { 7 })
        val container = backgroundScope.container()

        container.syncOnce()

        val engine = assertNotNull(container.engine)
        // The fake client has no Functions plugin, so the fetch step fails
        // instead of reaching the network; the cycle must report it.
        assertNotNull(engine.status.value.error)
        assertTrue(!engine.status.value.running)

        container.stop()
        assertNull(container.engine)
        assertNotNull(container.database)
        assertNull(container.status.value.error)
    }

    @Test
    fun signingOutStopsTheEngineOnTheNextTrigger() = runTest {
        session = SyncSession("user-1", "device-1", ByteArray(32) { 7 })
        val container = backgroundScope.container()
        container.syncOnce()
        assertNotNull(container.engine)

        session = null
        container.triggerSync()

        assertNull(container.engine)
    }

    @Test
    fun aRemovedDeviceSignsOutAndWipesLocalRows() = runTest {
        session = SyncSession("user-1", "device-1", ByteArray(32) { 7 })
        var status = 1
        var signedOut = 0
        val container = backgroundScope.container(DeviceStatusApi { status })
        container.onDeviceRemoved = { signedOut++ }

        container.start()
        container.preferences!!.put(SyncPreferenceKeys.DEVICE_ID, "device-1")
        container.notes!!.createCategory("Work")
        assertEquals(
            1,
            container.database!!.notesQueries.selectAllCategories().executeAsList().size,
        )

        status = 0
        container.triggerSync()

        assertEquals(1, signedOut)
        assertEquals(
            0,
            container.database!!.notesQueries.selectAllCategories().executeAsList().size,
        )
    }
}

/** In-memory secure storage; the container never writes it here. */
private class FakeSecureStorage : SecureStorage {
    private val values = mutableMapOf<String, String>()
    override suspend fun read(key: String): String? = values[key]
    override suspend fun write(key: String, value: String) {
        values[key] = value
    }

    override suspend fun delete(key: String) {
        values.remove(key)
    }

    override suspend fun containsKey(key: String): Boolean = values.containsKey(key)
}
