package com.sudiplun.notes.sync

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.sudiplun.notes.core.ContactData
import com.sudiplun.notes.core.ContactEntry
import com.sudiplun.notes.core.ContactInfo
import com.sudiplun.notes.core.FtsBackend
import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.MapCodec
import com.sudiplun.notes.core.MediaData
import com.sudiplun.notes.database.Category as CategoryRow
import com.sudiplun.notes.database.ChangeQueue
import com.sudiplun.notes.database.FtsManager
import com.sudiplun.notes.database.Item as ItemRow
import com.sudiplun.notes.database.Itemgroup as GroupRow
import com.sudiplun.notes.database.NoteSafeDatabase
import com.sudiplun.notes.core.model.Category as CategoryModel
import com.sudiplun.notes.core.model.Group as GroupModel
import com.sudiplun.notes.core.model.GroupData
import com.sudiplun.notes.core.model.Item as ItemModel
import com.sudiplun.notes.core.model.SearchHit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The local half of the note CRUD that the Flutter models provided. The home
 * screens read through [categories], [groups] and [items]; every create inserts
 * the row and then enqueues its sync change exactly like
 * `ModelCategory.insert()` / `ModelGroup.insert()` / `ModelItem.insert()`:
 * only when `has_encryption_keys` is set, a change is built with the session's
 * master key and placed on the queue, and the engine is asked for a sync.
 *
 * [onChanged] is the sync scheduler (`DefaultSyncEngine.scheduleSync`), so
 * creating a note while offline still stores it locally: the change stays
 * queued until a cycle runs.
 */
