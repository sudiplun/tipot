package com.sudiplun.notes.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.core.model.Change
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.database.ChangeQueue
import com.sudiplun.notes.database.NoteSafeDatabase
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

class MapSyncServiceTest {
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var queue: ChangeQueue
    private lateinit var crypto: CryptoService
    private lateinit var enqueuer: ChangeEnqueuer
    private lateinit var remote: FakeRemote
    private lateinit var prefs: FakePreferences
    private lateinit var store: FakeStore

    private val masterKey = ByteArray(32) { it.toByte() }
    private val userId = "user-1"
    private val deviceId = "device-1"
    private val cursor = "2026-12-02T10:00:00.000000+00:00"

    @BeforeTest
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        NoteSafeDatabase.Schema.create(driver)
        queue = ChangeQueue(NoteSafeDatabase(driver))
        crypto = CryptoService()
        enqueuer = ChangeEnqueuer(crypto)
        remote = FakeRemote()
        prefs = FakePreferences()
        store = FakeStore()
    }

    @AfterTest fun tearDown() = driver.close()

    private fun service() =
        MapSyncService(
            crypto = crypto,
            changes = queue,
            remote = remote,
            preferences = prefs,
            store = store,
            userId = userId,
            deviceId = deviceId,
            masterKey = { masterKey },
            nowIso = { cursor },
        )

    private fun categoryRow(id: String = "cat1", thumbnail: String? = null) = buildJsonObject {
        put("id", id)
        put("profile_id", JsonNull)
        put("title", "Work")
        put("color", "#112233")
        put("position", 0)
        put("archived_at", 0)
        put("at", 1)
        put("state", 0)
        put("updated_at", 1)
        put("thumbnail", thumbnail)
        put("table", "category")
    }

    private fun itemRow(id: String = "item1", type: Int = 110_000) = buildJsonObject {
        put("id", id)
        put("group_id", "g1")
        put("text", "hello")
        put("starred", 0)
        put("pinned", 0)
        put("archived_at", 0)
        put("type", type)
        put("data", JsonNull)
        put("at", 1)
        put("updated_at", 1)
        put("thumbnail", JsonNull)
        put("state", 0)
        put("table", "item")
    }

    private fun enqueue(row: JsonObject, table: String, deleteTask: Int = 0) {
        queue.upcert(
            enqueuer
                .build(
                    row = row,
                    table = table,
                    masterKey = masterKey,
                    userId = userId,
                    deviceId = deviceId,
                    deleteTask = deleteTask,
                )
                .change
        )
    }

    private fun decryptChange(data: String): JsonObject {
        val encrypted = EncryptedChangeRow.fromJson(Json.parseToJsonElement(data) as JsonObject)
        val plain = crypto.decryptChange(encrypted.toChangeCipher(), masterKey)
        return Json.parseToJsonElement(plain.decodeToString()) as JsonObject
    }

    @Test
    fun pushSendsEncryptedBatchesAndAdvancesQueue() = runTest {
        enqueue(categoryRow(), "category")
        enqueue(itemRow(), "item")

        val result = service().push()

        assertEquals(2, result.pushed)
        assertFalse(result.hasMore)
        assertEquals(listOf("category", "item"), remote.pushed.map { it.table })

        val batch = remote.pushed.first()
        val change = batch.changes.single()
        assertEquals("$userId|cat1", change["id"]!!.jsonPrimitive.content)
        assertEquals(userId, change["user_id"]!!.jsonPrimitive.content)
        assertEquals(deviceId, change["device_id"]!!.jsonPrimitive.content)
        assertNotNull(change["cipher_text"])
        assertNotNull(change["key_cipher"])

        val plain = decryptChange(change.toString())
        assertEquals("category", plain["table"]!!.jsonPrimitive.content)
        assertEquals(0, plain["deleted"]!!.jsonPrimitive.content.toInt())
        assertEquals(0, plain["thumbnail"]!!.jsonPrimitive.content.toInt())
        assertEquals("Work", plain["title"]!!.jsonPrimitive.content)

        assertEquals(1L, queue.count())
        assertEquals(SyncChangeTask.PUSH_THUMBNAIL_FILE.value, queue.all().single().type)
    }

    @Test
    fun pushKeepsUndecodableChangesQueuedInsteadOfDroppingThem() = runTest {
        enqueue(categoryRow(), "category")
        queue.upcert(
            Change(
                id = "$userId|broken",
                name = "category",
                data = "not json",
                type = SyncChangeTask.PUSH_MAP.value,
            )
        )

        val result = service().push()

        assertEquals(1, result.pushed)
        assertEquals(1, remote.pushed.single().changes.size)
        val remaining = queue.all().single()
        assertEquals("$userId|broken", remaining.id)
        assertEquals(SyncChangeTask.PUSH_MAP.value, remaining.type)
    }

    @Test
    fun fetchDoesNotReplaceANewerPendingLocalEditWithADownloadTask() = runTest {
        queue.upcert(
            Change(
                id = "$userId|item1",
                name = "item",
                data = "",
                type = SyncChangeTask.PUSH_MAP.value,
            )
        )
        store.localUpdatedAt = 5
        val encrypted = enqueuer.build(itemRow(), "item", masterKey, userId, deviceId).change
        remote.response =
            mapOf("item" to listOf(Json.parseToJsonElement(encrypted.data) as JsonObject))

        assertEquals(1, service().fetch().applied)

        val queued = queue.all().single()
        assertEquals(SyncChangeTask.PUSH_MAP.value, queued.type, "the local push survives")
    }

    @Test
    fun planExpiredPushClearsFlagAndKeepsQueue() = runTest {
        enqueue(categoryRow(), "category")
        remote.pushError = RemoteSyncException(400, "Plan expired")

        assertTrue(runCatching { service().push() }.isFailure)

        assertEquals(1L, queue.count())
        assertEquals("no", prefs.values[SyncPreferenceKeys.HAS_VALID_PLAN])
    }

    @Test
    fun pushWithNoKeyOrQueueIsNoop() = runTest {
        val noKey =
            MapSyncService(
                crypto,
                queue,
                remote,
                prefs,
                store,
                userId,
                deviceId,
                masterKey = { null },
                nowIso = { cursor },
            )
        assertEquals(PushResult(0, false), noKey.push())
        assertTrue(remote.pushed.isEmpty())

        val empty = service().push()
        assertEquals(PushResult(0, false), empty)
        true
    }

    @Test
    fun fetchAppliesItemAndQueuesThumbnailFileDownload() = runTest {
        val encrypted = enqueuer.build(itemRow(), "item", masterKey, userId, deviceId).change
        remote.response =
            mapOf("item" to listOf(Json.parseToJsonElement(encrypted.data) as JsonObject))

        val result = service().fetch()

        assertEquals(1, result.applied)
        assertEquals(0, result.failed)
        assertEquals(INITIAL_CHANGE_CURSOR, remote.lastAt)
        assertEquals(cursor, prefs.values[SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT])
        assertEquals("yes", prefs.values[SyncPreferenceKeys.HAS_VALID_PLAN])

        val upsert = store.upserts.single()
        assertEquals("item", upsert.table)
        assertEquals("item1", upsert.rowId)
        assertNull(upsert.row["deleted"])
        assertNull(upsert.row["thumbnail"])
        assertEquals("hello", upsert.row["text"]!!.jsonPrimitive.content)

        val media = queue.all().single()
        assertEquals(SyncChangeTask.FETCH_THUMBNAIL_FILE.value, media.type)
        assertEquals("$userId|item1", media.id)
        assertEquals("item", media.name)
    }

    @Test
    fun fetchCategoryThumbnailAndCursorReuse() = runTest {
        val encrypted =
            enqueuer
                .build(categoryRow(thumbnail = "dGh1bWI="), "category", masterKey, userId, deviceId)
                .change
        remote.response =
            mapOf("category" to listOf(Json.parseToJsonElement(encrypted.data) as JsonObject))

        assertEquals(1, service().fetch().applied)
        assertEquals(SyncChangeTask.FETCH_THUMBNAIL.value, queue.all().single().type)

        service().fetch()
        assertEquals(cursor, remote.lastAt)
    }

    @Test
    fun deletedRowRemovesLocallyWithoutQueueingMedia() = runTest {
        val encrypted =
            enqueuer
                .build(
                    categoryRow(thumbnail = "dGh1bWI="),
                    "category",
                    masterKey,
                    userId,
                    deviceId,
                    deleteTask = 1,
                )
                .change
        remote.response =
            mapOf("category" to listOf(Json.parseToJsonElement(encrypted.data) as JsonObject))

        assertEquals(1, service().fetch().applied)
        assertEquals(listOf("category" to "cat1"), store.deletes)
        assertTrue(store.upserts.isEmpty())
        assertEquals(0L, queue.count())
    }

    @Test
    fun failingRowIsRetriedOnce() = runTest {
        val encrypted =
            enqueuer.build(categoryRow(), "category", masterKey, userId, deviceId).change
        remote.response =
            mapOf("category" to listOf(Json.parseToJsonElement(encrypted.data) as JsonObject))
        store.failFirstUpsert = true

        val result = service().fetch()

        assertEquals(1, result.applied)
        assertEquals(0, result.failed)
        assertEquals(2, store.upsertAttempts)
        assertEquals(1, store.upserts.size)
    }

    @Test
    fun emptyTableKeyStillAdvancesCursor() = runTest {
        remote.response = mapOf("item" to emptyList())
        service().fetch()
        assertEquals(cursor, prefs.values[SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT])
    }

    @Test
    fun emptyResponseLeavesCursorUntouched() = runTest {
        service().fetch()
        assertNull(prefs.values[SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT])
    }

    @Test
    fun mediaTaskSelectionMatchesDart() {
        val item = { type: Int ->
            buildJsonObject {
                put("id", "x")
                put("type", type)
            }
        }
        assertEquals(
            SyncChangeTask.FETCH_FILE,
            MapSyncService.mediaTaskFor("item", item(130_000), hasThumbnail = false),
        )
        assertEquals(
            SyncChangeTask.FETCH_FILE,
            MapSyncService.mediaTaskFor("item", item(140_000), hasThumbnail = false),
        )
        assertEquals(
            SyncChangeTask.FETCH_THUMBNAIL_FILE,
            MapSyncService.mediaTaskFor("item", item(110_000), hasThumbnail = false),
        )
        assertEquals(
            SyncChangeTask.FETCH_THUMBNAIL_FILE,
            MapSyncService.mediaTaskFor("item", item(120_000), hasThumbnail = false),
        )
        assertNull(MapSyncService.mediaTaskFor("item", item(100_000), hasThumbnail = false))
        assertNull(MapSyncService.mediaTaskFor("item", item(180_000), hasThumbnail = true))
        assertEquals(
            SyncChangeTask.FETCH_THUMBNAIL,
            MapSyncService.mediaTaskFor("item", item(160_000), hasThumbnail = true),
        )
        assertNull(MapSyncService.mediaTaskFor("item", item(160_000), hasThumbnail = false))
        assertEquals(
            SyncChangeTask.FETCH_THUMBNAIL,
            MapSyncService.mediaTaskFor("category", item(100_000), hasThumbnail = true),
        )
        assertNull(MapSyncService.mediaTaskFor("category", item(100_000), hasThumbnail = false))
    }

    private class FakeRemote : RemoteSyncApi {
        var pushed: List<TableChanges> = emptyList()
        var response: Map<String, List<JsonObject>> = emptyMap()
        var lastAt: String? = null
        var pushError: RemoteSyncException? = null

        override suspend fun pushChanges(deviceId: String, batches: List<TableChanges>) {
            pushError?.let { throw it }
            pushed = batches
        }

        override suspend fun fetchChanges(
            deviceId: String,
            lastAt: String,
        ): Map<String, List<JsonObject>> {
            this.lastAt = lastAt
            return response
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

    private class FakeStore : LocalRowStore {
        data class Upsert(
            val table: String,
            val rowId: String,
            val row: JsonObject,
            val hasThumbnail: Boolean,
        )

        val upserts = mutableListOf<Upsert>()
        val deletes = mutableListOf<Pair<String, String>>()
        var failFirstUpsert = false
        var upsertAttempts = 0
        var localUpdatedAt: Long? = null

        override suspend fun updatedAt(table: String, rowId: String): Long? = localUpdatedAt

        override suspend fun upsertFromServer(
            table: String,
            rowId: String,
            row: JsonObject,
            hasThumbnail: Boolean,
        ) {
            upsertAttempts++
            if (failFirstUpsert && upsertAttempts == 1) {
                error("transient foreign key failure")
            }
            upserts += Upsert(table, rowId, row, hasThumbnail)
        }

        override suspend fun deleteFromServer(table: String, rowId: String) {
            deletes += table to rowId
        }
    }
}
