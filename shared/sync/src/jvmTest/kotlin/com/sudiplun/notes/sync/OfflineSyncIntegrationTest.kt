package com.sudiplun.notes.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.database.ChangeQueue
import com.sudiplun.notes.database.NoteSafeDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Two devices, two real SQLite databases, one in-memory server: a change
 * enqueued on device A is pushed, fetched by device B, applied to B's database
 * and queued for its media downloads. This is the offline counterpart of the
 * Dart `sync_pipeline_test.dart` flows.
 */
class OfflineSyncIntegrationTest {
    private val crypto = CryptoService()
    private val enqueuer = ChangeEnqueuer(crypto)
    private val masterKey = ByteArray(32) { (it * 7).toByte() }
    private val userId = "user-1"
    private val server = FakeServer()

    private lateinit var deviceA: Device
    private lateinit var deviceB: Device

    @BeforeTest
    fun setUp() = runTest {
        deviceA = Device("device-a")
        deviceB = Device("device-b")
    }

    @AfterTest
    fun tearDown() {
        deviceA.close()
        deviceB.close()
    }

    @Test
    fun changeFromOneDeviceReachesTheOther() = runTest {
        val category = categoryRow()
        val group = groupRow()
        val image = imageItemRow()

        deviceA.enqueue(category, "category")
        deviceA.enqueue(group, "itemgroup")
        deviceA.enqueue(image, "item")
        assertEquals(3L, deviceA.queue.count())

        // Device A pushes its queue and pulls nothing (the server excludes the
        // requesting device, like fetch_changes does).
        with(deviceA) { engine().triggerSync() }
        assertEquals(
            SyncChangeTask.PUSH_THUMBNAIL_FILE.value,
            deviceA.queue.all().single().type,
            "only the image upload remains queued on A",
        )
        assertEquals(3, server.rows.size)

        // Device B runs a full cycle: its push is empty, then the fetch applies
        // A's three rows.
        with(deviceB) { engine().triggerSync() }

        val database = deviceB.database
        val categoryRow = database.notesQueries.selectCategoryById("cat1").executeAsOne()
        assertEquals("Work", categoryRow.title)
        assertEquals("#112233", categoryRow.color)

        val groupRow = database.notesQueries.selectGroupById("g1").executeAsOne()
        assertEquals("cat1", groupRow.category_id)
        assertEquals("Ideas", groupRow.title)

        val itemRow = database.notesQueries.selectItemById("item1").executeAsOne()
        assertEquals("g1", itemRow.group_id)
        assertEquals("hello", itemRow.text)
        assertEquals(110_000L, itemRow.type)
        assertEquals(40L, itemRow.state, "fetched items are stored as downloaded")
        assertTrue(
            itemRow.data_.orEmpty().contains("\"path\":\"media/x.jpg\""),
            "path kept without a local resolver",
        )

        assertEquals("3", deviceB.prefs.values[SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT])

        // The image item needs its encrypted file downloaded next.
        val media = deviceB.queue.all().single()
        assertEquals(SyncChangeTask.FETCH_THUMBNAIL_FILE.value, media.type)
        assertEquals("$userId|item1", media.id)
        assertEquals("item", media.name)
    }

    @Test
    fun deletesMadeOfflineReachTheOtherDevice() = runTest {
        deviceA.enqueue(categoryRow(), "category")
        deviceA.enqueue(groupRow(), "itemgroup")
        deviceA.enqueue(imageItemRow(), "item")
        with(deviceA) { engine().triggerSync() }
        with(deviceB) { engine().triggerSync() }

        // Deleting the category on A must cascade to B's group and item.
        deviceA.enqueue(categoryRow(), "category", deleteTask = 2)
        with(deviceA) { engine().triggerSync() }
        with(deviceB) { engine().triggerSync() }

        val database = deviceB.database
        assertNull(database.notesQueries.selectCategoryById("cat1").executeAsOneOrNull())
        assertNull(database.notesQueries.selectGroupById("g1").executeAsOneOrNull())
        assertNull(database.notesQueries.selectItemById("item1").executeAsOneOrNull())
    }

