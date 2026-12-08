package com.sudiplun.notes.sync

import com.sudiplun.notes.core.MapCodec
import com.sudiplun.notes.core.SyncState
import com.sudiplun.notes.core.model.Category as CategoryModel
import com.sudiplun.notes.core.model.Group as GroupModel
import com.sudiplun.notes.core.model.Item as ItemModel
import com.sudiplun.notes.database.Files
import com.sudiplun.notes.database.NoteSafeDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

class SqlDelightSyncPreferences(private val database: NoteSafeDatabase) : SyncPreferences {
    private val queries
        get() = database.notesQueries

    override suspend fun get(key: String): String? =
        queries.selectPreferenceById(key).executeAsOneOrNull()?.value_

    override suspend fun put(key: String, value: String) {
        queries.insertPreference(key, value)
    }

    override suspend fun delete(key: String) {
        queries.deletePreference(key)
    }
}

class SqlDelightLocalRowStore(
    private val database: NoteSafeDatabase,
    private val mediaPaths: LocalMediaPaths? = null,
) : LocalRowStore {
    private val queries
        get() = database.notesQueries

    override suspend fun upsertFromServer(
        table: String,
        rowId: String,
        row: JsonObject,
        hasThumbnail: Boolean,
    ) {
        val map = row.toDartMap().toMutableMap()
        map["id"] = rowId
        when (table) {
            "category" -> upsertCategory(map)
            "itemgroup" -> upsertGroup(map)
            "item" -> upsertItem(map, prepareMedia(map))
        }
    }

    override suspend fun deleteFromServer(table: String, rowId: String) {
        when (table) {
            "category" -> deleteCategoryCascade(rowId)
            "itemgroup" -> deleteGroupCascade(rowId)
            "item" -> deleteItemCascade(rowId)
        }
    }

    override suspend fun applyServerRows(rows: List<ServerRow>) {
        if (rows.isEmpty()) return
        // Resolve media paths outside the transaction (the resolver is
        // suspending), then write the whole page in one commit.
        val prepared =
            rows.map { row ->
                if (row.deleted || row.table != "item") {
                    PreparedRow(row, mutableMapOf(), null)
                } else {
                    val map = row.row.toDartMap().toMutableMap()
                    map["id"] = row.rowId
                    PreparedRow(row, map, prepareMedia(map))
                }
            }
        database.transaction {
            for (preparedRow in prepared) {
                val row = preparedRow.row
                when {
                    row.deleted ->
                        when (row.table) {
                            "category" -> deleteCategoryCascade(row.rowId)
                            "itemgroup" -> deleteGroupCascade(row.rowId)
                            "item" -> deleteItemCascade(row.rowId)
                        }

                    row.table == "item" -> upsertItem(preparedRow.map, preparedRow.media)
                    row.table == "category" -> {
                        val map = row.row.toDartMap().toMutableMap()
                        map["id"] = row.rowId
                        upsertCategory(map)
                    }

                    row.table == "itemgroup" -> {
                        val map = row.row.toDartMap().toMutableMap()
                        map["id"] = row.rowId
                        upsertGroup(map)
                    }
                }
            }
        }
    }

    override suspend fun setRowState(table: String, rowId: String, state: SyncState) {
        val value = state.value.toLong()
        when (table) {
            "category" -> queries.updateCategoryState(value, rowId)
            "itemgroup" -> queries.updateGroupState(value, rowId)
            "item" -> queries.updateItemState(value, rowId)
        }
    }

    override suspend fun updatedAt(table: String, rowId: String): Long? =
        when (table) {
            "category" -> queries.selectCategoryById(rowId).executeAsOneOrNull()?.updated_at
            "itemgroup" -> queries.selectGroupById(rowId).executeAsOneOrNull()?.updated_at
            "item" -> queries.selectItemById(rowId).executeAsOneOrNull()?.updated_at
            else -> null
        }

    override suspend fun localData(table: String, rowId: String): JsonObject? {
        val data =
            when (table) {
                "item" -> queries.selectItemById(rowId).executeAsOneOrNull()?.data_
                "itemgroup" -> queries.selectGroupById(rowId).executeAsOneOrNull()?.data_
                else -> null
            }
        return parseJsonObject(data)
    }

    private fun upsertCategory(map: Map<String, Any?>) {
        val model = CategoryModel.fromMap(map)
        val existing = queries.selectCategoryById(model.id).executeAsOneOrNull()
        val title = if (model.title.isEmpty()) "Category" else model.title
        val thumbnail = MapCodec.bytesToBase64(model.thumbnail)

        if (existing == null) {
            queries.insertCategory(
                id = model.id,
                profile_id = model.profileId,
                title = title,
                color = model.color,
                position = model.position.toLong(),
                archived_at = model.archivedAt.toLong(),
                at = model.at,
                state = model.state.toLong(),
                updated_at = model.updatedAt,
                thumbnail = thumbnail,
            )
        } else if (model.updatedAt > (existing.updated_at ?: 0L)) {
            queries.updateCategory(
                profile_id = model.profileId,
                title = title,
                color = model.color,
                position = model.position.toLong(),
                archived_at = model.archivedAt.toLong(),
                at = model.at,
                state = model.state.toLong(),
                updated_at = model.updatedAt,
                thumbnail = thumbnail ?: existing.thumbnail,
                id = model.id,
            )
        }
    }

    private fun deleteCategoryCascade(id: String) =
        database.transaction {
            queries.selectGroupsInCategoryAll(id).executeAsList().forEach { deleteGroupCascade(it) }
            queries.deleteCategory(id)
        }

    private fun upsertGroup(row: Map<String, Any?>) {
        val map = row.toMutableMap()
        val requested = map["category_id"] as? String
        if (
            requested.isNullOrEmpty() ||
                queries.selectCategoryById(requested).executeAsOneOrNull() == null
        ) {
            map["category_id"] = dndCategoryId()
        }
        val model = GroupModel.fromMap(map)
        val id = model.id ?: return
        val existing = queries.selectGroupById(id).executeAsOneOrNull()
        val thumbnail = MapCodec.bytesToBase64(model.thumbnail)

        if (existing == null) {
            queries.insertGroup(
                id = id,
                category_id = model.categoryId,
                title = model.title,
                pinned = model.pinned.toLong(),
                position = model.position.toLong(),
                archived_at = model.archivedAt.toLong(),
                color = model.color,
                at = model.at,
                updated_at = model.updatedAt,
                thumbnail = thumbnail,
                data_ = model.data,
                state = model.state.toLong(),
            )
        } else if (model.updatedAt > (existing.updated_at ?: 0L)) {
            queries.updateGroup(
                category_id = model.categoryId,
                title = model.title,
                pinned = model.pinned.toLong(),
                position = model.position.toLong(),
                archived_at = model.archivedAt.toLong(),
                color = model.color,
                at = model.at,
                updated_at = model.updatedAt,
                thumbnail = thumbnail ?: existing.thumbnail,
                data_ = model.data,
                state = model.state.toLong(),
                id = id,
            )
        }
    }

    private fun deleteGroupCascade(id: String) =
        database.transaction {
            queries.selectItemsInGroupAll(id).executeAsList().forEach { deleteItemCascade(it) }
            queries.deleteGroup(id)
        }

    private fun upsertItem(row: Map<String, Any?>, media: MediaFile?) {
        ensureGroupExists(row["group_id"] as? String)
        val map = row.toMutableMap()
        val model = ItemModel.fromMap(map)
        val id = model.id ?: return
        val existing = queries.selectItemById(id).executeAsOneOrNull()
        val thumbnail = MapCodec.bytesToBase64(model.thumbnail)
        val state = SyncState.DOWNLOADED.value.toLong()

        if (existing == null) {
            queries.insertItem(
                id = id,
                group_id = model.groupId,
                text = model.text,
                starred = model.starred.toLong(),
                pinned = model.pinned.toLong(),
                archived_at = model.archivedAt.toLong(),
                type = model.type.value.toLong(),
                data_ = model.data,
                at = model.at,
                updated_at = model.updatedAt,
                thumbnail = thumbnail,
                state = state,
            )
        } else if (model.updatedAt > (existing.updated_at ?: 0L)) {
            queries.updateItem(
                group_id = model.groupId,
                text = model.text,
                starred = model.starred.toLong(),
                pinned = model.pinned.toLong(),
                archived_at = model.archivedAt.toLong(),
                type = model.type.value.toLong(),
                data_ = model.data,
                at = model.at,
                updated_at = model.updatedAt,
                thumbnail = thumbnail ?: existing.thumbnail,
                state = state,
                id = id,
            )
        }

        registerItemFile(id, media)
    }

    private suspend fun prepareMedia(map: MutableMap<String, Any?>): MediaFile? {
        val resolver = mediaPaths ?: return null
        val data = parseJsonObject(map["data"]) ?: return null
        val path = data["path"]
        if (path == null || path is JsonNull) return null
        val fileName = (data["name"] as? JsonPrimitive)?.contentOrNull ?: return null
        val mime = (data["mime"] as? JsonPrimitive)?.contentOrNull ?: return null
        if (fileName.isEmpty() || mime.isEmpty()) return null

        val localPath = resolver.filePath(mime.substringBefore('/'), fileName)
        val rewritten = JsonObject(data + ("path" to JsonPrimitive(localPath)))
        map["data"] = rewritten.toString()
        return if (resolver.exists(localPath)) MediaFile(fileName, localPath) else null
    }

    private fun registerItemFile(itemId: String, media: MediaFile?) {
        if (media == null) return
        if (queries.selectItemFileById(itemId).executeAsOneOrNull() == null) {
            queries.insertItemFile(itemId, media.fileName)
        }
    }

    private data class PreparedRow(
        val row: ServerRow,
        val map: MutableMap<String, Any?>,
        val media: MediaFile?,
    )

    private fun parseJsonObject(value: Any?): JsonObject? =
        when (value) {
            is JsonObject -> value
            is String -> runCatching { Json.parseToJsonElement(value) as? JsonObject }.getOrNull()
            else -> null
        }

    private fun deleteItemCascade(id: String) =
        database.transaction {
            queries.deleteItemFile(id)
            queries.deleteItem(id)
        }

    private fun ensureGroupExists(groupId: String?) {
        if (groupId.isNullOrEmpty()) return
        if (queries.selectGroupById(groupId).executeAsOneOrNull() != null) return
        val now = MapCodec.nowUtc()
        queries.insertGroup(
            id = groupId,
            category_id = dndCategoryId(),
            title = "",
            pinned = 0,
            position = 0,
            archived_at = 0,
            color = "#000000",
            at = now,
            updated_at = 0,
            thumbnail = null,
            data_ = null,
            state = 0,
        )
    }

    private fun dndCategoryId(): String {
        queries.selectCategoryByTitle("DND").executeAsOneOrNull()?.let {
            return it.id
        }
        val id = CategoryModel.randomId()
        val now = MapCodec.nowUtc()
        queries.insertCategory(
            id = id,
            profile_id = null,
            title = "DND",
            color = "#000000",
            position = 0,
            archived_at = 0,
            at = now,
            state = 0,
            updated_at = now,
            thumbnail = null,
        )
        return id
    }
}