class NotesStore(
    private val database: NoteSafeDatabase,
    private val changes: ChangeQueue,
    private val enqueuer: ChangeEnqueuer,
    private val preferences: SyncPreferences,
    private val session: suspend () -> SyncSession?,
    private val onChanged: () -> Unit = {},
    private val now: () -> Long = { MapCodec.nowUtc() },
    /** Runs the query for the Flow variants; SQLite blocking must not land on main. */
    private val queryDispatcher: CoroutineDispatcher = Dispatchers.Default,
    /** The runtime FTS tables; absent means only the LIKE fallback is used. */
    private val fts: FtsManager? = null,
    /** What [FtsManager.ensureBackend] chose for this database. */
    private val ftsBackend: FtsBackend = FtsBackend.PLAIN,
    /** Resolves media paths for created notes and the delete task. */
    private val mediaPaths: LocalMediaPaths? = null,
    /** Plaintext access for deleting a note's media file. */
    private val files: LocalFileSystem? = null,
) {
    private val queries get() = database.notesQueries

    /** Visible categories: `title != DND AND archived_at = 0`, by position. */
    fun categories(): List<CategoryModel> =
        categoryModels(queries.selectActiveCategories().executeAsList())

    /** Active groups of a category, by position. */
    fun groups(categoryId: String): List<GroupModel> =
        groupModels(queries.selectGroupsInCategory(categoryId).executeAsList())

    /** Active notes of a group, newest first (the query orders by `at`). */
    fun items(groupId: String): List<ItemModel> =
        queries.selectItemsInGroup(groupId).executeAsList().map { it.toModel() }

    /** `ModelItem.selectStarred`: starred and not archived, newest first. */
    fun starredItems(): List<ItemModel> =
        queries.selectStarredItems().executeAsList().map { it.toModel() }

    /** The trash: `archived_at > 0`, newest first. */
    fun archivedItems(): List<ItemModel> =
        queries.selectArchivedItems().executeAsList().map { it.toModel() }

    /** `ModelGroup.getArchived`: the trash's Groups tab, by position. */
    fun archivedGroups(): List<GroupModel> =
        groupModels(queries.selectArchivedGroups().executeAsList())

    /** `ModelCategory.getArchived`: the trash's Categories tab, by position. */
    fun archivedCategories(): List<CategoryModel> =
        categoryModels(queries.selectArchivedCategories().executeAsList())

    /**
     * One row of Flutter's home list (`ModelCategoryGroup.all`): a visible
     * category, or a group filed under the hidden [DND] category, ordered
     * together by `position`.
     */
    sealed interface HomeEntry {
        val id: String
        val title: String
        val color: String
        val position: Int

        data class CategoryEntry(val category: CategoryModel) : HomeEntry {
            override val id: String get() = category.id ?: ""
            override val title: String get() = category.title
            override val color: String get() = category.color
            override val position: Int get() = category.position
        }

        data class GroupEntry(val group: GroupModel) : HomeEntry {
            override val id: String get() = group.id ?: ""
            override val title: String get() = group.title
            override val color: String get() = group.color
            override val position: Int get() = group.position
        }
    }

    /** The home list: categories and DND groups interleaved by position. */
    suspend fun homeEntries(): List<HomeEntry> =
        (categories().map { HomeEntry.CategoryEntry(it) } +
            dndGroups().map { HomeEntry.GroupEntry(it) })
            .sortedBy { it.position }

    fun homeEntriesFlow(): Flow<List<HomeEntry>> = combine(
        categoriesFlow(),
        dndGroupsFlow(),
    ) { categories, groups ->
        (categories.map { HomeEntry.CategoryEntry(it) } +
            groups.map { HomeEntry.GroupEntry(it) })
            .sortedBy { it.position }
    }

    /**
     * Active notes from every group, last touched first. Flutter has no recent
     * page; this is the KMP home's addition, ordered by `updated_at` so an
     * edited note rises and an internal (unpushed) update does not.
     */
    fun recentItems(): List<ItemModel> =
        queries.selectRecentItems().executeAsList().map { it.toModel() }

    /**
     * `ModelGroup.allInDND` / the home's home-level groups: the groups filed
     * under the hidden [DND] category. `ModelCategory.getDND` recreates the
     * category row when it is gone (sign-out wipes it), so this does too.
     */
    suspend fun dndGroups(): List<GroupModel> =
        groupModels(
            queries.selectGroupsInCategory(dndCategoryId()).executeAsList(),
        )

    /**
     * `page_media_viewer`'s pager: a group's live media notes, oldest
     * first, so one page down is the next newer item — the ordering the
     * Dart `getPrevious/NextMediaItemInGroup` queries use.
     */
    suspend fun mediaItems(groupId: String): List<ItemModel> = withContext(queryDispatcher) {
        queries.selectMediaItemsInGroup(groupId).executeAsList().map { it.toModel() }
    }

    /**
     * `ModelGroup.allActive`: every group that is not in the trash, in
     * `position` order, for the settings page's auto-open picker.
     */
    suspend fun activeGroups(): List<GroupModel> = withContext(queryDispatcher) {
        groupModels(
            queries.selectAllGroups().executeAsList()
                .filter { it.archived_at == 0L }
                .sortedBy { it.position },
        )
    }

    /** The hidden category the home-level groups live in. */
    suspend fun dndCategory(): CategoryModel = withContext(queryDispatcher) {
        queries.selectCategoryById(dndCategoryId()).executeAsOne().toModel()
    }

    // ------------------------------------------------------------------
    // Flow variants: the screens observe these, so a row written by a synced
    // fetch (SqlDelightLocalRowStore) shows up without a manual reload.
    // ------------------------------------------------------------------

    fun categoriesFlow(): Flow<List<CategoryModel>> =
        queries.selectActiveCategories().asFlow().mapToList(queryDispatcher)
            .map(::categoryModels)

    fun groupsFlow(categoryId: String): Flow<List<GroupModel>> =
        queries.selectGroupsInCategory(categoryId).asFlow().mapToList(queryDispatcher)
            .map(::groupModels)

    fun activeGroupsFlow(): Flow<List<GroupModel>> =
        queries.selectAllGroups().asFlow().mapToList(queryDispatcher)
            .map { rows ->
                rows.filter { it.archived_at == 0L }.sortedBy { it.position }
                    .map { it.toModel() }
            }

    fun itemsFlow(groupId: String): Flow<List<ItemModel>> =
        queries.selectItemsInGroup(groupId).asFlow().mapToList(queryDispatcher)
            .map { rows -> rows.map { it.toModel() } }

    fun starredItemsFlow(): Flow<List<ItemModel>> =
        queries.selectStarredItems().asFlow().mapToList(queryDispatcher)
            .map { rows -> rows.map { it.toModel() } }

    fun archivedItemsFlow(): Flow<List<ItemModel>> =
        queries.selectArchivedItems().asFlow().mapToList(queryDispatcher)
            .map { rows -> rows.map { it.toModel() } }

    fun archivedGroupsFlow(): Flow<List<GroupModel>> =
        queries.selectArchivedGroups().asFlow().mapToList(queryDispatcher)
            .map(::groupModels)

    fun archivedCategoriesFlow(): Flow<List<CategoryModel>> =
        queries.selectArchivedCategories().asFlow().mapToList(queryDispatcher)
            .map(::categoryModels)

    fun recentItemsFlow(): Flow<List<ItemModel>> =
        queries.selectRecentItems().asFlow().mapToList(queryDispatcher)
            .map { rows -> rows.map { it.toModel() } }

    /** Re-reads the DND category id on each collection; see [dndGroups]. */
    fun dndGroupsFlow(): Flow<List<GroupModel>> = flow {
        val categoryId = dndCategoryId()
        emitAll(
            queries.selectGroupsInCategory(categoryId).asFlow()
                .mapToList(queryDispatcher)
                .map(::groupModels),
        )
    }

    /**
     * `ModelCategory.getDND` / `createDNDIfMissing`: the hidden category is
     * inserted without a queued change, exactly like Dart, at position 0 with
     * the first palette color.
     */
    private suspend fun dndCategoryId(): String = withContext(queryDispatcher) {
        queries.selectCategoryByTitle(DND).executeAsOneOrNull()?.id ?: run {
            val at = now()
            val id = randomId()
            queries.insertCategory(
                id = id,
                profile_id = null,
                title = DND,
                color = colorFor(0),
                position = 0,
                archived_at = 0,
                at = at,
                state = 0,
                updated_at = at,
                thumbnail = null,
            )
            id
        }
    }

    private fun categoryModels(rows: List<CategoryRow>): List<CategoryModel> =
        rows.filter { it.title != DND }
            .sortedBy { it.position ?: 0L }
            .map { it.toModel() }

    private fun groupModels(rows: List<GroupRow>): List<GroupModel> =
        rows.sortedBy { it.position ?: 0L }.map { it.toModel() }

    /**
     * `ModelSearchItem.all`: a full-text query over note text, newest first.
     *
     * The id list comes from the FTS table when the build has one (trigram
     * substring match on FTS5, per-token prefix match on FTS4, built by
     * [FtsManager.matchExpression]); an empty FTS result falls back to the
     * plain `LIKE` query, exactly like Dart. Rows are read back through the
     * typed DAO, so archived and active notes are both searchable.
     */
    suspend fun search(
        query: String,
        limit: Int = 50,
        offset: Int = 0,
    ): List<ItemModel> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return withContext(queryDispatcher) {
            val tokens = trimmed.split(WHITESPACE).filter { it.isNotEmpty() }
            val ftsIds = if (fts != null && ftsBackend != FtsBackend.PLAIN && tokens.isNotEmpty()) {
                val expression = fts.matchExpression(ftsBackend, tokens)
                // A malformed MATCH must degrade to LIKE, not fail the search.
                runCatching { fts.search(ftsBackend, expression, limit.toLong(), offset.toLong()) }
                    .getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val rows = if (ftsIds.isNotEmpty()) {
                ftsIds.mapNotNull { queries.selectItemById(it).executeAsOneOrNull() }
            } else {
                queries.searchItemsLike("%$trimmed%", limit.toLong(), offset.toLong())
                    .executeAsList()
            }
            rows.map { it.toModel() }
        }
    }

    /**
     * `ModelSearchItem.all`: one page of [search] results with the group and
     * category each note belongs to, for the labels `page_search` shows above
     * the row. A page is ten rows like Flutter's `_limit`.
     */
    suspend fun searchHits(
        query: String,
        limit: Int = SEARCH_PAGE_SIZE,
        offset: Int = 0,
    ): List<SearchHit> = withContext(queryDispatcher) {
        search(query, limit, offset).map { item ->
            val group = queries.selectGroupById(item.groupId).executeAsOneOrNull()
                ?.let { groupModels(listOf(it)).firstOrNull() }
            val category = group?.let {
                queries.selectCategoryById(it.categoryId).executeAsOneOrNull()
                    ?.let { row -> categoryModels(listOf(row)).firstOrNull() }
            }
            SearchHit(item = item, group = group, category = category)
        }
    }

    /**
     * `createCategoryAndGroupsWithNotesOnFreshInstall`: the DND category with a
     * "Notes" group and its welcome note, plus the "Tasks" category with a
     * "Fitness" group and its four tasks. Rows are inserted directly, without
     * queued changes, exactly like Flutter's fresh-install seed.
     *
     * Returns false when a marker says the seed already ran, or when the
     * database already has categories (a migrated Flutter file, or a user who
     * deleted everything and should not get the content back). The marker is a
     * local preference, not a synced row.
     */
    suspend fun seedDefaults(
        notesGroupTitle: String,
        welcomeText: String,
        tasksCategoryTitle: String,
        fitnessGroupTitle: String,
        tasks: List<String>,
    ): Boolean = withContext(queryDispatcher) {
        if (preferences.get(SEEDED_DEFAULTS) == "yes") return@withContext false
        if (queries.selectAllCategories().executeAsList().isNotEmpty()) return@withContext false
        val at = now()
        database.transaction {
            val dndId = randomId()
            queries.insertCategory(
                id = dndId,
                profile_id = null,
                title = DND,
                color = colorFor(0),
                position = 0,
                archived_at = 0,
                at = at,
                state = 0,
                updated_at = at,
                thumbnail = null,
            )
            val notesGroupId = randomId()
            queries.insertGroup(
                id = notesGroupId,
                category_id = dndId,
                title = notesGroupTitle,
                pinned = 0,
                position = 0,
                archived_at = 0,
                color = colorFor(0),
                at = at,
                updated_at = at,
                thumbnail = null,
                data_ = null,
                state = 0,
            )
            insertSeededItem(notesGroupId, welcomeText, ItemType.TEXT, at)

            val tasksCategoryId = randomId()
            queries.insertCategory(
                id = tasksCategoryId,
                profile_id = null,
                title = tasksCategoryTitle,
                color = colorFor(4),
                position = 4,
                archived_at = 0,
                at = at,
                state = 0,
                updated_at = at,
                thumbnail = null,
            )
            val fitnessGroupId = randomId()
            queries.insertGroup(
                id = fitnessGroupId,
                category_id = tasksCategoryId,
                title = fitnessGroupTitle,
                pinned = 0,
                position = 0,
                archived_at = 0,
                color = colorFor(0),
                at = at,
                updated_at = at,
                thumbnail = null,
                data_ = null,
                state = 0,
            )
            tasks.forEach { insertSeededItem(fitnessGroupId, it, ItemType.TASK, at) }
        }
        preferences.put(SEEDED_DEFAULTS, "yes")
        true
    }

    private fun insertSeededItem(groupId: String, text: String, type: ItemType, at: Long) {
        queries.insertItem(
            id = randomId(),
            group_id = groupId,
            text = text,
            starred = 0,
            pinned = 0,
            archived_at = 0,
            type = type.value.toLong(),
            data_ = null,
            at = at,
            updated_at = at,
            thumbnail = null,
            state = 0,
        )
    }

    /**
     * `ModelCategory.insert()`: a new category at the end of the list, with the
     * next palette color. Flutter indexes the color over categories+groups;
     * the category count is close enough here.
     */
    suspend fun createCategory(title: String): CategoryModel {
        val count = queries.selectAllCategories().executeAsList().size
        val at = now()
        val category = CategoryModel(
            id = randomId(),
            title = title,
            color = colorFor(count),
            position = count * 1000,
            at = at,
            updatedAt = at,
        )
        queries.insertCategory(
            id = category.id!!,
            profile_id = null,
            title = category.title,
            color = category.color,
            position = category.position.toLong(),
            archived_at = 0,
            at = at,
            state = 0,
            updated_at = at,
            thumbnail = null,
        )
        enqueue(TABLE_CATEGORY, category.toMap())
        return category
    }

    /**
     * `ModelGroup.insert()`: a new group at the end of its category, with the
     * next palette color (the first group gets index 0 like Flutter's
     * position count).
     */
    suspend fun createGroup(
        categoryId: String,
        title: String,
        showDateTime: Boolean = true,
    ): GroupModel {
        val count = queries.selectGroupsInCategoryAll(categoryId).executeAsList().size
        val at = now()
        // A new Flutter group has no data map until its Date/Time switch is
        // turned off; the default is on, so only Off writes `date_time`.
        val data = if (showDateTime) null else GroupData.setShowDateTime(null, false)
        val group = GroupModel(
            id = randomId(),
            categoryId = categoryId,
            title = title,
            position = count * 1000,
            color = colorFor(count),
            at = at,
            updatedAt = at,
            data = data,
        )
        queries.insertGroup(
            id = group.id!!,
            category_id = group.categoryId,
            title = group.title,
            pinned = 0,
            position = group.position.toLong(),
            archived_at = 0,
            color = group.color,
            at = at,
            updated_at = at,
            thumbnail = null,
            data_ = data,
            state = 0,
        )
        enqueue(TABLE_GROUP, group.toMap())
        return group
    }

    /**
     * Flutter's `PageGroupAddEdit.setShowDateTime`: keep the group's other
     * settings, write `date_time` and queue the group change. The note list
     * reads the setting back through [GroupData.showDateTime].
     */
    suspend fun setGroupDateTime(
        groupId: String,
        show: Boolean,
        pushToSync: Boolean = true,
    ): GroupModel? = editGroup(groupId, pushToSync) {
        it.copy(data = GroupData.setShowDateTime(it.data, show))
    }

    /**
     * `ModelGroup.update(["archived_at"])` from the home list: a group moved to
     * the trash is stamped with `now` and hidden from its category, exactly
     * like Flutter's `archiveGroup` / `archiveCategoryGroup`.
     */
    suspend fun archiveGroup(
        groupId: String,
        pushToSync: Boolean = true,
    ): GroupModel? = editGroup(groupId, pushToSync) { it.copy(archivedAt = now()) }

    /** The trash's Groups tab restore: `archived_at = 0`.
     *  Flutter loops the selection and calls `update(["archived_at"])`.
     */
    suspend fun restoreGroup(
        groupId: String,
        pushToSync: Boolean = true,
    ): GroupModel? = editGroup(groupId, pushToSync) { it.copy(archivedAt = 0) }

    /**
     * `ModelGroup.update(["thumbnail", "title", "category_id", "color",
     * "data"])` from `page_group_add_edit.saveGroup`. The title may not be
     * blank (Flutter's OK does nothing in that case), and the group's
     * thumbnail is left as it is.
     */
    suspend fun updateGroup(
        groupId: String,
        title: String,
        categoryId: String,
        color: String,
        data: String?,
        pushToSync: Boolean = true,
    ): GroupModel? {
        require(title.isNotBlank()) { "a group needs a title" }
        return editGroup(groupId, pushToSync) {
            it.copy(title = title, categoryId = categoryId, color = color, data = data)
        }
    }

    /**
     * `page_home._saveGroupPositions`: the list index becomes `position` for
     * every home row (categories and DND home-level groups interleaved), and
     * each row's change is queued, exactly like Dart's loop over
     * `_categoriesGroupsDisplayList`.
     */
    suspend fun saveHomeOrder(entries: List<HomeEntry>) {
        entries.forEachIndexed { index, entry ->
            if (entry.id.isEmpty()) return@forEachIndexed
            when (entry) {
                is HomeEntry.CategoryEntry ->
                    editCategory(entry.id, true) { it.copy(position = index) }
                is HomeEntry.GroupEntry ->
                    editGroup(entry.id, true) { it.copy(position = index) }
            }
        }
    }

    /**
     * `page_category_groups._saveGroupPositions`: the order inside one
     * category, index as `position`, one queued change per group.
     */
    suspend fun saveGroupOrder(groupIds: List<String>) {
        groupIds.forEachIndexed { index, groupId ->
            editGroup(groupId, true) { it.copy(position = index) }
        }
    }

    /** `ModelCategory.update(["archived_at"])`: a category moved to the trash. */
    suspend fun archiveCategory(
        categoryId: String,
        pushToSync: Boolean = true,
    ): CategoryModel? {
        // Flutter refuses to delete the hidden DND category; the same row is
        // what holds the home-level groups, so it cannot be archived either.
        if (queries.selectCategoryById(categoryId).executeAsOneOrNull()?.title == DND) {
            return null
        }
        return editCategory(categoryId, pushToSync) { it.copy(archivedAt = now()) }
    }

    /** The trash's Categories tab restore: `archived_at = 0`. */
    suspend fun restoreCategory(
        categoryId: String,
        pushToSync: Boolean = true,
    ): CategoryModel? = editCategory(categoryId, pushToSync) {
        it.copy(archivedAt = 0)
    }

    /**
     * `ModelGroup.deleteCascade(withServerSync = true)`: every note in the
     * group is deleted through [deleteItem] (so a file only this note uses is
     * removed too), then the group row and its delete change.
     */
    suspend fun deleteGroupCascade(groupId: String): Boolean {
        val existing = queries.selectGroupById(groupId).executeAsOneOrNull() ?: return false
        val model = existing.toModel()
        queries.selectItemsInGroupAll(groupId).executeAsList()
            .forEach { deleteItem(it) }
        queries.deleteGroup(groupId)
        enqueue(TABLE_GROUP, model.copy(updatedAt = now()).toMap(), deleteTask = DELETE_TASK)
        return true
    }

    /**
     * `ModelCategory.deleteCascade(withServerSync = true)`: every group in the
     * category (archived ones included) cascades, then the category row and its
     * delete change. `ModelCategory.delete` returns 0 for the DND category.
     */
    suspend fun deleteCategoryCascade(categoryId: String): Boolean {
        val existing = queries.selectCategoryById(categoryId).executeAsOneOrNull()
            ?: return false
        val model = existing.toModel()
        if (model.title == DND) return false
        queries.selectGroupsInCategoryAll(categoryId).executeAsList()
            .forEach { deleteGroupCascade(it) }
        queries.deleteCategory(categoryId)
        enqueue(TABLE_CATEGORY, model.copy(updatedAt = now()).toMap(), deleteTask = DELETE_TASK)
        return true
    }

    /**
     * The shared half of `ModelGroup.update(attrs)`: rewrite every column from
     * the transformed model, advance `updated_at` when the change is pushed,
     * and queue the map change.
     */
    private suspend fun editGroup(
        groupId: String,
        pushToSync: Boolean,
        transform: (GroupModel) -> GroupModel,
    ): GroupModel? {
        val existing = queries.selectGroupById(groupId).executeAsOneOrNull()
            ?: return null
        val updated = transform(existing.toModel()).let {
            it.copy(updatedAt = if (pushToSync) now() else it.updatedAt)
        }
        queries.updateGroup(
            category_id = updated.categoryId,
            title = updated.title,
            pinned = updated.pinned.toLong(),
            position = updated.position.toLong(),
            archived_at = updated.archivedAt,
            color = updated.color,
            at = updated.at,
            updated_at = updated.updatedAt,
            thumbnail = MapCodec.bytesToBase64(updated.thumbnail),
            data_ = updated.data,
            state = updated.state.toLong(),
            id = groupId,
        )
        if (pushToSync) enqueue(TABLE_GROUP, updated.toMap())
        return updated
    }

    /** The category half of `ModelCategory.update(attrs)`; see [editGroup]. */
    private suspend fun editCategory(
        categoryId: String,
        pushToSync: Boolean,
        transform: (CategoryModel) -> CategoryModel,
    ): CategoryModel? {
        val existing = queries.selectCategoryById(categoryId).executeAsOneOrNull()
            ?: return null
        val updated = transform(existing.toModel()).let {
            it.copy(updatedAt = if (pushToSync) now() else it.updatedAt)
        }
        queries.updateCategory(
            profile_id = updated.profileId,
            title = updated.title,
            color = updated.color,
            position = updated.position.toLong(),
            archived_at = updated.archivedAt,
            at = updated.at,
            state = updated.state.toLong(),
            updated_at = updated.updatedAt,
            thumbnail = MapCodec.bytesToBase64(updated.thumbnail),
            id = categoryId,
        )
        if (pushToSync) enqueue(TABLE_CATEGORY, updated.toMap())
        return updated
    }

    /** `ModelItem.insert()` for a text note; the rich types come later. */
    suspend fun createItem(
        groupId: String,
        text: String,
        type: ItemType = ItemType.TEXT,
        data: String? = null,
    ): ItemModel {
        require(text.isNotBlank()) { "a note needs text" }
        val at = now()
        val item = ItemModel(
            id = randomId(),
            groupId = groupId,
            text = text,
            type = type,
            data = data,
            at = at,
            updatedAt = at,
        )
        queries.insertItem(
            id = item.id!!,
            group_id = item.groupId,
            text = item.text,
            starred = 0,
            pinned = 0,
            archived_at = 0,
            type = item.type.value.toLong(),
            data_ = item.data,
            at = at,
            updated_at = at,
            thumbnail = null,
            state = 0,
        )
        enqueue(TABLE_ITEM, item.toMap())
        return item
    }

    /**
     * The media half of `ModelItem.insert()`: an image or document note whose
     * `data` carries the local path, MIME type, hashed file name and size,
     * plus the thumbnail for an image. The `itemfile` link lets deletion
     * tell whether the file is shared with another note.
     *
     * The change is queued with `mediaChanges = true`, so the push step also
     * uploads the file and its thumbnail, exactly like `PageItems` calling
     * `SyncUtils.encryptAndPushChange` with the Dart default.
     */
    suspend fun createMediaItem(groupId: String, media: PreparedMedia): ItemModel {
        val at = now()
        val kind = when (media.type) {
            ItemType.IMAGE -> "image"
            ItemType.VIDEO -> "video"
            ItemType.AUDIO -> "audio"
            else -> "document"
        }
        val data = JsonObject(
            buildMap<String, JsonElement> {
                put("path", JsonPrimitive(media.path))
                put("mime", JsonPrimitive(media.mime))
                put("name", JsonPrimitive(media.fileName))
                put("size", JsonPrimitive(media.size))
                // Dart's data map carries `title` for documents and the
                // duration/aspect for video and audio notes.
                if (media.type == ItemType.DOCUMENT) {
                    put("title", JsonPrimitive(media.title))
                }
                media.aspect?.let { put("aspect", JsonPrimitive(it)) }
                media.duration?.let { put("duration", JsonPrimitive(it)) }
            },
        ).toString()
        val item = ItemModel(
            id = randomId(),
            groupId = groupId,
            text = "DND|#$kind|${media.fileName}",
            type = media.type,
            thumbnail = media.thumbnail,
            data = data,
            at = at,
            updatedAt = at,
        )
        database.transaction {
            queries.insertItem(
                id = item.id!!,
                group_id = item.groupId,
                text = item.text,
                starred = 0,
                pinned = 0,
                archived_at = 0,
                type = item.type.value.toLong(),
                data_ = item.data,
                at = at,
                updated_at = at,
                thumbnail = MapCodec.bytesToBase64(media.thumbnail),
                state = 0,
            )
            queries.insertItemFile(item.id!!, media.fileName)
        }
        enqueue(TABLE_ITEM, item.toMap(), mediaChanges = true)
        return item
    }

    /** `DND|#location` with `data` = `{"lat": .., "lng": ..}`. */
    suspend fun createLocationItem(
        groupId: String,
        latitude: Double,
        longitude: Double,
    ): ItemModel = createRichItem(
        groupId = groupId,
        text = "DND|#location",
        type = ItemType.LOCATION,
        thumbnail = null,
        data = JsonObject(
            mapOf(
                "lat" to JsonPrimitive(latitude),
                "lng" to JsonPrimitive(longitude),
            ),
        ).toString(),
    )

    suspend fun createContactItem(groupId: String, contact: ContactEntry): ItemModel {
        val info = ContactInfo(
            name = contact.displayName.orEmpty(),
            firstName = contact.firstName.orEmpty(),
            lastName = contact.lastName.orEmpty(),
            phones = contact.phones,
            emails = contact.emails,
            addresses = contact.addresses,
        )
        return createRichItem(
            groupId = groupId,
            text = ContactData.encodeText(info),
            type = ItemType.CONTACT,
            thumbnail = contact.photoThumbnail,
            data = ContactData.encode(info),
        )
    }

    private suspend fun createRichItem(
        groupId: String,
        text: String,
        type: ItemType,
        thumbnail: ByteArray?,
        data: String,
    ): ItemModel {
        val at = now()
        val item = ItemModel(
            id = randomId(),
            groupId = groupId,
            text = text,
            type = type,
            thumbnail = thumbnail,
            data = data,
            at = at,
            updatedAt = at,
        )
        queries.insertItem(
            id = item.id!!,
            group_id = item.groupId,
            text = item.text,
            starred = 0,
            pinned = 0,
            archived_at = 0,
            type = item.type.value.toLong(),
            data_ = item.data,
            at = at,
            updated_at = at,
            thumbnail = MapCodec.bytesToBase64(thumbnail),
            state = 0,
        )
        // The contact's photo travels through the thumbnail step; a location
        // has neither thumbnail nor file.
        enqueue(TABLE_ITEM, item.toMap(), mediaChanges = thumbnail != null)
        return item
    }

    /**
     * `ModelItem.update(["text"])`: rewrites the text, bumps `updated_at` (only
     * when the change is pushed, like `updatedRowColumns`) and queues the map
     * change. Returns the updated note, or null when the row is gone.
     */
    suspend fun updateItem(
        itemId: String,
        text: String,
        pushToSync: Boolean = true,
    ): ItemModel? {
        require(text.isNotBlank()) { "a note needs text" }
        return editItem(itemId, pushToSync) { it.copy(text = text) }
    }

    suspend fun moveItem(
        itemId: String,
        groupId: String,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) { it.copy(groupId = groupId) }

    suspend fun updateItemData(
        itemId: String,
        data: String?,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) { it.copy(data = data) }

    /**
     * A contact edit rewrites both halves of the note: the `data` map and the
     * `DND|#contact|..` text that search and older clients read.
     */
    suspend fun updateContactItem(
        itemId: String,
        data: String,
        text: String,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) {
        it.copy(data = data, text = text)
    }

    /**
     * `ModelItem.update(["type"])`: a checklist task is a text row whose type
     * is [ItemType.TASK] or [ItemType.COMPLETED_TASK]; Flutter toggles the two
     * values on tap. Converting a text note to a task (and back) uses this too.
     */
    suspend fun setItemType(
        itemId: String,
        type: ItemType,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) { it.copy(type = type) }

    /** `ModelItem.update(["type"])` for the task checkbox. */
    suspend fun setItemCompleted(
        itemId: String,
        completed: Boolean,
        pushToSync: Boolean = true,
    ): ItemModel? = setItemType(
        itemId = itemId,
        type = if (completed) ItemType.COMPLETED_TASK else ItemType.TASK,
        pushToSync = pushToSync,
    )

    /** `ModelItem.update(["starred"])`. */
    suspend fun setItemStarred(
        itemId: String,
        starred: Boolean,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) {
        it.copy(starred = if (starred) 1 else 0)
    }

    /** `ModelItem.update(["pinned"])`. */
    suspend fun setItemPinned(
        itemId: String,
        pinned: Boolean,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) {
        it.copy(pinned = if (pinned) 1 else 0)
    }

    /** `ModelItem.update(["archived_at"])`, Flutter's "move to trash". */
    suspend fun archiveItem(
        itemId: String,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) { it.copy(archivedAt = now()) }

    /**
     * The archive page's restore: `item.archivedAt = 0` followed by
     * `update(["archived_at"])`, which bumps `updated_at` like any push.
     */
    suspend fun restoreItem(
        itemId: String,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) { it.copy(archivedAt = 0) }

    /**
     * The shared half of `ModelItem.update(attrs)`: rewrite every column from
     * the transformed model, advance `updated_at` when the change is pushed,
     * and queue the map change.
     */
    private suspend fun editItem(
        itemId: String,
        pushToSync: Boolean,
        transform: (ItemModel) -> ItemModel,
    ): ItemModel? {
        val existing = queries.selectItemById(itemId).executeAsOneOrNull() ?: return null
        val updated = transform(existing.toModel()).let {
            it.copy(updatedAt = if (pushToSync) now() else it.updatedAt)
        }
        queries.updateItem(
            group_id = updated.groupId,
            text = updated.text,
            starred = updated.starred.toLong(),
            pinned = updated.pinned.toLong(),
            archived_at = updated.archivedAt,
            type = updated.type.value.toLong(),
            data_ = updated.data,
            at = updated.at,
            updated_at = updated.updatedAt,
            thumbnail = MapCodec.bytesToBase64(updated.thumbnail),
            state = updated.state.toLong(),
            id = itemId,
        )
        if (pushToSync) enqueue(TABLE_ITEM, updated.toMap())
        return updated
    }

    /**
     * `ModelItem.delete(withServerSync = true)`: deletes the row and its
     * `itemfile` links, then queues the delete change. The map is built before
     * the delete, with a fresh `updated_at`, exactly like Dart.
     *
     * The delete task stays [DELETE_TASK] (row + thumbnail). A media note whose
     * file is only referenced by this row uses `deleteTask = 2` in Flutter;
     * that arrives with rich notes, which cannot be created yet.
     */
    suspend fun deleteItem(itemId: String): ItemModel? {
        val existing = queries.selectItemById(itemId).executeAsOneOrNull() ?: return null
        val model = existing.toModel()
        // Dart deletes the media file here when no other note shares it.
        val deleteTask = mediaDeleteTask(existing, itemId)
        database.transaction {
            queries.deleteItemFile(itemId)
            queries.deleteItem(itemId)
        }
        enqueue(TABLE_ITEM, model.copy(updatedAt = now()).toMap(), deleteTask = deleteTask)
        return model
    }

    /**
     * `ModelItem.delete`'s file branch: `deleteTask = 2` only when this is
     * the single note pointing at an existing media file, which is then
     * removed. The thumbnail itself goes with `deleteTask = 1`'s server step.
     */
    private suspend fun mediaDeleteTask(row: ItemRow, itemId: String): Int {
        if (mediaPaths == null) return DELETE_TASK
        val files = files ?: return DELETE_TASK
        val path = MediaData.parse(row.data_)?.path ?: return DELETE_TASK
        val fileName = path.substringAfterLast('/')
        val ids = queries.selectItemIdsByHash(fileName).executeAsList()
        if (ids.size == 1 && ids.first() == itemId && files.exists(path)) {
            files.delete(path)
            return DELETE_TASK_FILE
        }
        return DELETE_TASK
    }

    /**
     * Flutter's `SyncUtils.pushLocalChanges`: every row that was created
     * before key setup (the fresh-install seed, notes written offline) is
     * encrypted and queued once, then a sync uploads it.
     *
     * Runs after the session exists; returns false when the
     * `pushed_local_content_for_sync` marker is already set (every later
     * launch), so local rows are never re-sent over newer server copies.
     * The media steps stay out: rich notes cannot be created yet.
     */
    suspend fun pushLocalContent(): Boolean = withContext(queryDispatcher) {
        if (preferences.get(SyncPreferenceKeys.PUSHED_LOCAL_CONTENT_FOR_SYNC) == "yes") {
            return@withContext false
        }
        if (session() == null) return@withContext false
        preferences.put(SyncPreferenceKeys.HAS_ENCRYPTION_KEYS, "yes")
        queries.selectAllCategories().executeAsList().forEach {
            queueChange(TABLE_CATEGORY, it.toModel().toMap())
        }
        queries.selectAllGroups().executeAsList().forEach {
            queueChange(TABLE_GROUP, it.toModel().toMap())
        }
        queries.selectAllItems().executeAsList().forEach {
            queueChange(TABLE_ITEM, it.toModel().toMap())
        }
        preferences.put(SyncPreferenceKeys.PUSHED_LOCAL_CONTENT_FOR_SYNC, "yes")
        onChanged()
        true
    }

    /**
     * Dart `SyncUtils.encryptAndPushChange`: the row is only queued when the
     * user has a master key and encryption is set up. Without them the row
     * stays local and the next sync (after onboarding) pushes it.
     */
    private suspend fun enqueue(
        table: String,
        map: Map<String, Any?>,
        deleteTask: Int = 0,
        mediaChanges: Boolean = false,
    ) {
        if (preferences.get(SyncPreferenceKeys.HAS_ENCRYPTION_KEYS) != "yes") return
        queueChange(table, map, deleteTask, mediaChanges)
    }

    /** {@link enqueue} without the encryption gate; the caller has a session. */
    private suspend fun queueChange(
        table: String,
        map: Map<String, Any?>,
        deleteTask: Int = 0,
        mediaChanges: Boolean = false,
    ) {
        val active = session() ?: return
        val enqueued = enqueuer.build(
            row = JsonObject(map.mapValues { (_, value) -> value.toJsonElement() }),
            table = table,
            masterKey = active.masterKey,
            userId = active.userId,
            deviceId = active.deviceId,
            deleteTask = deleteTask,
            mediaChanges = mediaChanges,
        )
        changes.upcert(enqueued.change)
        onChanged()
    }

    private fun Any?.toJsonElement(): JsonElement = when (this) {
        null -> JsonNull
        is JsonElement -> this
        is String -> JsonPrimitive(this)
        is Number -> JsonPrimitive(this)
        is Boolean -> JsonPrimitive(this)
        else -> JsonPrimitive(toString())
    }

    private fun randomId(): String = kotlin.random.Random.Default.nextBytes(16)
        .joinToString("") { "%02x".format(it) }

    companion object {
        /** Hidden category that holds groups and notes with no category. */
        const val DND = "DND"

        /** Flutter `page_search`'s `_limit`: ten rows per request. */
        const val SEARCH_PAGE_SIZE = 10

        const val TABLE_CATEGORY = "category"
        const val TABLE_GROUP = "itemgroup"
        const val TABLE_ITEM = "item"

        /** Dart's default `deleteTask`: delete the row and its thumbnail. */
        const val DELETE_TASK = 1

        /** `deleteTask = 2`: also delete the media file, shared by no row. */
        const val DELETE_TASK_FILE = 2

        /** Local preference that records the fresh-install seed (not synced). */
        const val SEEDED_DEFAULTS = "seeded_defaults"

        private val WHITESPACE = Regex("\\s+")

        /**
         * `predefinedColors` indexed the way `getIndexedColor` wraps it (the
         * Flutter palette has 17 entries but only the first 12 are reachable).
         */
        val COLORS = listOf(
            "#06b6d4", "#0ea5e9", "#3b82f6", "#6366f1",
            "#8b5cf6", "#ec4899", "#14b8a6", "#22c55e",
            "#84cc16", "#eab308", "#f97316", "#ef4444",
        )

        fun colorFor(index: Int): String = COLORS[index % COLORS.size]

        // ------------------------------------------------------------------
        // SQLDelight rows -> core models (the mirror of fromMap()).
        // ------------------------------------------------------------------

        private fun CategoryRow.toModel(): CategoryModel =
            CategoryModel(
                id = id,
                profileId = profile_id,
                title = title,
                thumbnail = MapCodec.base64ToBytes(thumbnail),
                color = color ?: "",
                state = state?.toInt() ?: 0,
                position = position?.toInt() ?: 0,
                archivedAt = archived_at ?: 0L,
                updatedAt = updated_at ?: 0L,
                at = at ?: 0L,
            )

        private fun GroupRow.toModel(): GroupModel =
            GroupModel(
                id = id,
                categoryId = category_id,
                title = title,
                thumbnail = MapCodec.base64ToBytes(thumbnail),
                pinned = pinned?.toInt() ?: 0,
                position = position?.toInt() ?: 0,
                archivedAt = archived_at ?: 0L,
                color = color ?: "",
                at = at ?: 0L,
                updatedAt = updated_at ?: 0L,
                data = data_,
                state = state?.toInt() ?: 0,
            )

        private fun ItemRow.toModel(): ItemModel =
            ItemModel(
                id = id,
                groupId = group_id,
                text = text ?: "",
                thumbnail = MapCodec.base64ToBytes(thumbnail),
                starred = starred?.toInt() ?: 0,
                pinned = pinned?.toInt() ?: 0,
                archivedAt = archived_at ?: 0L,
                type = ItemType.fromValue(type?.toInt()) ?: ItemType.TEXT,
                state = state?.toInt() ?: 0,
                data = data_,
                at = at ?: 0L,
                updatedAt = updated_at ?: 0L,
            )
    }
}