    @Test
    fun olderRemoteRowDoesNotOverwriteANewerLocalOne() = runTest {
        // B already has a newer edit of the same category.
        deviceB.store.upsertFromServer(
            "category",
            "cat1",
            categoryRow(updatedAt = 10_000, title = "Local"),
            hasThumbnail = false,
        )
        // A pushes an older edit that must lose the LWW comparison.
        deviceA.enqueue(categoryRow(updatedAt = 5_000, title = "Stale"), "category")
        with(deviceA) { engine().triggerSync() }
        with(deviceB) { engine().triggerSync() }

        val row = deviceB.database.notesQueries.selectCategoryById("cat1").executeAsOne()
        assertEquals("Local", row.title)
        assertEquals(10_000L, row.updated_at)
    }

    private inner class Device(private val deviceId: String) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        val database: NoteSafeDatabase
        val queue: ChangeQueue
        val prefs = FakePreferences()
        val store: SqlDelightLocalRowStore

        init {
            NoteSafeDatabase.Schema.create(driver)
            database = NoteSafeDatabase(driver)
            queue = ChangeQueue(database)
            store = SqlDelightLocalRowStore(database)
        }

        fun enqueue(row: JsonObject, table: String, deleteTask: Int = 0) {
            queue.upcert(
                enqueuer.build(
                    row = row,
                    table = table,
                    masterKey = masterKey,
                    userId = userId,
                    deviceId = deviceId,
                    deleteTask = deleteTask,
                ).change,
            )
        }

        fun CoroutineScope.engine() = DefaultSyncEngine(
            steps = MapSyncService(
                crypto = crypto,
                changes = queue,
                remote = server,
                preferences = prefs,
                store = store,
                userId = userId,
                deviceId = deviceId,
                masterKey = { masterKey },
                // The fake server uses the row count as its cursor.
                nowIso = { server.rows.size.toString() },
            ),
            changes = queue,
            preferences = prefs,
            hasMasterKey = { true },
            scope = this,
        )

        fun close() = driver.close()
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

    /** In-memory `push_changes` + `fetch_changes` pair, excluding the caller. */
    private class FakeServer : RemoteSyncApi {
        data class Stored(val table: String, val deviceId: String, val row: JsonObject)

        val rows = mutableListOf<Stored>()

        override suspend fun pushChanges(deviceId: String, batches: List<TableChanges>) {
            for (batch in batches) {
                batch.changes.forEach { rows += Stored(batch.table, deviceId, it) }
            }
        }

        override suspend fun fetchChanges(
            deviceId: String,
            lastAt: String,
        ): Map<String, List<JsonObject>> {
            val cursor = lastAt.toLongOrNull() ?: 0
            return rows.withIndex()
                .filter { it.index >= cursor && it.value.deviceId != deviceId }
                .groupBy { it.value.table }
                .mapValues { (_, stored) -> stored.map { it.value.row } }
        }
    }

    private fun categoryRow(
        id: String = "cat1",
        updatedAt: Long = 1,
        title: String = "Work",
    ) = buildJsonObject {
        put("id", id)
        put("profile_id", JsonNull)
        put("title", title)
        put("color", "#112233")
        put("position", 0)
        put("archived_at", 0)
        put("at", 1)
        put("state", 0)
        put("updated_at", updatedAt)
        put("thumbnail", JsonNull)
    }

    private fun groupRow() = buildJsonObject {
        put("id", "g1")
        put("category_id", "cat1")
        put("title", "Ideas")
        put("pinned", 0)
        put("position", 0)
        put("archived_at", 0)
        put("color", "#445566")
        put("at", 1)
        put("updated_at", 1)
        put("thumbnail", JsonNull)
        put("data", JsonNull)
        put("state", 0)
    }

    private fun imageItemRow() = buildJsonObject {
        put("id", "item1")
        put("group_id", "g1")
        put("text", "hello")
        put("starred", 0)
        put("pinned", 0)
        put("archived_at", 0)
        put("type", 110_000)
        put(
            "data",
            buildJsonObject {
                put("path", "media/x.jpg")
                put("name", "x.jpg")
                put("mime", "image/jpeg")
            },
        )
        put("at", 1)
        put("updated_at", 1)
        put("thumbnail", JsonNull)
        put("state", 0)
    }
}