class SqlDelightThumbnailStore(private val database: NoteSafeDatabase) : LocalThumbnailStore {
    private val queries
        get() = database.notesQueries

    override suspend fun getThumbnail(table: String, rowId: String): ByteArray? {
        val encoded =
            when (table) {
                "category" -> queries.selectCategoryById(rowId).executeAsOneOrNull()?.thumbnail
                "itemgroup" -> queries.selectGroupById(rowId).executeAsOneOrNull()?.thumbnail
                "item" -> queries.selectItemById(rowId).executeAsOneOrNull()?.thumbnail
                else -> null
            }
        return MapCodec.base64ToBytes(encoded)
    }

    override suspend fun saveThumbnail(table: String, rowId: String, thumbnail: ByteArray) {
        val encoded = MapCodec.bytesToBase64(thumbnail) ?: return
        when (table) {
            "category" -> queries.updateCategoryThumbnail(encoded, rowId)
            "itemgroup" -> queries.updateGroupThumbnail(encoded, rowId)
            "item" -> queries.updateItemThumbnail(encoded, rowId)
        }
    }

    override suspend fun rowExists(table: String, rowId: String): Boolean =
        when (table) {
            "category" -> queries.selectCategoryById(rowId).executeAsOneOrNull() != null
            "itemgroup" -> queries.selectGroupById(rowId).executeAsOneOrNull() != null
            "item" -> queries.selectItemById(rowId).executeAsOneOrNull() != null
            else -> false
        }

