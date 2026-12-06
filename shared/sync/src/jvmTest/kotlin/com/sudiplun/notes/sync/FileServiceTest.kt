package com.sudiplun.notes.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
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
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalEncodingApi::class)
class FileServiceTest {
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var database: NoteSafeDatabase
    private lateinit var queue: ChangeQueue
    private lateinit var store: SqlDelightFileStore
    private lateinit var remote: FakeRemote
    private lateinit var files: FakeFileSystem
    private val crypto = CryptoService()
    private val masterKey = ByteArray(32) { it.toByte() }
    private val plain = "note attachment".encodeToByteArray()
    private val sourcePath = "/data/ntsmedia/image/hash.png"

    @BeforeTest
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        NoteSafeDatabase.Schema.create(driver)
        database = NoteSafeDatabase(driver)
        queue = ChangeQueue(database)
        store = SqlDelightFileStore(database)
        remote = FakeRemote()
        files = FakeFileSystem()
        files.data[sourcePath] = plain
    }

    @AfterTest fun tearDown() = driver.close()

    private fun service() =
        FileService(
            crypto = crypto,
            changes = queue,
            local = store,
            remote = remote,
            files = files,
            masterKey = { masterKey },
        )

    private fun enqueue(
        type: SyncChangeTask,
        id: String = "user-1|item-1",
        table: String = "item",
        map: String? = null,
    ) {
        queue.upcert(Change(id = id, name = table, data = "", type = type.value, map = map))
    }

    private fun insertItem() {
        database.notesQueries.insertItem(
            id = "item-1",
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
    }

    private fun fileData(
        name: String = "hash.png",
        path: String = sourcePath,
        size: Long = plain.size.toLong(),
    ) = """{"name":"$name","path":"$path","size":$size,"mime":"image/png"}"""

    @Test
    fun pushEncryptsCreatesRowsAndUploads() = runTest {
        enqueue(SyncChangeTask.PUSH_FILE, map = fileData())

        assertTrue(!service().push())

        val inserted = assertNotNull(remote.inserted)
        assertEquals("user-1|hash.png", inserted.first)
        assertEquals("user-1", remote.uploaded?.first)
        assertEquals("hash.png", remote.uploaded?.second)

        val expectedSize = crypto.encryptFile(plain).cipher.size.toLong()
        assertEquals(
            expectedSize,
            database.notesQueries.selectFileById("user-1|hash.png").executeAsOne().size,
        )

        val row = assertNotNull(store.get("user-1|hash.png"))
        assertTrue(row.uploadedAt > 0)
        assertEquals(1, row.partsUploaded)
        assertEquals(0L, queue.count())

        val fileKey =
            crypto.decryptBytes(
                Base64.Default.decode(row.keyCipher),
                Base64.Default.decode(row.keyNonce),
                masterKey,
            )
        assertContentEquals(
            plain,
            crypto.decryptFile(assertNotNull(remote.uploaded).third, fileKey),
        )
    }

    @Test
    fun pushDropsTheNoteWhenTheSourceFileIsGone() = runTest {
        files.data.clear()
        enqueue(SyncChangeTask.PUSH_FILE, map = fileData())

        service().push()

        assertNull(remote.inserted)
        assertNull(remote.uploaded)
        assertEquals(0L, queue.count())
        assertNull(store.get("user-1|item-1"), "the note was dropped like Dart's PathNotFound")
    }

    @Test
    fun pushKeepsTheChangeQueuedWhenTheFileCannotBeRead() = runTest {
        files.unreadable += sourcePath
        enqueue(SyncChangeTask.PUSH_FILE, map = fileData())

        service().push()

        assertNull(remote.inserted)
        assertNull(remote.uploaded)
        assertEquals(SyncChangeTask.PUSH_FILE.value, queue.all().single().type)
    }

    @Test
    fun pushReusesAnExistingLocalFileRow() = runTest {
        val wrapped = crypto.encryptBytes(ByteArray(32) { 7 }, masterKey)
        store.insert(
            FileRow(
                id = "user-1|hash.png",
                changeId = "user-1|item-1",
                path = sourcePath,
                size = plain.size.toLong(),
                keyCipher = Base64.Default.encode(wrapped.cipher),
                keyNonce = Base64.Default.encode(wrapped.nonce),
                parts = 1,
                partsUploaded = 0,
                uploadedAt = 0,
            )
        )
        remote.rows["user-1|hash.png"] = store.get("user-1|hash.png")!!
        enqueue(SyncChangeTask.PUSH_FILE, map = fileData())

        service().push()

        assertNull(remote.inserted, "an existing row is reused, not re-created")
        assertNotNull(remote.uploaded)
        assertEquals(0L, queue.count())
    }

    @Test
    fun completedUploadIsReSyncedAndDropped() = runTest {
        val wrapped = crypto.encryptBytes(ByteArray(32) { 6 }, masterKey)
        store.insert(
            FileRow(
                id = "user-1|hash.png",
                changeId = "user-1|item-1",
                path = sourcePath,
                size = 10,
                keyCipher = Base64.Default.encode(wrapped.cipher),
                keyNonce = Base64.Default.encode(wrapped.nonce),
                parts = 1,
                partsUploaded = 1,
                uploadedAt = 1_234,
            )
        )
        enqueue(SyncChangeTask.PUSH_FILE)

        service().push()

        assertEquals("user-1|hash.png" to 1_234L, remote.synced)
        assertNull(store.get("user-1|hash.png"), "the completed row is removed")
        assertEquals(0L, queue.count())
    }

    @Test
    fun fetchDownloadsDecryptsAndMarksDownloaded() = runTest {
        insertItem()
        val fileKey = ByteArray(32) { 5 }
        val cipher = crypto.encryptFile(plain, fileKey).cipher
        val wrapped = crypto.encryptBytes(fileKey, masterKey)
        remote.rows["user-1|hash.png"] =
            FileRow(
                id = "user-1|hash.png",
                changeId = "user-1|item-1",
                path = "",
                size = cipher.size.toLong(),
                keyCipher = Base64.Default.encode(wrapped.cipher),
                keyNonce = Base64.Default.encode(wrapped.nonce),
                parts = 1,
                partsUploaded = 1,
                uploadedAt = 99,
            )
        remote.downloadedCipher = cipher
        files.data.clear()
        enqueue(SyncChangeTask.FETCH_FILE, map = fileData())

        assertEquals(1, service().fetch())

        assertContentEquals(plain, files.data[sourcePath])
        assertEquals(
            SyncState.DOWNLOADED.value,
            database.notesQueries.selectItemById("item-1").executeAsOne().state?.toInt(),
        )
        assertEquals(0L, queue.count())
    }

    @Test
    fun fetchMarksLargeFilesDownloadableInsteadOfDownloading() = runTest {
        insertItem()
        val fileKey = ByteArray(32) { 4 }
        val wrapped = crypto.encryptBytes(fileKey, masterKey)
        remote.rows["user-1|hash.png"] =
            FileRow(
                id = "user-1|hash.png",
                changeId = "user-1|item-1",
                path = "",
                size = 21L * 1024 * 1024,
                keyCipher = Base64.Default.encode(wrapped.cipher),
                keyNonce = Base64.Default.encode(wrapped.nonce),
                parts = 1,
                partsUploaded = 1,
                uploadedAt = 99,
            )
        files.data.clear()
        enqueue(SyncChangeTask.FETCH_FILE, map = fileData(size = 21L * 1024 * 1024))

        assertEquals(0, service().fetch())

        assertNull(remote.downloadedCipher)
        assertTrue(sourcePath !in files.data)
        assertEquals(
            SyncState.DOWNLOADABLE.value,
            database.notesQueries.selectItemById("item-1").executeAsOne().state?.toInt(),
        )
        assertEquals(0L, queue.count())
    }

    @Test
    fun fetchWaitsForAnUploadThatHasNotFinished() = runTest {
        insertItem()
        remote.rows["user-1|hash.png"] =
            FileRow(
                id = "user-1|hash.png",
                changeId = "user-1|item-1",
                path = "",
                size = plain.size.toLong(),
                keyCipher = "unused",
                keyNonce = "unused",
                parts = 1,
                partsUploaded = 0,
                uploadedAt = 0,
            )
        files.data.clear()
        enqueue(SyncChangeTask.FETCH_FILE, map = fileData())

        assertEquals(0, service().fetch())

        assertTrue(sourcePath !in files.data)
        assertEquals(SyncChangeTask.FETCH_FILE.value, queue.all().single().type)
    }

    @Test
    fun fetchAdvancesWhenTheNoteWasDeletedLocally() = runTest {
        enqueue(SyncChangeTask.FETCH_FILE, map = fileData())

        assertEquals(0, service().fetch())

        assertEquals(0L, queue.count(), "a deleted note must not block the queue")
    }

    @Test
    fun deleteRemovesObjectAndRowThenAdvances() = runTest {
        enqueue(SyncChangeTask.DELETE_THUMBNAIL_FILE, map = """{"name":"hash.png"}""")

        assertEquals(1, service().delete())

        assertEquals("user-1" to "hash.png", remote.deletedObject)
        assertEquals("user-1|hash.png", remote.deletedRow)
        assertEquals(SyncChangeTask.DELETE_THUMBNAIL.value, queue.all().single().type)
    }

    @Test
    fun downloadOnDemandDecryptsWritesAndMarksDownloaded() = runTest {
        insertItem()
        val fileKey = ByteArray(32) { 5 }
        val wrapped = crypto.encryptBytes(fileKey, masterKey)
        remote.rows["user-1|hash.png"] =
            FileRow(
                id = "user-1|hash.png",
                changeId = "",
                path = "",
                size = plain.size.toLong(),
                keyCipher = Base64.Default.encode(wrapped.cipher),
                keyNonce = Base64.Default.encode(wrapped.nonce),
                parts = 1,
                partsUploaded = 1,
                uploadedAt = 100,
            )
        remote.downloadedCipher = crypto.encryptFile(plain, fileKey).cipher
        val target = "/data/ntsmedia/image/downloaded.png"

        assertTrue(service().downloadOnDemand("user-1", "item-1", "hash.png", target))

        assertContentEquals(plain, assertNotNull(files.data[target]))
        assertEquals(
            SyncState.DOWNLOADED.value,
            database.notesQueries.selectItemById("item-1").executeAsOne().state?.toInt(),
        )
    }

    private class FakeRemote : RemoteFileApi {
        val rows = mutableMapOf<String, FileRow>()
        var inserted: Triple<String, String, Long>? = null
        var uploaded: Triple<String, String, ByteArray>? = null
        var synced: Pair<String, Long>? = null
        var deletedObject: Pair<String, String>? = null
        var deletedRow: String? = null
        var downloadedCipher: ByteArray? = null

        override suspend fun upload(userId: String, fileName: String, cipher: ByteArray) {
            uploaded = Triple(userId, fileName, cipher)
        }

        override suspend fun fetchRow(id: String): FileRow? = rows[id]

        override suspend fun insertRow(
            id: String,
            userId: String,
            keyCipher: String,
            keyNonce: String,
            parts: Int,
            size: Long,
        ) {
            inserted = Triple(id, keyCipher, size)
            rows[id] =
                FileRow(
                    id = id,
                    changeId = "",
                    path = "",
                    size = size,
                    keyCipher = keyCipher,
                    keyNonce = keyNonce,
                    parts = parts,
                    partsUploaded = 0,
                    uploadedAt = 0,
                )
        }

        override suspend fun markUploaded(id: String, uploadedAt: Long, partsUploaded: Int) {
            val row = rows[id] ?: return
            rows[id] = row.copy(uploadedAt = uploadedAt, partsUploaded = partsUploaded)
        }

        override suspend fun syncUploaded(id: String, uploadedAt: Long, partsUploaded: Int) {
            synced = id to uploadedAt
        }

        override suspend fun deleteStorageObject(userId: String, fileName: String) {
            deletedObject = userId to fileName
        }

        override suspend fun deleteRow(id: String) {
            deletedRow = id
        }

        override suspend fun download(userId: String, fileName: String): ByteArray =
            downloadedCipher ?: error("nothing to download")
    }

    private class FakeFileSystem : LocalFileSystem {
        val data = mutableMapOf<String, ByteArray>()
        val unreadable = mutableSetOf<String>()

        override suspend fun read(path: String): ByteArray? =
            if (path in unreadable) null else data[path]

        override suspend fun write(path: String, bytes: ByteArray) {
            data[path] = bytes
        }

        override suspend fun exists(path: String): Boolean = path in data || path in unreadable

        override suspend fun delete(path: String) {
            data.remove(path)
        }
    }
}
