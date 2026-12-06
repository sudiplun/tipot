package com.sudiplun.notes.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.core.FtsBackend
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DatabaseTest {
    private lateinit var driver: SqlDriver
    private lateinit var db: NoteSafeDatabase
    private val q
        get() = db.notesQueries

    @BeforeTest
    fun setUp() {
        driver = JvmDriverFactory(JdbcSqliteDriver.IN_MEMORY).create()
        NoteSafeDatabase.Schema.create(driver)
        db = NoteSafeDatabase(driver)
    }

    @AfterTest fun tearDown() = driver.close()

    private fun category(id: String, title: String = "Work", position: Long = 0) =
        q.insertCategory(
            id = id,
            profile_id = null,
            title = title,
            color = "#112233",
            position = position,
            archived_at = 0,
            at = 1,
            state = 0,
            updated_at = 1,
            thumbnail = null,
        )

    private fun group(id: String, categoryId: String, title: String = "G") =
        q.insertGroup(
            id = id,
            category_id = categoryId,
            title = title,
            pinned = 0,
            position = 0,
            archived_at = 0,
            color = "#445566",
            at = 1,
            updated_at = 1,
            thumbnail = null,
            data_ = null,
            state = 0,
        )

    private fun item(id: String, groupId: String, text: String, type: Long = 100_000) =
        q.insertItem(
            id = id,
            group_id = groupId,
            text = text,
            starred = 0,
            pinned = 0,
            archived_at = 0,
            type = type,
            data_ = null,
            at = 1,
            updated_at = 1,
            thumbnail = null,
            state = 0,
        )

    @Test
    fun schemaMatchesFlutterTables() {
        val tables = mutableListOf<String>()
        driver.executeQuery(
            null,
            "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%' ORDER BY name",
            { c ->
                while (c.next().value) tables += c.getString(0) ?: ""
                QueryResult.Value(tables)
            },
            0,
        )
        assertEquals(
            listOf(
                "category",
                "change",
                "files",
                "item",
                "itemfile",
                "itemgroup",
                "logs",
                "parts",
                "preferences",
                "profile",
                "setting",
            ),
            tables,
        )
    }

    @Test
    fun foreignKeysCascade() {
        category("c1")
        group("g1", "c1")
        item("i1", "g1", "hello")
        q.deleteCategory("c1")
        assertEquals(0L, q.countGroupsInCategory("c1").executeAsOne())
        assertEquals(null, q.selectItemById("i1").executeAsOneOrNull())
    }

    @Test
    fun latestItemQueryExcludesDateItems() {
        category("c1")
        group("g1", "c1")
        item("i1", "g1", "older")
        item("i2", "g1", "date", type = 170_000)
        assertEquals("i1", q.selectLatestItemInGroup("g1").executeAsOne().id)
    }

    @Test
    fun sidebarUnionIncludesRootCategoriesAndDndGroupsOrderedByPosition() {
        category("c1", title = "Normal", position = 10)
        category("dnd", title = "DND", position = 0)
        group("g1", "dnd", title = "Inbox")
        val rows = q.selectCategoryGroups().executeAsList()
        assertEquals(listOf("g1", "c1"), rows.map { it.id })
        assertEquals(2L, q.countCategoryGroups().executeAsOne())
    }

    @Test
    fun ftsBackendIndexesAndSearches() {
        category("c1")
        group("g1", "c1")
        item("i1", "g1", "buy milk and bread")
        val fts = FtsManager(driver)
        val backend = fts.ensureBackend()
        if (backend == FtsBackend.PLAIN) return
        assertTrue(backend == FtsBackend.FTS5 || backend == FtsBackend.FTS4)
        val ids = fts.search(backend, fts.matchExpression(backend, listOf("milk")), 10, 0)
        assertEquals(listOf("i1"), ids)
    }

    @Test
    fun theConfiguredPragmasAreSet() {
        assertEquals(1L, pragma(driver, "foreign_keys")?.toLong())
        assertEquals("5000", pragma(driver, "busy_timeout"))
    }

    @Test
    fun aFileDatabaseRunsInWal() {
        val file = File.createTempFile("notesafe", ".db")
        file.delete()
        val fileDriver = JvmDriverFactory(file.path).create()
        try {
            assertEquals("wal", pragma(fileDriver, "journal_mode")?.lowercase())
        } finally {
            fileDriver.close()
            file.delete()
        }
    }

    private fun pragma(driver: SqlDriver, name: String): String? {
        var value: String? = null
        driver.executeQuery(
            null,
            "PRAGMA $name",
            { c ->
                if (c.next().value) value = c.getString(0)
                QueryResult.Value(Unit)
            },
            0,
        )
        return value
    }

    @Test
    fun preferenceUpsertOverwrites() {
        q.insertPreference("has_encryption_keys", "no")
        q.insertPreference("has_encryption_keys", "yes")
        assertEquals("yes", q.selectPreferenceById("has_encryption_keys").executeAsOne().value_)
    }
}
