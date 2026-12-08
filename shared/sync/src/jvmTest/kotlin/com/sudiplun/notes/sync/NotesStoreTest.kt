package com.sudiplun.notes.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.core.ContactData
import com.sudiplun.notes.core.ContactEntry
import com.sudiplun.notes.core.ContactInfo
import com.sudiplun.notes.core.FtsBackend
import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.MediaData
import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.core.model.GroupData
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.database.ChangeQueue
import com.sudiplun.notes.database.FtsManager
import com.sudiplun.notes.database.NoteSafeDatabase
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class NotesStoreTest {
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var database: NoteSafeDatabase
    private lateinit var queue: ChangeQueue
    private lateinit var preferences: SyncPreferences
    private val crypto = CryptoService()
    private val masterKey = ByteArray(32) { it.toByte() }
    private val session = SyncSession("user-1", "device-1", masterKey)

    private var sessionActive: Boolean = true
    private var syncs = 0
    private var clock = 1_000L

    @AfterTest fun tearDown() = driver.close()

    private fun store(
        dispatcher: CoroutineDispatcher = Dispatchers.Default,
        withFts: Boolean = true,
        mediaPaths: LocalMediaPaths? = null,
        files: LocalFileSystem? = null,
    ): NotesStore {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        NoteSafeDatabase.Schema.create(driver)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        database = NoteSafeDatabase(driver)
        queue = ChangeQueue(database)
        preferences = SqlDelightSyncPreferences(database)
        val fts = FtsManager(driver)
        val backend = if (withFts) fts.ensureBackend() else FtsBackend.PLAIN
        return NotesStore(
            database = database,
            changes = queue,
            enqueuer = ChangeEnqueuer(crypto),
            preferences = preferences,
            session = { if (sessionActive) session else null },
            onChanged = { syncs++ },
            now = { clock++ },
            queryDispatcher = dispatcher,
            fts = if (withFts) fts else null,
            ftsBackend = backend,
            mediaPaths = mediaPaths,
            files = files,
        )
    }

    private suspend fun keysReady() {
        preferences.put(SyncPreferenceKeys.HAS_ENCRYPTION_KEYS, "yes")
    }

    private fun changeRow(id: String) = assertNotNull(queue.get("user-1|$id"))

    private fun plaintext(id: String): JsonObject {
        val row = changeRow(id)
        val json = Json.parseToJsonElement(row.data) as JsonObject

        fun field(name: String) = json[name]!!.jsonPrimitive.content
        val cipher =
            com.sudiplun.notes.crypto.ChangeCipher(
                cipherText = field("cipher_text"),
                cipherNonce = field("cipher_nonce"),
                keyCipher = field("key_cipher"),
                keyNonce = field("key_nonce"),
            )
        return Json.parseToJsonElement(crypto.decryptChange(cipher, masterKey).decodeToString())
            as JsonObject
    }

    @Test
    fun createCategoryStoresRowAndQueuesChange() = runTest {
        val notes = store()
        keysReady()

        val category = notes.createCategory("Work")

        assertEquals(
            "Work",
            database.notesQueries.selectCategoryById(category.id!!).executeAsOne().title,
        )
        val plain = plaintext(category.id!!)
        assertEquals("category", plain["table"]!!.jsonPrimitive.content)
        assertEquals("Work", plain["title"]!!.jsonPrimitive.content)
        assertEquals(category.updatedAt, plain["updated_at"]!!.jsonPrimitive.content.toLong())
        assertEquals(1, syncs, "a queued change must schedule a sync")
    }

    @Test
    fun noSessionKeepsTheRowLocal() = runTest {
        val notes = store()
        keysReady()
        sessionActive = false

        val category = notes.createCategory("Local only")

        assertEquals(1, database.notesQueries.selectAllCategories().executeAsList().size)
        assertEquals(0L, queue.count())
        assertEquals(0, syncs)
    }

    @Test
    fun noEncryptionKeysKeepsTheRowLocal() = runTest {
        val notes = store()

        notes.createCategory("Before onboarding")

        assertEquals(1, database.notesQueries.selectAllCategories().executeAsList().size)
        assertEquals(0L, queue.count())
    }

    @Test
    fun groupsComeBackInPositionOrder() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")

        notes.createGroup(category.id!!, "First")
        notes.createGroup(category.id!!, "Second")

        assertEquals(listOf("First", "Second"), notes.groups(category.id!!).map { it.title })
    }

    @Test
    fun createGroupCanStartWithDateTimeOff() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")

        val group = notes.createGroup(category.id!!, "Notes", showDateTime = false)

        assertFalse(GroupData.showDateTime(group.data))
    }

    @Test
    fun setGroupDateTimeTogglesTheSettingAndQueuesAGroupChange() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")

        notes.setGroupDateTime(group.id!!, false)
        val off = notes.groups(category.id!!).single()
        assertFalse(GroupData.showDateTime(off.data))
        assertEquals("itemgroup", plaintext(off.id!!)["table"]!!.jsonPrimitive.content)

        notes.setGroupDateTime(group.id!!, true)
        val on = notes.groups(category.id!!).single()
        assertTrue(GroupData.showDateTime(on.data))
    }

    @Test
    fun updateGroupWritesTitleCategoryAndColorAndQueuesAGroupChange() = runTest {
        val notes = store()
        keysReady()
        val work = notes.createCategory("Work")
        val home = notes.createCategory("Home")
        val group = notes.createGroup(work.id!!, "Notes")

        notes.updateGroup(
            groupId = group.id!!,
            title = "Shopping",
            categoryId = home.id!!,
            color = "#FF9800",
            data = null,
        )

        assertTrue(notes.groups(work.id!!).isEmpty())
        val moved = notes.groups(home.id!!).single()
        assertEquals("Shopping", moved.title)
        assertEquals("#FF9800", moved.color)
        val plain = plaintext(moved.id!!)
        assertEquals("itemgroup", plain["table"]!!.jsonPrimitive.content)
        assertEquals("Shopping", plain["title"]!!.jsonPrimitive.content)
        assertEquals(home.id!!, plain["category_id"]!!.jsonPrimitive.content)
        assertEquals("#FF9800", plain["color"]!!.jsonPrimitive.content)
    }

    @Test
    fun updateGroupNeedsATitle() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")

        assertFailsWith<IllegalArgumentException> {
            notes.updateGroup(group.id!!, "  ", category.id!!, "#00BCD4", null)
        }
    }

    @Test
    fun itemsComeBackNewestFirst() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")

        notes.createItem(group.id!!, "older")
        notes.createItem(group.id!!, "newer")
        notes.createItem(group.id!!, "newest")

        assertEquals(listOf("newest", "newer", "older"), notes.items(group.id!!).map { it.text })
    }

    @Test
    fun createItemQueuesAnItemChange() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")

        val item = notes.createItem(group.id!!, "buy milk")

        val plain = plaintext(item.id!!)
        assertEquals("item", plain["table"]!!.jsonPrimitive.content)
        assertEquals("buy milk", plain["text"]!!.jsonPrimitive.content)
        assertEquals(ItemType.TEXT.value, plain["type"]!!.jsonPrimitive.int)
        assertEquals(group.id, plain["group_id"]!!.jsonPrimitive.content)
    }

    @Test
    fun categoriesHideDndAndArchived() = runTest {
        val notes = store()
        val visible = notes.createCategory("Work")
        val archived = notes.createCategory("Done")
        val now = 50L
        database.notesQueries.insertCategory(
            id = "dnd",
            profile_id = null,
            title = NotesStore.DND,
            color = "#ffffff",
            position = 99,
            archived_at = 0,
            at = now,
            state = 0,
            updated_at = now,
            thumbnail = null,
        )
        database.notesQueries.updateCategory(
            profile_id = null,
            title = "Done",
            color = archived.color,
            position = 9_000,
            archived_at = 1,
            at = now,
            state = 0,
            updated_at = now,
            thumbnail = null,
            id = archived.id!!,
        )

        assertEquals(listOf("Work"), notes.categories().map { it.title })
        assertEquals(visible.id, notes.categories().single().id)
    }

    @Test
    fun categoriesUseTheNextPaletteColor() = runTest {
        val notes = store()
        val first = notes.createCategory("One")
        val second = notes.createCategory("Two")

        assertEquals(NotesStore.COLORS[0], first.color)
        assertEquals(NotesStore.COLORS[1], second.color)
        assertEquals(0, first.position)
        assertEquals(-1_000, second.position)
    }

    @Test
    fun newerCategoriesAndDndGroupsAppearAtTopOfHomeEntries() = runTest {
        val notes = store()
        val first = notes.createCategory("First")
        val dnd = notes.dndCategory()
        val dndGroup = notes.createGroup(dnd.id!!, "Quick")
        val second = notes.createCategory("Second")

        assertEquals(listOf(second.id, dndGroup.id, first.id), notes.homeEntries().map { it.id })
    }

    @Test
    fun createItemWithReplyStoresReplyMetadata() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val original = notes.createItem(group.id!!, "Original note")
        val reply =
            notes.createItem(
                group.id!!,
                "Follow up",
                replyTo = com.sudiplun.notes.core.model.ReplyData(original.id!!, original.text),
            )

        val parsed = com.sudiplun.notes.core.model.ReplyData.parse(reply.data)
        assertEquals(original.id, parsed?.id)
        assertEquals("Original note", parsed?.text)
    }

    @Test
    fun updateItemRewritesTheTextAndQueuesTheChange() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val item = notes.createItem(group.id!!, "buy milk")

        val updated = notes.updateItem(item.id!!, "buy oat milk")

        assertEquals("buy oat milk", updated!!.text)
        assertTrue(updated.updatedAt > item.updatedAt)
        assertEquals(
            "buy oat milk",
            database.notesQueries.selectItemById(item.id!!).executeAsOne().text,
        )
        val plain = plaintext(item.id!!)
        assertEquals("buy oat milk", plain["text"]!!.jsonPrimitive.content)
        assertEquals(updated.updatedAt, plain["updated_at"]!!.jsonPrimitive.content.toLong())
    }

    @Test
    fun anUnsyncedUpdateKeepsUpdatedAt() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val item = notes.createItem(group.id!!, "buy milk")
        val changesBefore = queue.count()
        val updatedAtBefore = item.updatedAt

        val updated = notes.updateItem(item.id!!, "buy oat milk", pushToSync = false)

        assertEquals("buy oat milk", updated!!.text)
        assertEquals(updatedAtBefore, updated.updatedAt)
        assertEquals(changesBefore, queue.count(), "an internal update must not queue a change")
    }

    @Test
    fun deleteItemRemovesTheRowAndQueuesTheDelete() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val item = notes.createItem(group.id!!, "buy milk")

        val deleted = notes.deleteItem(item.id!!)

        assertEquals("buy milk", deleted!!.text)
        assertNull(database.notesQueries.selectItemById(item.id!!).executeAsOneOrNull())
        val row = changeRow(item.id!!)
        assertEquals(SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL.value, row.type)
        val plain = plaintext(item.id!!)
        assertEquals("item", plain["table"]!!.jsonPrimitive.content)
        assertEquals(1, plain["deleted"]!!.jsonPrimitive.int)
    }

    @Test
    fun aNoteBecomesATaskAndCompletes() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val item = notes.createItem(group.id!!, "buy milk")

        val task = notes.setItemType(item.id!!, ItemType.TASK)

        assertEquals(ItemType.TASK, task!!.type)
        assertTrue(task.updatedAt > item.updatedAt)
        assertEquals(
            ItemType.TASK.value.toLong(),
            database.notesQueries.selectItemById(item.id!!).executeAsOne().type,
        )
        assertEquals(ItemType.TASK.value, plaintext(item.id!!)["type"]!!.jsonPrimitive.int)

        val done = notes.setItemCompleted(item.id!!, true)

        assertEquals(ItemType.COMPLETED_TASK, done!!.type)
        assertEquals(
            ItemType.COMPLETED_TASK.value.toLong(),
            database.notesQueries.selectItemById(item.id!!).executeAsOne().type,
        )
        assertEquals(
            ItemType.COMPLETED_TASK.value,
            plaintext(item.id!!)["type"]!!.jsonPrimitive.int,
        )
    }

    @Test
    fun starPinAndArchiveRewriteTheirColumnsAndQueueThem() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val item = notes.createItem(group.id!!, "buy milk")

        assertTrue(notes.setItemStarred(item.id!!, true)!!.starred == 1)
        assertTrue(notes.setItemPinned(item.id!!, true)!!.pinned == 1)
        val archived = notes.archiveItem(item.id!!)

        assertTrue(archived!!.archivedAt > 0)
        val row = database.notesQueries.selectItemById(item.id!!).executeAsOne()
        assertEquals(1L, row.starred)
        assertEquals(1L, row.pinned)
        assertEquals(archived.archivedAt, row.archived_at)
        assertEquals(emptyList(), notes.items(group.id!!), "archived notes leave the group")

        val plain = plaintext(item.id!!)
        assertEquals(1, plain["starred"]!!.jsonPrimitive.int)
        assertEquals(1, plain["pinned"]!!.jsonPrimitive.int)
        assertEquals(archived.archivedAt, plain["archived_at"]!!.jsonPrimitive.long)
    }

    @Test
    fun starredAndArchivedListsComeFromTheirColumns() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val starred = notes.createItem(group.id!!, "starred")
        val trashed = notes.createItem(group.id!!, "trashed")
        notes.createItem(group.id!!, "plain")

        notes.setItemStarred(starred.id!!, true)
        notes.archiveItem(trashed.id!!)

        assertEquals(listOf("starred"), notes.starredItems().map { it.text })
        assertEquals(listOf("trashed"), notes.archivedItems().map { it.text })
        assertEquals(
            listOf("plain", "starred"),
            notes.items(group.id!!).map { it.text },
            "only archiving takes a note out of the group, starring does not",
        )
    }

    @Test
    fun restorePutsANoteBackInItsGroup() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val item = notes.createItem(group.id!!, "buy milk")
        val archived = notes.archiveItem(item.id!!)!!

        val restored = notes.restoreItem(item.id!!)

        assertEquals(0L, restored!!.archivedAt)
        assertTrue(restored.updatedAt > archived.updatedAt)
        assertEquals(listOf("buy milk"), notes.items(group.id!!).map { it.text })
        assertEquals(emptyList(), notes.archivedItems())
        val plain = plaintext(item.id!!)
        assertEquals(0L, plain["archived_at"]!!.jsonPrimitive.long)
        assertEquals(restored.updatedAt, plain["updated_at"]!!.jsonPrimitive.content.toLong())
    }

    @Test
    fun searchFindsNotesNewestFirst() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        notes.createItem(group.id!!, "buy milk")
        notes.createItem(group.id!!, "call mom")
        notes.createItem(group.id!!, "milk and eggs")

        assertEquals(listOf("milk and eggs", "buy milk"), notes.search("milk").map { it.text })
        assertEquals(emptyList(), notes.search("  "), "a blank query lists nothing")
        assertEquals(emptyList(), notes.search("nothing"))
    }

    @Test
    fun searchFollowsEditsAndDeletes() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val item = notes.createItem(group.id!!, "buy milk")

        notes.updateItem(item.id!!, "call mom")
        assertEquals(listOf("call mom"), notes.search("mom").map { it.text })
        assertEquals(emptyList(), notes.search("milk").map { it.text })

        notes.deleteItem(item.id!!)
        assertEquals(emptyList(), notes.search("mom"))
    }

    @Test
    fun searchFallsBackToLikeWithoutFts() = runTest {
        val notes = store(withFts = false)
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        notes.createItem(group.id!!, "buy milk")

        assertEquals(listOf("buy milk"), notes.search("milk").map { it.text })
    }

    @Test
    fun recentItemsFollowTheLastEdit() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val first = notes.createItem(group.id!!, "first")
        notes.createItem(group.id!!, "second")
        notes.createItem(group.id!!, "third")

        assertEquals(listOf("third", "second", "first"), notes.recentItems().map { it.text })

        notes.updateItem(first.id!!, "first, edited")

        assertEquals("first, edited", notes.recentItems().first().text)
    }

    @Test
    fun recentItemsSkipTheTrash() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val item = notes.createItem(group.id!!, "buy milk")

        notes.archiveItem(item.id!!)

        assertEquals(emptyList(), notes.recentItems())
    }

    @Test
    fun dndGroupsLiveUnderTheHiddenCategory() = runTest {
        val notes = store()

        val dnd = notes.dndCategory()

        assertEquals(NotesStore.DND, dnd.title)
        assertEquals(emptyList(), notes.dndGroups())
        assertEquals(
            emptyList(),
            notes.categories().map { it.title },
            "the DND category stays hidden on the home list",
        )

        notes.createGroup(dnd.id!!, "Quick notes")
        assertEquals(listOf("Quick notes"), notes.dndGroups().map { it.title })
    }

    @Test
    fun freshInstallSeedsTheDefaultContent() = runTest {
        val notes = store()
        keysReady()

        val seeded =
            notes.seedDefaults(
                notesGroupTitle = "Notes",
                welcomeText = "Welcome!",
                tasksCategoryTitle = "Tasks",
                fitnessGroupTitle = "Fitness",
                tasks = listOf("Morning workout", "Meditate", "Water", "Steps"),
            )

        assertTrue(seeded)
        val dnd = notes.dndCategory()
        assertEquals(NotesStore.DND, dnd.title)
        assertEquals(listOf("Notes"), notes.dndGroups().map { it.title })
        assertEquals(
            listOf("Welcome!"),
            notes.items(notes.dndGroups().single().id!!).map { it.text },
        )

        val tasks = notes.categories().single()
        assertEquals("Tasks", tasks.title)
        assertEquals(NotesStore.COLORS[4], tasks.color)
        assertEquals(4, tasks.position)
        val fitness = notes.groups(tasks.id!!).single()
        assertEquals("Fitness", fitness.title)
        assertEquals(
            setOf("Morning workout", "Meditate", "Water", "Steps"),
            notes.items(fitness.id!!).map { it.text }.toSet(),
        )
        assertTrue(notes.items(fitness.id!!).all { it.type == ItemType.TASK })
        assertEquals(0L, queue.count(), "the seed is local, like Flutter's")
    }

    @Test
    fun seedDefaultsRunsOnlyOnce() = runTest {
        val notes = store()

        suspend fun seed() =
            notes.seedDefaults(
                notesGroupTitle = "Notes",
                welcomeText = "Welcome!",
                tasksCategoryTitle = "Tasks",
                fitnessGroupTitle = "Fitness",
                tasks = emptyList(),
            )

        assertTrue(seed())
        assertTrue(!seed(), "the preference marker stops a second seed")
        assertEquals(2, notes.homeEntries().size)
    }

    private class FakeFiles : LocalFileSystem {
        val data = mutableMapOf<String, ByteArray>()

        override suspend fun read(path: String): ByteArray? = data[path]

        override suspend fun write(path: String, bytes: ByteArray) {
            data[path] = bytes
        }

        override suspend fun exists(path: String): Boolean = path in data

        override suspend fun delete(path: String) {
            data.remove(path)
        }
    }

    private val mediaPaths =
        object : LocalMediaPaths {
            override suspend fun filePath(mimeDirectory: String, fileName: String): String =
                "/docs/$mimeDirectory/$fileName"

            override suspend fun exists(path: String): Boolean = path.startsWith("/docs/")
        }

    @Test
    fun imageNoteCopiesItsFileAndQueuesTheMediaChange() = runTest {
        val files = FakeFiles()
        files.data["/tmp/cat.png"] = byteArrayOf(1, 2, 3, 4)
        val notes = store(mediaPaths = mediaPaths, files = files)
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Cats")
        val thumbnail = byteArrayOf(9, 9, 9)
        val intake = MediaFileIntake(mediaPaths, files, thumbnails = { thumbnail })

        val media = assertNotNull(intake.prepare("/tmp/cat.png"))
        assertEquals(ItemType.IMAGE, media.type)
        assertEquals("image/png", media.mime)
        assertEquals(4L, media.size)
        assertEquals("/docs/image/${media.fileName}", media.path)
        assertTrue(files.data.containsKey(media.path), "the file is copied into media")

        val item = notes.createMediaItem(group.id!!, media)

        assertEquals(ItemType.IMAGE, item.type)
        assertEquals(thumbnail.toList(), item.thumbnail?.toList())
        val stored = database.notesQueries.selectItemById(item.id!!).executeAsOne()
        assertEquals(ItemType.IMAGE.value.toLong(), stored.type)
        assertEquals(
            1,
            database.notesQueries.selectItemIdsByHash(media.fileName).executeAsList().count(),
        )
        val plain = plaintext(item.id!!)
        assertEquals("item", plain["table"]!!.jsonPrimitive.content)
        assertTrue(plain["data"]!!.jsonPrimitive.content.contains(media.fileName))
        assertEquals(1, plain["thumbnail"]!!.jsonPrimitive.int, "the thumbnail is pushed")
    }

    @Test
    fun deletingTheOnlyNoteUsingAFileRemovesIt() = runTest {
        val files = FakeFiles()
        files.data["/tmp/cat.png"] = byteArrayOf(1, 2, 3, 4)
        val notes = store(mediaPaths = mediaPaths, files = files)
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Cats")
        val intake = MediaFileIntake(mediaPaths, files)
        val media = assertNotNull(intake.prepare("/tmp/cat.png"))
        val item = notes.createMediaItem(group.id!!, media)

        notes.deleteItem(item.id!!)

        assertTrue(!files.data.containsKey(media.path), "the unshared file is deleted")
        assertEquals(2, plaintext(item.id!!)["deleted"]!!.jsonPrimitive.int)
    }

    @Test
    fun deletingOneOfTwoNotesUsingAFileKeepsIt() = runTest {
        val files = FakeFiles()
        files.data["/tmp/cat.png"] = byteArrayOf(1, 2, 3, 4)
        val notes = store(mediaPaths = mediaPaths, files = files)
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Cats")
        val intake = MediaFileIntake(mediaPaths, files)
        val first = notes.createMediaItem(group.id!!, assertNotNull(intake.prepare("/tmp/cat.png")))
        val second =
            notes.createMediaItem(group.id!!, assertNotNull(intake.prepare("/tmp/cat.png")))
        val name = MediaData.parse(second.data)!!.name!!

        notes.deleteItem(first.id!!)

        assertTrue(files.data.containsKey("/docs/image/$name"), "the shared file stays")
        assertEquals(1, plaintext(first.id!!)["deleted"]!!.jsonPrimitive.int)
        assertEquals(1, database.notesQueries.selectItemIdsByHash(name).executeAsList().count())
    }

    @Test
    fun pushLocalContentQueuesTheSeedOnce() = runTest {
        val notes = store()
        notes.seedDefaults(
            notesGroupTitle = "Notes",
            welcomeText = "Welcome!",
            tasksCategoryTitle = "Tasks",
            fitnessGroupTitle = "Fitness",
            tasks = listOf("A", "B", "C", "D"),
        )
        assertEquals(0L, queue.count())

        keysReady()
        assertTrue(notes.pushLocalContent())
        assertEquals(9L, queue.count())
        assertEquals("yes", preferences.get(SyncPreferenceKeys.PUSHED_LOCAL_CONTENT_FOR_SYNC))

        assertTrue(!notes.pushLocalContent(), "the marker stops a second push")
        assertEquals(9L, queue.count(), "no rows are re-encrypted")
    }

    @Test
    fun seedDefaultsLeavesExistingContentAlone() = runTest {
        val notes = store()
        notes.createCategory("Work")

        val seeded =
            notes.seedDefaults(
                notesGroupTitle = "Notes",
                welcomeText = "Welcome!",
                tasksCategoryTitle = "Tasks",
                fitnessGroupTitle = "Fitness",
                tasks = emptyList(),
            )

        assertTrue(!seeded)
        assertEquals(listOf("Work"), notes.categories().map { it.title })
        assertEquals(emptyList(), notes.dndGroups())
    }

    @Test
    fun homeEntriesInterleaveDndGroupsByPosition() = runTest {
        val notes = store()
        val work = notes.createCategory("Work")
        notes.createGroup(work.id!!, "Notes")
        val dnd = notes.dndCategory()
        database.notesQueries.insertGroup(
            id = "home-group",
            category_id = dnd.id!!,
            title = "Quick notes",
            pinned = 0,
            position = -5,
            archived_at = 0,
            color = "#ffffff",
            at = 1,
            updated_at = 1,
            thumbnail = null,
            data_ = null,
            state = 0,
        )

        val entries = notes.homeEntries()

        assertEquals(listOf("Quick notes", "Work"), entries.map { it.title })
        assertTrue(entries.first() is NotesStore.HomeEntry.GroupEntry)
        assertTrue(entries.last() is NotesStore.HomeEntry.CategoryEntry)
    }

    @Test
    fun homeEntriesFlowSeesANewHomeLevelGroup() = runTest {
        val notes = store(StandardTestDispatcher(testScheduler))
        val emissions = mutableListOf<List<String>>()
        val job = launch {
            notes.homeEntriesFlow().collect { rows -> emissions += rows.map { it.title } }
        }
        advanceUntilIdle()
        assertEquals(emptyList<String>(), emissions.first())

        val dnd = notes.dndCategory()
        notes.createGroup(dnd.id!!, "Quick notes")
        advanceUntilIdle()

        assertEquals(listOf("Quick notes"), emissions.last())
        job.cancel()
    }

    @Test
    fun categoriesFlowEmitsWhenARowIsWritten() = runTest {
        val notes = store(StandardTestDispatcher(testScheduler))
        val emissions = mutableListOf<List<String>>()
        val job = launch {
            notes.categoriesFlow().collect { rows -> emissions += rows.map { it.title } }
        }
        advanceUntilIdle()
        assertEquals(emptyList<String>(), emissions.first())

        notes.createCategory("Work")
        advanceUntilIdle()

        assertEquals(listOf("Work"), emissions.last())
        job.cancel()
    }

    @Test
    fun itemsFlowSeesAnEdit() = runTest {
        val notes = store(StandardTestDispatcher(testScheduler))
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val item = notes.createItem(group.id!!, "one")
        val emissions = mutableListOf<List<String>>()
        val job = launch {
            notes.itemsFlow(group.id!!).collect { rows -> emissions += rows.map { it.text } }
        }
        advanceUntilIdle()

        notes.updateItem(item.id!!, "two")
        advanceUntilIdle()

        assertEquals(listOf("two"), emissions.last())
        job.cancel()
    }

    @Test
    fun locationNoteStoresCoordinatesWithoutAFile() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Places")

        val item = notes.createLocationItem(group.id!!, 51.5, -0.12)

        assertEquals(ItemType.LOCATION, item.type)
        assertEquals("DND|#location", item.text)
        assertNull(item.thumbnail)
        val plain = plaintext(item.id!!)
        assertEquals("item", plain["table"]!!.jsonPrimitive.content)
        val data = Json.parseToJsonElement(plain["data"]!!.jsonPrimitive.content).jsonObject
        assertEquals(51.5, data["lat"]!!.jsonPrimitive.double)
        assertEquals(-0.12, data["lng"]!!.jsonPrimitive.double)
        assertEquals(0, plain["thumbnail"]!!.jsonPrimitive.int)
        assertEquals(3L, queue.count())
    }

    @Test
    fun contactNoteStoresItsNameDetailsAndPhoto() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "People")
        val photo = byteArrayOf(7, 7)

        val item =
            notes.createContactItem(
                group.id!!,
                ContactEntry(
                    id = "contact-1",
                    displayName = "Ada Lovelace",
                    firstName = "Ada",
                    lastName = "Lovelace",
                    phones = listOf("555-0100", "555-0101"),
                    emails = listOf("ada@example.com"),
                    addresses = listOf("12 St James's Square"),
                    photoThumbnail = photo,
                ),
            )

        assertEquals(ItemType.CONTACT, item.type)
        assertEquals("DND|#contact|Ada Lovelace|Ada|Lovelace|555-0100|555-0101", item.text)
        assertEquals(photo.toList(), item.thumbnail?.toList())
        val plain = plaintext(item.id!!)
        val data = Json.parseToJsonElement(plain["data"]!!.jsonPrimitive.content).jsonObject
        assertEquals("Ada Lovelace", data["name"]!!.jsonPrimitive.content)
        assertEquals("Ada", data["first"]!!.jsonPrimitive.content)
        assertEquals("Lovelace", data["last"]!!.jsonPrimitive.content)
        assertEquals(2, data["phones"]!!.jsonArray.size)
        assertEquals(1, data["emails"]!!.jsonArray.size)
        assertEquals(1, data["addresses"]!!.jsonArray.size)
        assertEquals(1, plain["thumbnail"]!!.jsonPrimitive.int)
        assertEquals(3L, queue.count())
    }

    @Test
    fun movingANoteRefilesItInAnotherGroup() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val source = notes.createGroup(category.id!!, "Inbox")
        val target = notes.createGroup(category.id!!, "Archive")
        val item = notes.createItem(source.id!!, "hello")
        val before = queue.count()

        val moved = notes.moveItem(item.id!!, target.id!!)

        assertEquals(target.id, moved!!.groupId)
        assertEquals(before, queue.count())
        val plain = plaintext(item.id!!)
        assertEquals(target.id, plain["group_id"]!!.jsonPrimitive.content)
        assertEquals(0, notes.items(source.id!!).size)
        assertEquals(1, notes.items(target.id!!).size)
    }

    @Test
    fun editingANoteDataQueuesTheMapChange() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "People")
        val item = notes.createItem(group.id!!, "DND|#contact|Ada")
        val data =
            """{"name":"Ada","first":"Ada","last":"Lovelace",""" +
                """"phones":[],"emails":[],"addresses":[]}"""
        val before = queue.count()

        val updated = notes.updateItemData(item.id!!, data)

        assertEquals(data, updated!!.data)
        assertEquals(before, queue.count())
        val plain = plaintext(item.id!!)
        assertEquals(data, plain["data"]!!.jsonPrimitive.content)
    }

    @Test
    fun editingAContactRewritesDataAndText() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "People")
        val item = notes.createItem(group.id!!, "DND|#contact|Ada")
        val info =
            ContactInfo(
                name = "Grace Hopper",
                firstName = "Grace",
                lastName = "Hopper",
                phones = listOf("555-0111"),
                emails = listOf("grace@example.com"),
                addresses = emptyList(),
            )
        val data = ContactData.encode(info)
        val text = ContactData.encodeText(info)
        val before = queue.count()

        val updated = notes.updateContactItem(item.id!!, data, text)

        assertEquals(data, updated!!.data)
        assertEquals(text, updated.text)
        assertEquals(before, queue.count())
        val plain = plaintext(item.id!!)
        assertEquals(data, plain["data"]!!.jsonPrimitive.content)
        assertEquals(text, plain["text"]!!.jsonPrimitive.content)
    }

    @Test
    fun videoAndAudioNotesStoreTheirMediaData() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Media")

        val video =
            notes.createMediaItem(
                group.id!!,
                PreparedMedia(
                    path = "/docs/video/hash.mp4",
                    fileName = "hash.mp4",
                    title = "movie.mp4",
                    size = 100,
                    mime = "video/mp4",
                    type = ItemType.VIDEO,
                    thumbnail = byteArrayOf(3, 3),
                    aspect = 1.5,
                    durationSeconds = 12,
                ),
            )
        val audio =
            notes.createMediaItem(
                group.id!!,
                PreparedMedia(
                    path = "/docs/audio/hash.mp3",
                    fileName = "hash.mp3",
                    title = "song.mp3",
                    size = 50,
                    mime = "audio/mpeg",
                    type = ItemType.AUDIO,
                    thumbnail = null,
                    durationSeconds = 65,
                ),
            )

        assertEquals("DND|#video|hash.mp4", video.text)
        assertEquals("DND|#audio|hash.mp3", audio.text)
        val videoData =
            Json.parseToJsonElement(plaintext(video.id!!)["data"]!!.jsonPrimitive.content)
                .jsonObject
        assertEquals(1.5, videoData["aspect"]!!.jsonPrimitive.double)
        assertEquals("00:12", videoData["duration"]!!.jsonPrimitive.content)
        assertEquals("hash.mp4", videoData["name"]!!.jsonPrimitive.content)
        assertNull(videoData["title"])
        val audioData =
            Json.parseToJsonElement(plaintext(audio.id!!)["data"]!!.jsonPrimitive.content)
                .jsonObject
        assertEquals("01:05", audioData["duration"]!!.jsonPrimitive.content)
        assertNull(audioData["aspect"])
        assertEquals(0, plaintext(audio.id!!)["thumbnail"]!!.jsonPrimitive.int)
    }

    @Test
    fun aNoteNeedsText() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")

        val failure = runCatching { notes.createItem(group.id!!, "  ") }

        assertTrue(failure.isFailure)
        assertTrue(notes.items(group.id!!).isEmpty())
        assertNull(queue.get("user-1|"))
    }

    @Test
    fun movingAGroupToTheTrashHidesItAndQueuesTheChange() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")

        val trashed = notes.archiveGroup(group.id!!)

        assertTrue(trashed!!.archivedAt > 0)
        assertTrue(notes.groups(category.id!!).isEmpty())
        assertEquals(listOf("Notes"), notes.archivedGroups().map { it.title })
        val plain = plaintext(group.id!!)
        assertEquals("itemgroup", plain["table"]!!.jsonPrimitive.content)
        assertEquals(trashed.archivedAt, plain["archived_at"]!!.jsonPrimitive.long)
        assertEquals(0, plain["deleted"]!!.jsonPrimitive.int)
    }

    @Test
    fun movingACategoryToTheTrashHidesItFromTheHomeList() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")

        val trashed = notes.archiveCategory(category.id!!)

        assertTrue(trashed!!.archivedAt > 0)
        assertTrue(notes.categories().isEmpty())
        assertTrue(notes.homeEntries().none { it.id == category.id })
        assertEquals(listOf("Work"), notes.archivedCategories().map { it.title })
        val plain = plaintext(category.id!!)
        assertEquals("category", plain["table"]!!.jsonPrimitive.content)
        assertEquals(trashed.archivedAt, plain["archived_at"]!!.jsonPrimitive.long)
    }

    @Test
    fun restoringATrashedGroupOrCategoryBringsItBack() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val item = notes.createItem(group.id!!, "one")
        notes.archiveItem(item.id!!)
        notes.archiveGroup(group.id!!)
        notes.archiveCategory(category.id!!)

        notes.restoreGroup(group.id!!)
        notes.restoreCategory(category.id!!)

        assertTrue(notes.archivedGroups().isEmpty())
        assertTrue(notes.archivedCategories().isEmpty())
        assertEquals(listOf("Notes"), notes.groups(category.id!!).map { it.title })
        assertEquals(listOf("Work"), notes.categories().map { it.title })
        assertTrue(notes.items(group.id!!).isEmpty(), "the note stays in the trash")
        assertEquals(listOf("one"), notes.archivedItems().map { it.text })
        assertEquals(0L, plaintext(group.id!!)["archived_at"]!!.jsonPrimitive.long)
        assertEquals(0L, plaintext(category.id!!)["archived_at"]!!.jsonPrimitive.long)
    }

    @Test
    fun deletingATrashedGroupCascadesToItsNotes() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val first = notes.createItem(group.id!!, "one")
        val second = notes.createItem(group.id!!, "two")
        notes.archiveGroup(group.id!!)

        assertTrue(notes.deleteGroupCascade(group.id!!))

        assertTrue(notes.archivedGroups().isEmpty())
        assertNull(database.notesQueries.selectGroupById(group.id!!).executeAsOneOrNull())
        assertNull(database.notesQueries.selectItemById(first.id!!).executeAsOneOrNull())
        assertNull(database.notesQueries.selectItemById(second.id!!).executeAsOneOrNull())
        assertEquals(1, plaintext(first.id!!)["deleted"]!!.jsonPrimitive.int)
        val groupChange = changeRow(group.id!!)
        assertEquals(SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL.value, groupChange.type)
        val plain = plaintext(group.id!!)
        assertEquals("itemgroup", plain["table"]!!.jsonPrimitive.content)
        assertEquals(1, plain["deleted"]!!.jsonPrimitive.int)
    }

    @Test
    fun deletingATrashedCategoryCascadesToGroupsAndNotes() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        val item = notes.createItem(group.id!!, "one")
        notes.archiveCategory(category.id!!)

        assertTrue(notes.deleteCategoryCascade(category.id!!))

        assertNull(database.notesQueries.selectCategoryById(category.id!!).executeAsOneOrNull())
        assertNull(database.notesQueries.selectGroupById(group.id!!).executeAsOneOrNull())
        assertNull(database.notesQueries.selectItemById(item.id!!).executeAsOneOrNull())
        val categoryChange = changeRow(category.id!!)
        assertEquals(SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL.value, categoryChange.type)
        val plain = plaintext(category.id!!)
        assertEquals("category", plain["table"]!!.jsonPrimitive.content)
        assertEquals(1, plain["deleted"]!!.jsonPrimitive.int)
        assertEquals(1, plaintext(group.id!!)["deleted"]!!.jsonPrimitive.int)
        assertEquals(1, plaintext(item.id!!)["deleted"]!!.jsonPrimitive.int)
        assertTrue(notes.categories().isEmpty())
    }

    @Test
    fun reorderingTheHomeListWritesIndexPositions() = runTest {
        val notes = store()
        keysReady()
        val first = notes.createCategory("First")
        val second = notes.createCategory("Second")

        notes.saveHomeOrder(notes.homeEntries().reversed())

        assertEquals(listOf("First", "Second"), notes.categories().map { it.title })
        assertEquals(0, plaintext(first.id!!)["position"]!!.jsonPrimitive.int)
        assertEquals(1, plaintext(second.id!!)["position"]!!.jsonPrimitive.int)
        assertEquals("category", plaintext(first.id!!)["table"]!!.jsonPrimitive.content)
    }

    @Test
    fun reorderingGroupsWritesTheirPositions() = runTest {
        val notes = store()
        keysReady()
        val category = notes.createCategory("Work")
        val first = notes.createGroup(category.id!!, "First")
        val second = notes.createGroup(category.id!!, "Second")

        notes.saveGroupOrder(listOf(second.id!!, first.id!!))

        assertEquals(listOf("Second", "First"), notes.groups(category.id!!).map { it.title })
        assertEquals(0, plaintext(second.id!!)["position"]!!.jsonPrimitive.int)
        assertEquals(1, plaintext(first.id!!)["position"]!!.jsonPrimitive.int)
        assertEquals("itemgroup", plaintext(first.id!!)["table"]!!.jsonPrimitive.content)
    }

    @Test
    fun mediaViewerPagesTheGroupsLiveMediaOldestFirst() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Photos")
        notes.createItem(group.id!!, "a text note")

        fun media(id: String, at: Long, archivedAt: Long = 0) =
            database.notesQueries.insertItem(
                id = id,
                group_id = group.id!!,
                text = id,
                starred = 0,
                pinned = 0,
                archived_at = archivedAt,
                type = 110000,
                data_ = null,
                at = at,
                updated_at = at,
                thumbnail = null,
                state = 0,
            )
        media("newer", at = 200)
        media("older", at = 100)
        media("trashed", at = 150, archivedAt = 200)

        assertEquals(listOf("older", "newer"), notes.mediaItems(group.id!!).map { it.text })
    }

    @Test
    fun mediaItemsIncludeRecordedAudioButNotOtherTypes() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Voice")

        fun item(id: String, type: Long, at: Long) =
            database.notesQueries.insertItem(
                id = id,
                group_id = group.id!!,
                text = id,
                starred = 0,
                pinned = 0,
                archived_at = 0,
                type = type,
                data_ = null,
                at = at,
                updated_at = at,
                thumbnail = null,
                state = 0,
            )
        item("photo", type = 110000, at = 10)
        item("clip", type = 120000, at = 20)
        item("voice", type = 130000, at = 30)
        item("file", type = 140000, at = 40)

        assertEquals(
            listOf("photo", "clip", "voice"),
            notes.mediaItems(group.id!!).map { it.text },
        )
    }

    @Test
    fun searchHitsCarryTheirCategoryAndGroupLabels() = runTest {
        val notes = store()
        val work = notes.createCategory("Work")
        val group = notes.createGroup(work.id!!, "Groceries")
        notes.createItem(group.id!!, "buy milk")
        val dnd = notes.dndCategory()
        val dndGroup = notes.createGroup(dnd.id!!, "Inbox")
        notes.createItem(dndGroup.id!!, "call the milkman")

        val hits = notes.searchHits("milk")

        assertEquals(2, hits.size)
        assertEquals("Work > Groceries", hits.first { it.item.text == "buy milk" }.header(" > "))
        assertEquals("Inbox", hits.first { it.item.text == "call the milkman" }.header(" > "))
        assertTrue(hits.none { it.isTrashed })
    }

    @Test
    fun searchHitsPageTenAtATimeAndFlagTrashedRows() = runTest {
        val notes = store()
        val category = notes.createCategory("Work")
        val group = notes.createGroup(category.id!!, "Notes")
        repeat(12) { index -> notes.createItem(group.id!!, "note $index") }

        val first = notes.searchHits("note")
        val second = notes.searchHits("note", NotesStore.SEARCH_PAGE_SIZE, first.size)

        assertEquals(NotesStore.SEARCH_PAGE_SIZE, first.size)
        assertEquals(2, second.size)
        assertEquals(0, first.map { it.item.id }.intersect(second.map { it.item.id }.toSet()).size)

        notes.archiveGroup(group.id!!)
        assertTrue(notes.searchHits("note").all { it.isTrashed })
    }

    @Test
    fun theHiddenDndCategoryCannotBeTrashedOrDeleted() = runTest {
        val notes = store()
        keysReady()
        val dnd = notes.dndCategory()

        assertNull(notes.archiveCategory(dnd.id))
        assertFalse(notes.deleteCategoryCascade(dnd.id))

        assertEquals("DND", database.notesQueries.selectCategoryById(dnd.id).executeAsOne().title)
        assertEquals(0L, queue.count())
    }
}
