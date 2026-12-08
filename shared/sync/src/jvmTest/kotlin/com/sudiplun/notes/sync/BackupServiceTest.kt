package com.sudiplun.notes.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.core.SecureStorage
import com.sudiplun.notes.database.NoteSafeDatabase
import java.io.File
import java.util.zip.ZipFile
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class BackupServiceTest {
    private lateinit var root: File
    private lateinit var database: NoteSafeDatabase
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var service: BackupService

    @BeforeTest
    fun setUp() {
        root = createTempDirectory("notesafe-backup").toFile()
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        NoteSafeDatabase.Schema.create(driver)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        database = NoteSafeDatabase(driver)
        service =
            BackupService(
                database = database,
                secureStorage = BackupSecureStorage(),
                files = JvmFileSystem(),
                archives = JvmBackupArchives(),
                documentsDir = root.absolutePath,
                today = { "20241203" },
            )
        seed()
    }

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun seed() {
        val queries = database.notesQueries
        queries.insertCategory(
            id = "category-1",
            profile_id = null,
            title = "Work",
            color = "#00BCD4",
            position = 0,
            archived_at = 0,
            at = 1,
            state = 0,
            updated_at = 1,
            thumbnail = null,
        )
        queries.insertGroup(
            id = "group-1",
            category_id = "category-1",
            title = "Groceries",
            pinned = 0,
            position = 0,
            archived_at = 0,
            color = "#FF9800",
            at = 1,
            updated_at = 1,
            thumbnail = null,
            data_ = "{\"date_time\":1,\"note_border\":0}",
            state = 0,
        )
        queries.insertItem(
            id = "item-1",
            group_id = "group-1",
            text = "buy milk",
            starred = 1,
            pinned = 0,
            archived_at = 0,
            type = 0,
            data_ = null,
            at = 1,
            updated_at = 1,
            thumbnail = null,
            state = 0,
        )
    }

    @Test
    fun createBackupWritesTheTableDumpsAndMediaIntoTheZip() = runTest {
        val media = File(root, "ntsmedia/image/photo.png")
        media.parentFile!!.mkdirs()
        media.writeBytes(byteArrayOf(1, 2, 3))

        val result = service.createBackup()

        assertNull(result.error)
        val zipPath = result.path!!
        assertEquals(File(root, "ntsbackup_20241203.zip").path, zipPath)
        val dumps = File(root, "ntsbackup")
        assertTrue(File(dumps, "category.txt").readText().contains("\"Work\""))
        assertTrue(File(dumps, "itemgroup.txt").readText().contains("\"Groceries\""))
        assertTrue(File(dumps, "item.txt").readText().contains("buy milk"))

        ZipFile(zipPath).use { zip ->
            assertTrue(zip.getEntry("ntsbackup/category.txt") != null)
            assertTrue(zip.getEntry("ntsmedia/image/photo.png") != null)
        }
    }

    @Test
    fun restorePutsTheDumpedRowsAndFilesBack() = runTest {
        val media = File(root, "ntsmedia/image/photo.png")
        media.parentFile!!.mkdirs()
        media.writeBytes(byteArrayOf(1, 2, 3))
        val zipPath = service.createBackup().path!!
        val preferences = SqlDelightSyncPreferences(database)
        preferences.put(SyncPreferenceKeys.PUSHED_LOCAL_CONTENT_FOR_SYNC, "yes")

        val queries = database.notesQueries
        driver.execute(null, "DELETE FROM item", 0)
        driver.execute(null, "DELETE FROM itemgroup", 0)
        driver.execute(null, "DELETE FROM category", 0)
        media.delete()
        assertTrue(queries.selectAllCategories().executeAsList().isEmpty())

        val error = service.restoreBackup(zipPath)

        assertNull(error)
        val category = queries.selectAllCategories().executeAsList().single()
        assertEquals("Work", category.title)
        assertEquals(0L, category.archived_at)
        val group = queries.selectAllGroups().executeAsList().single()
        assertEquals("category-1", group.category_id)
        assertEquals("{\"date_time\":1,\"note_border\":0}", group.data_)
        val item = queries.selectAllItems().executeAsList().single()
        assertEquals("buy milk", item.text)
        assertEquals(1L, item.starred)
        assertEquals(byteArrayOf(1, 2, 3).toList(), media.readBytes().toList())
        assertNull(
            preferences.get(SyncPreferenceKeys.PUSHED_LOCAL_CONTENT_FOR_SYNC),
            "restored rows are queued again on the next sync",
        )
    }
}

private class BackupSecureStorage : SecureStorage {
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
