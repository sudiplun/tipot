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
import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.core.model.Category as CategoryModel
import com.sudiplun.notes.core.model.Change
import com.sudiplun.notes.core.model.Group as GroupModel
import com.sudiplun.notes.core.model.GroupData
import com.sudiplun.notes.core.model.Item as ItemModel
import com.sudiplun.notes.core.model.ReplyData
import com.sudiplun.notes.core.model.SearchHit
import com.sudiplun.notes.database.Category as CategoryRow
import com.sudiplun.notes.database.ChangeQueue
import com.sudiplun.notes.database.FtsManager
import com.sudiplun.notes.database.Item as ItemRow
import com.sudiplun.notes.database.Itemgroup as GroupRow
import com.sudiplun.notes.database.NoteSafeDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class NotesStore(
    private val database: NoteSafeDatabase,
    private val changes: ChangeQueue,
    private val enqueuer: ChangeEnqueuer,
    private val preferences: SyncPreferences,
    private val session: suspend () -> SyncSession?,
    private val onChanged: () -> Unit = {},
    private val now: () -> Long = { MapCodec.nowUtc() },
    private val queryDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val fts: FtsManager? = null,
    private val ftsBackend: FtsBackend = FtsBackend.PLAIN,
    private val mediaPaths: LocalMediaPaths? = null,
    private val files: LocalFileSystem? = null,
) {
    private val queries
        get() = database.notesQueries

    fun categories(): List<CategoryModel> =
        categoryModels(queries.selectActiveCategories().executeAsList())

    fun groups(categoryId: String): List<GroupModel> =
        groupModels(queries.selectGroupsInCategory(categoryId).executeAsList())

    fun items(groupId: String): List<ItemModel> =
        queries.selectItemsInGroup(groupId).executeAsList().map { it.toModel() }

    fun starredItems(): List<ItemModel> =
        queries.selectStarredItems().executeAsList().map { it.toModel() }

    fun archivedItems(): List<ItemModel> =
        queries.selectArchivedItems().executeAsList().map { it.toModel() }

    fun archivedGroups(): List<GroupModel> =
        groupModels(queries.selectArchivedGroups().executeAsList())

    fun archivedCategories(): List<CategoryModel> =
        categoryModels(queries.selectArchivedCategories().executeAsList())

    sealed interface HomeEntry {
        val id: String
        val title: String
        val color: String
        val position: Int

        data class CategoryEntry(val category: CategoryModel, val groupCount: Int = 0) : HomeEntry {
            override val id: String
                get() = category.id ?: ""

            override val title: String
                get() = category.title

            override val color: String
                get() = category.color

            override val position: Int
                get() = category.position
        }

        data class GroupEntry(val group: GroupModel, val lastItem: ItemModel? = null) : HomeEntry {
            override val id: String
                get() = group.id ?: ""

            override val title: String
                get() = group.title

            override val color: String
                get() = group.color

            override val position: Int
                get() = group.position
        }
    }

    suspend fun homeEntries(): List<HomeEntry> =
        (categories().map { cat ->
                val count =
                    cat.id?.let { queries.selectGroupsInCategory(it).executeAsList().size } ?: 0
                HomeEntry.CategoryEntry(cat, count)
            } +
                dndGroups().map { grp ->
                    val last =
                        grp.id?.let {
                            queries.selectItemsInGroup(it).executeAsList().firstOrNull()?.toModel()
                        }
                    HomeEntry.GroupEntry(grp, last)
                })
            .sortedBy { it.position }

    fun homeEntriesFlow(): Flow<List<HomeEntry>> =
        combine(
            categoriesFlow(),
            dndGroupsFlow(),
            queries.selectAllGroups().asFlow().mapToList(queryDispatcher),
            queries.selectAllItems().asFlow().mapToList(queryDispatcher),
        ) { categories, groups, _, _ ->
            withContext(queryDispatcher) {
                (categories.map { cat ->
                        val count =
                            cat.id?.let { queries.selectGroupsInCategory(it).executeAsList().size }
                                ?: 0
                        HomeEntry.CategoryEntry(cat, count)
                    } +
                        groups.map { grp ->
                            val last =
                                grp.id?.let {
                                    queries
                                        .selectItemsInGroup(it)
                                        .executeAsList()
                                        .firstOrNull()
                                        ?.toModel()
                                }
                            HomeEntry.GroupEntry(grp, last)
                        })
                    .sortedBy { it.position }
            }
        }

    fun recentItems(): List<ItemModel> =
        queries.selectRecentItems().executeAsList().map { it.toModel() }

    suspend fun dndGroups(): List<GroupModel> =
        groupModels(queries.selectDndGroups().executeAsList())

    suspend fun mediaItems(groupId: String): List<ItemModel> =
        withContext(queryDispatcher) {
            queries.selectMediaItemsInGroup(groupId).executeAsList().map { it.toModel() }
        }

    suspend fun activeGroups(): List<GroupModel> =
        withContext(queryDispatcher) {
            groupModels(
                queries
                    .selectAllGroups()
                    .executeAsList()
                    .filter { it.archived_at == 0L }
                    .sortedBy { it.position }
            )
        }

    suspend fun dndCategory(): CategoryModel =
        withContext(queryDispatcher) {
            queries.selectCategoryById(dndCategoryId()).executeAsOne().toModel()
        }

    fun categoriesFlow(): Flow<List<CategoryModel>> =
        queries.selectActiveCategories().asFlow().mapToList(queryDispatcher).map(::categoryModels)

    fun groupsFlow(categoryId: String): Flow<List<GroupModel>> =
        queries
            .selectGroupsInCategory(categoryId)
            .asFlow()
            .mapToList(queryDispatcher)
            .map(::groupModels)

    fun groupEntriesFlow(categoryId: String): Flow<List<HomeEntry.GroupEntry>> =
        combine(
            groupsFlow(categoryId),
            queries.selectAllItems().asFlow().mapToList(queryDispatcher),
        ) { groups, _ ->
            withContext(queryDispatcher) {
                groups.map { grp ->
                    val last =
                        grp.id?.let {
                            queries.selectItemsInGroup(it).executeAsList().firstOrNull()?.toModel()
                        }
                    HomeEntry.GroupEntry(grp, last)
                }
            }
        }

    fun activeGroupsFlow(): Flow<List<GroupModel>> =
        queries.selectAllGroups().asFlow().mapToList(queryDispatcher).map { rows ->
            rows.filter { it.archived_at == 0L }.sortedBy { it.position }.map { it.toModel() }
        }

    fun itemsFlow(groupId: String): Flow<List<ItemModel>> =
        queries.selectItemsInGroup(groupId).asFlow().mapToList(queryDispatcher).map { rows ->
            rows.map { it.toModel() }
        }

    fun starredItemsFlow(): Flow<List<ItemModel>> =
        queries.selectStarredItems().asFlow().mapToList(queryDispatcher).map { rows ->
            rows.map { it.toModel() }
        }

    fun archivedItemsFlow(): Flow<List<ItemModel>> =
        queries.selectArchivedItems().asFlow().mapToList(queryDispatcher).map { rows ->
            rows.map { it.toModel() }
        }

    fun archivedGroupsFlow(): Flow<List<GroupModel>> =
        queries.selectArchivedGroups().asFlow().mapToList(queryDispatcher).map(::groupModels)

    fun archivedCategoriesFlow(): Flow<List<CategoryModel>> =
        queries.selectArchivedCategories().asFlow().mapToList(queryDispatcher).map(::categoryModels)

    fun recentItemsFlow(): Flow<List<ItemModel>> =
        queries.selectRecentItems().asFlow().mapToList(queryDispatcher).map { rows ->
            rows.map { it.toModel() }
        }

    fun dndGroupsFlow(): Flow<List<GroupModel>> =
        queries.selectDndGroups().asFlow().mapToList(queryDispatcher).map(::groupModels)

    private fun nextTopHomePosition(): Int {
        val minCat =
            queries
                .selectAllCategories()
                .executeAsList()
                .filter { it.title != DND }
                .minOfOrNull { (it.position ?: 0L).toInt() }
        val minDnd =
            queries.selectDndGroups().executeAsList().minOfOrNull { (it.position ?: 0L).toInt() }
        val minPos = listOfNotNull(minCat, minDnd).minOrNull()
        return if (minPos == null) 0 else minPos - 1000
    }

    private suspend fun dndCategoryId(): String =
        withContext(queryDispatcher) {
            queries.selectCategoryByTitle(DND).executeAsOneOrNull()?.id
                ?: run {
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
        rows.filter { it.title != DND }.sortedBy { it.position ?: 0L }.map { it.toModel() }

    private fun groupModels(rows: List<GroupRow>): List<GroupModel> =
        rows.sortedBy { it.position ?: 0L }.map { it.toModel() }

    suspend fun search(query: String, limit: Int = 50, offset: Int = 0): List<ItemModel> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return withContext(queryDispatcher) {
            val tokens = trimmed.split(WHITESPACE).filter { it.isNotEmpty() }
            val ftsIds =
                if (fts != null && ftsBackend != FtsBackend.PLAIN && tokens.isNotEmpty()) {
                    val expression = fts.matchExpression(ftsBackend, tokens)
                    runCatching {
                            fts.search(ftsBackend, expression, limit.toLong(), offset.toLong())
                        }
                        .getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            val rows =
                if (ftsIds.isNotEmpty()) {
                    ftsIds.mapNotNull { queries.selectItemById(it).executeAsOneOrNull() }
                } else {
                    queries
                        .searchItemsLike("%$trimmed%", limit.toLong(), offset.toLong())
                        .executeAsList()
                }
            rows.map { it.toModel() }
        }
    }

    suspend fun searchHits(
        query: String,
        limit: Int = SEARCH_PAGE_SIZE,
        offset: Int = 0,
    ): List<SearchHit> =
        withContext(queryDispatcher) {
            search(query, limit, offset).map { item ->
                val group =
                    queries.selectGroupById(item.groupId).executeAsOneOrNull()?.let {
                        groupModels(listOf(it)).firstOrNull()
                    }
                val category =
                    group?.let {
                        queries.selectCategoryById(it.categoryId).executeAsOneOrNull()?.let { row ->
                            categoryModels(listOf(row)).firstOrNull()
                        }
                    }
                SearchHit(item = item, group = group, category = category)
            }
        }

    suspend fun seedDefaults(
        notesGroupTitle: String,
        welcomeText: String,
        tasksCategoryTitle: String,
        fitnessGroupTitle: String,
        tasks: List<String>,
    ): Boolean =
        withContext(queryDispatcher) {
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

    suspend fun createCategory(title: String, color: String? = null): CategoryModel {
        val count = queries.selectAllCategories().executeAsList().size
        val at = now()
        val category =
            CategoryModel(
                id = randomId(),
                title = title,
                color = color ?: colorFor(count),
                position = nextTopHomePosition(),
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

    suspend fun createGroup(
        categoryId: String,
        title: String,
        showDateTime: Boolean = true,
        color: String? = null,
        noteBorder: Boolean = true,
    ): GroupModel {
        val count = queries.selectGroupsInCategoryAll(categoryId).executeAsList().size
        val isDnd = queries.selectCategoryById(categoryId).executeAsOneOrNull()?.title == DND
        val position = if (isDnd) nextTopHomePosition() else count * 1000
        val at = now()
        val data =
            if (showDateTime && noteBorder) {
                null
            } else {
                GroupData.setSettings(null, showDateTime, noteBorder)
            }
        val group =
            GroupModel(
                id = randomId(),
                categoryId = categoryId,
                title = title,
                position = position,
                color = color ?: colorFor(count),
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

    suspend fun setGroupDateTime(
        groupId: String,
        show: Boolean,
        pushToSync: Boolean = true,
    ): GroupModel? =
        editGroup(groupId, pushToSync) { it.copy(data = GroupData.setShowDateTime(it.data, show)) }

    suspend fun setGroupTaskMode(
        groupId: String,
        enabled: Boolean,
        pushToSync: Boolean = true,
    ): GroupModel? =
        editGroup(groupId, pushToSync) { it.copy(data = GroupData.setTaskMode(it.data, enabled)) }

    suspend fun archiveGroup(groupId: String, pushToSync: Boolean = true): GroupModel? =
        editGroup(groupId, pushToSync) { it.copy(archivedAt = now()) }

    suspend fun restoreGroup(groupId: String, pushToSync: Boolean = true): GroupModel? =
        editGroup(groupId, pushToSync) { it.copy(archivedAt = 0) }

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

    suspend fun saveHomeOrder(entries: List<HomeEntry>) {
        entries.forEachIndexed { index, entry ->
            if (entry.id.isEmpty()) return@forEachIndexed
            when (entry) {
                is HomeEntry.CategoryEntry ->
                    editCategory(entry.id, true) { it.copy(position = index) }
                is HomeEntry.GroupEntry -> editGroup(entry.id, true) { it.copy(position = index) }
            }
        }
    }

    suspend fun saveGroupOrder(groupIds: List<String>) {
        groupIds.forEachIndexed { index, groupId ->
            editGroup(groupId, true) { it.copy(position = index) }
        }
    }

    suspend fun archiveCategory(categoryId: String, pushToSync: Boolean = true): CategoryModel? {
        if (queries.selectCategoryById(categoryId).executeAsOneOrNull()?.title == DND) {
            return null
        }
        return editCategory(categoryId, pushToSync) { it.copy(archivedAt = now()) }
    }

    suspend fun restoreCategory(categoryId: String, pushToSync: Boolean = true): CategoryModel? =
        editCategory(categoryId, pushToSync) { it.copy(archivedAt = 0) }

    suspend fun deleteGroupCascade(groupId: String): Boolean {
        val existing = queries.selectGroupById(groupId).executeAsOneOrNull() ?: return false
        val model = existing.toModel()
        queries.selectItemsInGroupAll(groupId).executeAsList().forEach { deleteItem(it) }
        queries.deleteGroup(groupId)
        enqueue(TABLE_GROUP, model.copy(updatedAt = now()).toMap(), deleteTask = DELETE_TASK)
        return true
    }

    suspend fun deleteCategoryCascade(categoryId: String): Boolean {
        val existing = queries.selectCategoryById(categoryId).executeAsOneOrNull() ?: return false
        val model = existing.toModel()
        if (model.title == DND) return false
        queries.selectGroupsInCategoryAll(categoryId).executeAsList().forEach {
            deleteGroupCascade(it)
        }
        queries.deleteCategory(categoryId)
        enqueue(TABLE_CATEGORY, model.copy(updatedAt = now()).toMap(), deleteTask = DELETE_TASK)
        return true
    }

    private suspend fun editGroup(
        groupId: String,
        pushToSync: Boolean,
        transform: (GroupModel) -> GroupModel,
    ): GroupModel? {
        val existing = queries.selectGroupById(groupId).executeAsOneOrNull() ?: return null
        val updated =
            transform(existing.toModel()).let {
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

    suspend fun updateCategory(
        categoryId: String,
        title: String,
        color: String? = null,
    ): CategoryModel? =
        editCategory(categoryId, true) { it.copy(title = title.trim(), color = color ?: it.color) }

    private suspend fun editCategory(
        categoryId: String,
        pushToSync: Boolean,
        transform: (CategoryModel) -> CategoryModel,
    ): CategoryModel? {
        val existing = queries.selectCategoryById(categoryId).executeAsOneOrNull() ?: return null
        val updated =
            transform(existing.toModel()).let {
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

    suspend fun createItem(
        groupId: String,
        text: String,
        type: ItemType = ItemType.TEXT,
        data: String? = null,
        replyTo: ReplyData? = null,
    ): ItemModel {
        require(text.isNotBlank()) { "a note needs text" }
        val at = now()
        val itemData = ReplyData.attach(data, replyTo)
        val item =
            ItemModel(
                id = randomId(),
                groupId = groupId,
                text = text,
                type = type,
                data = itemData,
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

    suspend fun createMediaItem(
        groupId: String,
        media: PreparedMedia,
        replyTo: ReplyData? = null,
    ): ItemModel {
        val at = now()
        val kind =
            when (media.type) {
                ItemType.IMAGE -> "image"
                ItemType.VIDEO -> "video"
                ItemType.AUDIO -> "audio"
                else -> "document"
            }
        val rawData =
            JsonObject(
                    buildMap<String, JsonElement> {
                        put("path", JsonPrimitive(media.path))
                        put("mime", JsonPrimitive(media.mime))
                        put("name", JsonPrimitive(media.fileName))
                        put("size", JsonPrimitive(media.size))
                        if (media.type == ItemType.DOCUMENT) {
                            put("title", JsonPrimitive(media.title))
                        }
                        media.aspect?.let { put("aspect", JsonPrimitive(it)) }
                        media.duration?.let { put("duration", JsonPrimitive(it)) }
                    }
                )
                .toString()
        val data = ReplyData.attach(rawData, replyTo) ?: rawData
        val item =
            ItemModel(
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

    suspend fun createLocationItem(
        groupId: String,
        latitude: Double,
        longitude: Double,
        replyTo: ReplyData? = null,
    ): ItemModel =
        createRichItem(
            groupId = groupId,
            text = "DND|#location",
            type = ItemType.LOCATION,
            thumbnail = null,
            data =
                ReplyData.attach(
                    JsonObject(
                            mapOf(
                                "lat" to JsonPrimitive(latitude),
                                "lng" to JsonPrimitive(longitude),
                            )
                        )
                        .toString(),
                    replyTo,
                )!!,
        )

    suspend fun createContactItem(
        groupId: String,
        contact: ContactEntry,
        replyTo: ReplyData? = null,
    ): ItemModel {
        val info =
            ContactInfo(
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
            data = ReplyData.attach(ContactData.encode(info), replyTo)!!,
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
        val item =
            ItemModel(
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
        enqueue(TABLE_ITEM, item.toMap(), mediaChanges = thumbnail != null)
        return item
    }

    suspend fun updateItem(itemId: String, text: String, pushToSync: Boolean = true): ItemModel? {
        require(text.isNotBlank()) { "a note needs text" }
        return editItem(itemId, pushToSync) { it.copy(text = text) }
    }

    suspend fun moveItem(itemId: String, groupId: String, pushToSync: Boolean = true): ItemModel? =
        editItem(itemId, pushToSync) { it.copy(groupId = groupId) }

    suspend fun updateItemData(
        itemId: String,
        data: String?,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) { it.copy(data = data) }

    suspend fun updateContactItem(
        itemId: String,
        data: String,
        text: String,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) { it.copy(data = data, text = text) }

    suspend fun setItemType(
        itemId: String,
        type: ItemType,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) { it.copy(type = type) }

    suspend fun setItemCompleted(
        itemId: String,
        completed: Boolean,
        pushToSync: Boolean = true,
    ): ItemModel? =
        setItemType(
            itemId = itemId,
            type = if (completed) ItemType.COMPLETED_TASK else ItemType.TASK,
            pushToSync = pushToSync,
        )

    suspend fun setItemStarred(
        itemId: String,
        starred: Boolean,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) { it.copy(starred = if (starred) 1 else 0) }

    suspend fun setItemPinned(
        itemId: String,
        pinned: Boolean,
        pushToSync: Boolean = true,
    ): ItemModel? = editItem(itemId, pushToSync) { it.copy(pinned = if (pinned) 1 else 0) }

    suspend fun archiveItem(itemId: String, pushToSync: Boolean = true): ItemModel? =
        editItem(itemId, pushToSync) { it.copy(archivedAt = now()) }

    suspend fun restoreItem(itemId: String, pushToSync: Boolean = true): ItemModel? =
        editItem(itemId, pushToSync) { it.copy(archivedAt = 0) }

    private suspend fun editItem(
        itemId: String,
        pushToSync: Boolean,
        transform: (ItemModel) -> ItemModel,
    ): ItemModel? {
        val existing = queries.selectItemById(itemId).executeAsOneOrNull() ?: return null
        val updated =
            transform(existing.toModel()).let {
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

    suspend fun deleteItem(itemId: String): ItemModel? {
        val existing = queries.selectItemById(itemId).executeAsOneOrNull() ?: return null
        val model = existing.toModel()
        val deleteTask = mediaDeleteTask(existing, itemId)
        database.transaction {
            queries.deleteItemFile(itemId)
            queries.deleteItem(itemId)
        }
        enqueue(TABLE_ITEM, model.copy(updatedAt = now()).toMap(), deleteTask = deleteTask)
        return model
    }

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

    suspend fun pushLocalContent(): Boolean =
        withContext(queryDispatcher) {
            if (preferences.get(SyncPreferenceKeys.PUSHED_LOCAL_CONTENT_FOR_SYNC) == "yes") {
                return@withContext false
            }
            if (session() == null) return@withContext false
            preferences.put(SyncPreferenceKeys.HAS_ENCRYPTION_KEYS, "yes")
            // Build every change first, then write the batch in one
            // transaction: committing per row made the first sync crawl.
            val pending = mutableListOf<Change>()
            queries.selectAllCategories().executeAsList().forEach {
                buildChange(
                        TABLE_CATEGORY,
                        it.toModel().toMap(),
                        mediaChanges = it.thumbnail != null,
                    )
                    ?.let { change -> pending += change }
            }
            queries.selectAllGroups().executeAsList().forEach {
                buildChange(TABLE_GROUP, it.toModel().toMap(), mediaChanges = it.thumbnail != null)
                    ?.let { change -> pending += change }
            }
            queries.selectAllItems().executeAsList().forEach {
                val itemType = ItemType.fromValue(it.type?.toInt())
                val hasMedia =
                    it.thumbnail != null ||
                        itemType == ItemType.IMAGE ||
                        itemType == ItemType.VIDEO ||
                        itemType == ItemType.AUDIO ||
                        itemType == ItemType.DOCUMENT
                buildChange(TABLE_ITEM, it.toModel().toMap(), mediaChanges = hasMedia)?.let { change
                    ->
                    pending += change
                }
            }
            changes.upcertAll(pending)
            preferences.put(SyncPreferenceKeys.PUSHED_LOCAL_CONTENT_FOR_SYNC, "yes")
            onChanged()
            true
        }

    private suspend fun enqueue(
        table: String,
        map: Map<String, Any?>,
        deleteTask: Int = 0,
        mediaChanges: Boolean = false,
    ) {
        if (preferences.get(SyncPreferenceKeys.HAS_ENCRYPTION_KEYS) != "yes") return
        if (session() == null) {
            preferences.delete(SyncPreferenceKeys.PUSHED_LOCAL_CONTENT_FOR_SYNC)
            return
        }
        queueChange(table, map, deleteTask, mediaChanges)
    }

    private suspend fun queueChange(
        table: String,
        map: Map<String, Any?>,
        deleteTask: Int = 0,
        mediaChanges: Boolean = false,
    ) {
        val change = buildChange(table, map, deleteTask, mediaChanges) ?: return
        changes.upcert(change)
        onChanged()
    }

    private suspend fun buildChange(
        table: String,
        map: Map<String, Any?>,
        deleteTask: Int = 0,
        mediaChanges: Boolean = false,
    ): Change? {
        val active = session() ?: return null
        val rowId = map["id"] as? String
        val pending =
            rowId?.let { id ->
                changes.get("${active.userId}|$id")?.let { SyncChangeTask.fromValue(it.type) }
            }
        return enqueuer
            .build(
                row = JsonObject(map.mapValues { (_, value) -> value.toJsonElement() }),
                table = table,
                masterKey = active.masterKey,
                userId = active.userId,
                deviceId = active.deviceId,
                deleteTask = deleteTask,
                mediaChanges = mediaChanges,
                pending = pending,
            )
            .change
    }

    private fun Any?.toJsonElement(): JsonElement =
        when (this) {
            null -> JsonNull
            is JsonElement -> this
            is String -> JsonPrimitive(this)
            is Number -> JsonPrimitive(this)
            is Boolean -> JsonPrimitive(this)
            else -> JsonPrimitive(toString())
        }

    private fun randomId(): String =
        kotlin.random.Random.Default.nextBytes(16).joinToString("") { "%02x".format(it) }

    companion object {
        const val DND = "DND"

        const val SEARCH_PAGE_SIZE = 10

        const val TABLE_CATEGORY = "category"
        const val TABLE_GROUP = "itemgroup"
        const val TABLE_ITEM = "item"

        const val DELETE_TASK = 1

        const val DELETE_TASK_FILE = 2

        const val SEEDED_DEFAULTS = "seeded_defaults"

        private val WHITESPACE = Regex("\\s+")

        val COLORS =
            listOf(
                "#06b6d4",
                "#0ea5e9",
                "#3b82f6",
                "#6366f1",
                "#8b5cf6",
                "#ec4899",
                "#14b8a6",
                "#22c55e",
                "#84cc16",
                "#eab308",
                "#f97316",
                "#ef4444",
            )

        fun colorFor(index: Int): String = COLORS[index % COLORS.size]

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