    override suspend fun setRowState(table: String, rowId: String, state: SyncState) {
        val value = state.value.toLong()
        when (table) {
            "category" -> queries.updateCategoryState(value, rowId)
            "itemgroup" -> queries.updateGroupState(value, rowId)
            "item" -> queries.updateItemState(value, rowId)
        }
    }
}

class SqlDelightFileStore(private val database: NoteSafeDatabase) : LocalFileStore {
    private val queries
        get() = database.notesQueries

    override suspend fun get(id: String): FileRow? =
        queries.selectFileById(id).executeAsOneOrNull()?.toFileRow()

    override suspend fun pendingUploads(): List<FileRow> =
        queries.selectPendingUploads().executeAsList().map { it.toFileRow() }

    override suspend fun completedUploads(): List<FileRow> =
        queries.selectCompletedUploads().executeAsList().map { it.toFileRow() }

    override suspend fun insert(row: FileRow) {
        queries.insertFile(
            id = row.id,
            change_id = row.changeId,
            path = row.path,
            size = row.size,
            parts = row.parts.toLong(),
            parts_uploaded = row.partsUploaded.toLong(),
            key_cipher = row.keyCipher,
            key_nonce = row.keyNonce,
            uploaded_at = row.uploadedAt,
            b2_id = row.b2Id,
        )
    }

