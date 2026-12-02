package com.sudiplun.notes.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.core.SyncState
import com.sudiplun.notes.database.NoteSafeDatabase
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SqlDelightStoreTest {
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var database: NoteSafeDatabase
    private lateinit var store: SqlDelightLocalRowStore
    private lateinit var queries: com.sudiplun.notes.database.NotesQueries

    @BeforeTest
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        NoteSafeDatabase.Schema.create(driver)
        database = NoteSafeDatabase(driver)
        queries = database.notesQueries
        store = SqlDelightLocalRowStore(database)
    }

    @AfterTest
    fun tearDown() = driver.close()

    private fun categoryRow(
        id: String = "cat1",
        title: String = "Work",
        updatedAt: Int = 1,
        thumbnail: String? = null,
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
        put("thumbnail", thumbnail)
    }

    private fun groupRow(
        id: String = "g1",
        categoryId: String = "cat1",
        title: String = "Notes",
        updatedAt: Int = 1,
    ) = buildJsonObject {
        put("id", id)
        put("category_id", categoryId)
        put("title", title)
        put("pinned", 0)
        put("position", 0)
        put("archived_at", 0)
        put("color", "#445566")
        put("at", 1)
        put("updated_at", updatedAt)
        put("data", JsonNull)
        put("state", 0)
    }

    private fun itemRow(
        id: String = "item1",
        groupId: String = "g1",
        text: String = "hello",
        updatedAt: Int = 1,
        type: Int = 100_000,
        data: String? = null,
    ) = buildJsonObject {
        put("id", id)
        put("group_id", groupId)
        put("text", text)
        put("starred", 0)
        put("pinned", 0)
        put("archived_at", 0)
        put("type", type)
        if (data == null) put("data", JsonNull) else put("data", data)
        put("at", 1)
        put("updated_at", updatedAt)
        put("state", 0)
    }

    @Test
    fun categoryUpsertInsertsThenAppliesLastWriterWins() = runTest {
        store.upsertFromServer("category", "cat1", categoryRow(title = "Work"), false)
        assertEquals("Work", queries.selectCategoryById("cat1").executeAsOne().title)

        // Older row is ignored.
        store.upsertFromServer("category", "cat1", categoryRow(title = "Old", updatedAt = 0), false)
        assertEquals("Work", queries.selectCategoryById("cat1").executeAsOne().title)

        // Newer row wins.
        store.upsertFromServer("category", "cat1", categoryRow(title = "New", updatedAt = 2), false)
        assertEquals("New", queries.selectCategoryById("cat1").executeAsOne().title)
    }

    @Test
    fun newerCategoryUpdateKeepsExistingThumbnail() = runTest {
        queries.insertCategory(
            id = "cat1",
            profile_id = null,
            title = "Work",
            color = "#112233",
            position = 0,
            archived_at = 0,
            at = 1,
            state = 0,
            updated_at = 1,
            thumbnail = "b2xkLXRodW1i",
        )

        // The map row never carries the thumbnail.
        store.upsertFromServer("category", "cat1", categoryRow(updatedAt = 2), false)

        val row = queries.selectCategoryById("cat1").executeAsOne()
        assertEquals("b2xkLXRodW1i", row.thumbnail)
        assertEquals(2L, row.updated_at)
    }

    @Test
    fun categoryDeleteCascadesGroupsAndItems() = runTest {
        store.upsertFromServer("category", "cat1", categoryRow(), false)
        store.upsertFromServer("itemgroup", "g1", groupRow(), false)
        store.upsertFromServer("item", "item1", itemRow(), false)

        store.deleteFromServer("category", "cat1")

        assertNull(queries.selectCategoryById("cat1").executeAsOneOrNull())
        assertNull(queries.selectGroupById("g1").executeAsOneOrNull())
        assertNull(queries.selectItemById("item1").executeAsOneOrNull())
    }

    @Test
    fun itemWithUnknownGroupGetsDndPlaceholderGroup() = runTest {
        store.upsertFromServer("item", "item1", itemRow(groupId = "missing"), false)

        val placeholder = assertNotNull(queries.selectGroupById("missing").executeAsOneOrNull())
        val dnd = assertNotNull(queries.selectCategoryByTitle("DND").executeAsOneOrNull())
        assertEquals(dnd.id, placeholder.category_id)
        assertEquals(0L, placeholder.updated_at)

        val item = assertNotNull(queries.selectItemById("item1").executeAsOneOrNull())
        assertEquals(SyncState.DOWNLOADED.value.toLong(), item.state)
    }

    @Test
    fun realGroupReplacesPlaceholderWhenItArrives() = runTest {
        store.upsertFromServer("item", "item1", itemRow(groupId = "g1"), false)
        store.upsertFromServer("category", "cat1", categoryRow(), false)
        store.upsertFromServer("itemgroup", "g1", groupRow(title = "Real", updatedAt = 10), false)

        val group = assertNotNull(queries.selectGroupById("g1").executeAsOneOrNull())
        assertEquals("Real", group.title)
        assertEquals("cat1", group.category_id)
        assertEquals(10L, group.updated_at)
    }

    @Test
    fun groupWithUnknownCategoryFallsBackToDnd() = runTest {
        store.upsertFromServer("itemgroup", "g1", groupRow(categoryId = "does-not-exist"), false)

        val group = assertNotNull(queries.selectGroupById("g1").executeAsOneOrNull())
        val dnd = assertNotNull(queries.selectCategoryByTitle("DND").executeAsOneOrNull())
        assertEquals(dnd.id, group.category_id)
    }

    @Test
    fun itemDataPathIsRewrittenAndExistingFileRegistered() = runTest {
        val store = SqlDelightLocalRowStore(database, fakeMediaPaths(fileExists = true))
        val data = mediaData("/remote/pic.png", "pic.png", "image/png")

        store.upsertFromServer("item", "item1", itemRow(groupId = "g1", data = data), false)

        val item = assertNotNull(queries.selectItemById("item1").executeAsOneOrNull())
        val parsed = Json.parseToJsonElement(item.data_!!) as JsonObject
        assertEquals(
            "/docs/image/pic.png",
            parsed["path"]!!.jsonPrimitive.content,
        )
        // Other data fields survive the rewrite.
        assertEquals("pic.png", parsed["name"]!!.jsonPrimitive.content)

        val file = assertNotNull(queries.selectItemFileById("item1").executeAsOneOrNull())
        assertEquals("pic.png", file.hash)
    }

    @Test
    fun missingLocalFileRewritesPathButDoesNotRegisterItemFile() = runTest {
        val store = SqlDelightLocalRowStore(database, fakeMediaPaths(fileExists = false))
        val data = mediaData("/remote/video.mp4", "video.mp4", "video/mp4")

        store.upsertFromServer("item", "item1", itemRow(groupId = "g1", data = data), false)

        val item = assertNotNull(queries.selectItemById("item1").executeAsOneOrNull())
        val parsed = Json.parseToJsonElement(item.data_!!) as JsonObject
        assertEquals("/docs/video/video.mp4", parsed["path"]!!.jsonPrimitive.content)
        assertNull(queries.selectItemFileById("item1").executeAsOneOrNull())
    }

    @Test
    fun withoutResolverItemDataIsLeftAlone() = runTest {
        val data = mediaData("/remote/pic.png", "pic.png", "image/png")
        store.upsertFromServer("item", "item1", itemRow(groupId = "g1", data = data), false)

        val item = assertNotNull(queries.selectItemById("item1").executeAsOneOrNull())
        val parsed = Json.parseToJsonElement(item.data_!!) as JsonObject
        assertEquals("/remote/pic.png", parsed["path"]!!.jsonPrimitive.content)
        assertNull(queries.selectItemFileById("item1").executeAsOneOrNull())
    }

    private fun mediaData(path: String, name: String, mime: String): String =
        buildJsonObject {
            put("path", path)
            put("name", name)
            put("mime", mime)
            put("size", 10)
        }.toString()

    private fun fakeMediaPaths(fileExists: Boolean) = object : LocalMediaPaths {
        override suspend fun filePath(mimeDirectory: String, fileName: String): String =
            "/docs/$mimeDirectory/$fileName"

        override suspend fun exists(path: String): Boolean = fileExists
    }

    @Test
    fun preferencesRoundTrip() = runTest {
        val prefs = SqlDelightSyncPreferences(database)
        assertNull(prefs.get(SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT))

        prefs.put(SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT, "2026-12-02T00:00:00Z")
        prefs.put(SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT, "2026-12-03T00:00:00Z")
        assertEquals("2026-12-03T00:00:00Z", prefs.get(SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT))

        prefs.delete(SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT)
        assertNull(prefs.get(SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT))
    }
}
