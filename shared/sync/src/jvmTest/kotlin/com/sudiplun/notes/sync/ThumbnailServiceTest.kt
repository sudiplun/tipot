package com.sudiplun.notes.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.core.MapCodec
import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.core.SyncState
import com.sudiplun.notes.core.model.Change
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.database.ChangeQueue
import com.sudiplun.notes.database.NoteSafeDatabase
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalEncodingApi::class)
class ThumbnailServiceTest {
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var database: NoteSafeDatabase
    private lateinit var queue: ChangeQueue
    private lateinit var local: SqlDelightThumbnailStore
    private lateinit var remote: FakeRemote
    private val crypto = CryptoService()
    private val masterKey = ByteArray(32) { it.toByte() }
    private val thumbnail = byteArrayOf(1, 2, 3, 4, 250.toByte())

    @BeforeTest
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        NoteSafeDatabase.Schema.create(driver)
        database = NoteSafeDatabase(driver)
        queue = ChangeQueue(database)
        local = SqlDelightThumbnailStore(database)
        remote = FakeRemote()
        database.notesQueries.insertCategory(
            id = "cat1",
            profile_id = null,
            title = "Work",
            color = "#000000",
            position = 0,
            archived_at = 0,
            at = 1,
            state = 0,
            updated_at = 1,
            thumbnail = MapCodec.bytesToBase64(thumbnail),
        )
    }

    @AfterTest fun tearDown() = driver.close()

    private fun service() =
        ThumbnailService(
            crypto = crypto,
            changes = queue,
            local = local,
            remote = remote,
            masterKey = { masterKey },
        )

    private fun enqueue(
        type: SyncChangeTask,
        id: String = "user-1|cat1",
        table: String = "category",
    ) {
        queue.upcert(Change(id = id, name = table, data = "", type = type.value))
    }

    @Test
    fun pushEncryptsUploadsKeysAndDeletesTerminalChange() = runTest {
        enqueue(SyncChangeTask.PUSH_THUMBNAIL)

        assertEquals(1, service().push())

        val upload = assertNotNull(remote.uploaded)
        assertEquals("user-1", upload.first)
        assertEquals("cat1", upload.second)
        assertEquals(0L, queue.count())

        assertEquals(
            SyncState.UPLOADED.value,
            database.notesQueries.selectCategoryById("cat1").executeAsOne().state?.toInt(),
            "the row leaves the uploading state once its thumbnail is pushed",
        )

        val keys = assertNotNull(remote.storedKeys)
        val plain =
            crypto.decryptChange(
                com.sudiplun.notes.crypto.ChangeCipher(
                    cipherText = Base64.Default.encode(upload.third),
                    cipherNonce = keys.cipherNonce,
                    keyCipher = keys.keyCipher,
                    keyNonce = keys.keyNonce,
                ),
                masterKey,
            )
        assertContentEquals(thumbnail, plain)
    }

    @Test
    fun pushWithoutLocalThumbnailAdvancesInsteadOfBlocking() = runTest {
        database.notesQueries.updateCategoryThumbnail(null, "cat1")
        enqueue(SyncChangeTask.PUSH_THUMBNAIL_FILE)

        assertEquals(0, service().push())
        assertNull(remote.uploaded)
        assertEquals(SyncChangeTask.PUSH_FILE.value, queue.all().single().type)
    }

    @Test
    fun fetchDownloadsDecryptsAndStoresThumbnail() = runTest {
        database.notesQueries.updateCategoryThumbnail(null, "cat1")
        enqueue(SyncChangeTask.FETCH_THUMBNAIL)

        val cipher = crypto.encryptChange(thumbnail, masterKey)
        remote.keys = ThumbnailKeys(cipher.cipherNonce, cipher.keyCipher, cipher.keyNonce)
        remote.remoteCipher = Base64.Default.decode(cipher.cipherText)

        assertEquals(1, service().fetch())
        assertContentEquals(thumbnail, local.getThumbnail("category", "cat1"))
        assertEquals(
            SyncState.DOWNLOADED.value,
            database.notesQueries.selectCategoryById("cat1").executeAsOne().state?.toInt(),
        )
        assertEquals(0L, queue.count())
    }

    @Test
    fun missingRemoteKeysKeepsTheThumbnailFetchQueued() = runTest {
        database.notesQueries.insertItem(
            id = "item1",
            group_id = "group-1",
            text = "hello",
            starred = 0,
            pinned = 0,
            archived_at = 0,
            type = 110_000,
            data_ = null,
            at = 1,
            updated_at = 1,
            thumbnail = null,
            state = 0,
        )
        enqueue(SyncChangeTask.FETCH_THUMBNAIL_FILE, id = "user-1|item1", table = "item")
        remote.keys = null

        assertEquals(0, service().fetch())
        assertEquals(
            SyncChangeTask.FETCH_THUMBNAIL_FILE.value,
            queue.all().single().type,
            "the key row is written after the object, so retry instead of dropping it",
        )
    }

    @Test
    fun pushingTheThumbnailMovesTheRowFromUploadingToUploaded() = runTest {
        database.notesQueries.updateCategoryState(
            SyncState.UPLOADING.value.toLong(),
            "cat1",
        )
        enqueue(SyncChangeTask.PUSH_THUMBNAIL)

        assertEquals(1, service().push())

        assertEquals(0L, queue.count())
        assertEquals(
            SyncState.UPLOADED.value,
            database.notesQueries.selectCategoryById("cat1").executeAsOne().state?.toInt(),
        )
    }

    @Test
    fun deleteRemovesObjectAndKeysThenAdvances() = runTest {
        enqueue(SyncChangeTask.DELETE_THUMBNAIL)

        assertEquals(1, service().delete())

        assertEquals("user-1" to "cat1", remote.deletedObject)
        assertEquals("user-1|cat1", remote.deletedKeys)
        assertEquals(0L, queue.count())
    }

    @Test
    fun goneObjectAdvancesInsteadOfRetrying() = runTest {
        enqueue(SyncChangeTask.FETCH_THUMBNAIL)
        remote.keys = ThumbnailKeys("nonce", "key", "keynonce")
        remote.downloadError = ThumbnailNotFoundException("user-1/cat1")

        assertEquals(0, service().fetch())
        assertEquals(0L, queue.count())
    }
}

private class FakeRemote : RemoteThumbnailApi {
    var uploaded: Triple<String, String, ByteArray>? = null
    var storedKeys: ThumbnailKeys? = null
    var keys: ThumbnailKeys? = null
    var remoteCipher: ByteArray? = null
    var downloadError: Throwable? = null
    var deletedObject: Pair<String, String>? = null
    var deletedKeys: String? = null

    override suspend fun upload(userId: String, rowId: String, cipher: ByteArray) {
        uploaded = Triple(userId, rowId, cipher)
    }

    override suspend fun upsertKeys(changeId: String, keys: ThumbnailKeys) {
        storedKeys = keys
    }

    override suspend fun fetchKeys(changeId: String): ThumbnailKeys? = keys

    override suspend fun download(userId: String, rowId: String): ByteArray =
        downloadError?.let { throw it } ?: remoteCipher!!

    override suspend fun delete(userId: String, rowId: String) {
        deletedObject = userId to rowId
    }

    override suspend fun deleteKeys(changeId: String) {
        deletedKeys = changeId
    }
}