    override suspend fun update(row: FileRow) {
        queries.updateFile(
            change_id = row.changeId,
            path = row.path,
            size = row.size,
            parts = row.parts.toLong(),
            parts_uploaded = row.partsUploaded.toLong(),
            key_cipher = row.keyCipher,
            key_nonce = row.keyNonce,
            uploaded_at = row.uploadedAt,
            b2_id = row.b2Id,
            id = row.id,
        )
    }

    override suspend fun delete(id: String) {
        queries.deleteFile(id)
    }

    override suspend fun itemExists(itemId: String): Boolean =
        queries.selectItemById(itemId).executeAsOneOrNull() != null

    override suspend fun deleteItemWithChange(changeId: String) {
        queries.selectFilesForChange(changeId).executeAsList().forEach { queries.deleteFile(it.id) }
        val rowId = changeId.substringAfter('|', "")
        if (rowId.isNotEmpty()) {
            queries.deleteItemFile(rowId)
            queries.deleteItem(rowId)
        }
        queries.deleteChange(changeId)
    }

    override suspend fun setRowState(table: String, rowId: String, state: SyncState) {
        val value = state.value.toLong()
        when (table) {
            "category" -> queries.updateCategoryState(value, rowId)
            "itemgroup" -> queries.updateGroupState(value, rowId)
            "item" -> queries.updateItemState(value, rowId)
        }
    }
}

private fun Files.toFileRow() =
    FileRow(
        id = id,
        changeId = change_id,
        path = path,
        size = size,
        keyCipher = key_cipher,
        keyNonce = key_nonce,
        parts = parts.toInt(),
        partsUploaded = parts_uploaded.toInt(),
        uploadedAt = uploaded_at,
        b2Id = b2_id,
    )

private data class MediaFile(val fileName: String, val path: String)

private fun JsonObject.toDartMap(): Map<String, Any?> =
    entries.associate { (key, value) -> key to value.toDartValue() }

private fun JsonElement.toDartValue(): Any? =
    when (this) {
        is JsonNull -> null
        is JsonObject,
        is JsonArray -> toString()
        is JsonPrimitive ->
            when {
                isString -> content
                booleanOrNull != null -> booleanOrNull
                longOrNull != null -> longOrNull
                doubleOrNull != null -> doubleOrNull
                else -> content
            }
    }
