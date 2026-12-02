package com.sudiplun.notes.sync

import com.sudiplun.notes.core.MapCodec
import com.sudiplun.notes.core.SyncState
import com.sudiplun.notes.database.Files
import com.sudiplun.notes.database.NoteSafeDatabase
import com.sudiplun.notes.core.model.Category as CategoryModel
import com.sudiplun.notes.core.model.Group as GroupModel
import com.sudiplun.notes.core.model.Item as ItemModel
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

/** `SyncPreferences` over the local `preferences` table. */
class SqlDelightSyncPreferences(private val database: NoteSafeDatabase) : SyncPreferences {
    private val queries get() = database.notesQueries

    override suspend fun get(key: String): String? =
        queries.selectPreferenceById(key).executeAsOneOrNull()?.value_

    override suspend fun put(key: String, value: String) {
        queries.insertPreference(key, value)
    }

    override suspend fun delete(key: String) {
        queries.deletePreference(key)
    }
}

/**
 * Applies decrypted server rows to the SQLDelight entity tables, reproducing
 * `upcertFromServer` / `deletedFromServer` from the Flutter models:
 *  - insert when absent, otherwise update only when `updated_at` is newer;
 *  - keep the existing thumbnail when the incoming row does not carry one;
 *  - remap groups whose category is unknown (and items with no group) under DND;
 *  - rewrite an item's `data.path` to the local media path (when a
 *    [LocalMediaPaths] is supplied) and register the existing file in
 *    `itemfile`;
 *  - deletes cascade unconditionally.
 */
class SqlDelightLocalRowStore(
    private val database: NoteSafeDatabase,
    private val mediaPaths: LocalMediaPaths? = null,
) : LocalRowStore {
    private val queries get() = database.notesQueries

    override suspend fun upsertFromServer(
        table: String,
        rowId: String,
        row: JsonObject,
        hasThumbnail: Boolean,
    ) {
        // The thumbnail travels through its own sync step, so [hasThumbnail]
        // only describes the remote row; the local value is never cleared.
        val map = row.toDartMap().toMutableMap()
        map["id"] = rowId
        when (table) {
            "category" -> upsertCategory(map)
            "itemgroup" -> upsertGroup(map)
            "item" -> upsertItem(map)
        }
    }

    override suspend fun deleteFromServer(table: String, rowId: String) {
        when (table) {
            "category" -> deleteCategoryCascade(rowId)
            "itemgroup" -> deleteGroupCascade(rowId)
            "item" -> deleteItemCascade(rowId)
        }
    }

    override suspend fun localData(table: String, rowId: String): JsonObject? {
        val data = when (table) {
            "item" -> queries.selectItemById(rowId).executeAsOneOrNull()?.data_
            "itemgroup" -> queries.selectGroupById(rowId).executeAsOneOrNull()?.data_
            else -> null
        }
        return parseJsonObject(data)
    }

    // ------------------------------------------------------------------
    // category
    // ------------------------------------------------------------------

    private fun upsertCategory(map: Map<String, Any?>) {
        val model = CategoryModel.fromMap(map)
        val existing = queries.selectCategoryById(model.id).executeAsOneOrNull()
        // Dart's toMap() substitutes a default title on write.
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

    private fun deleteCategoryCascade(id: String) = database.transaction {
        // Delete children explicitly: the driver does not guarantee
        // `PRAGMA foreign_keys=ON`.
        queries.selectGroupsInCategoryAll(id).executeAsList().forEach { deleteGroupCascade(it) }
        queries.deleteCategory(id)
    }

    // ------------------------------------------------------------------
    // itemgroup
    // ------------------------------------------------------------------

    private fun upsertGroup(row: Map<String, Any?>) {
        val map = row.toMutableMap()
        val requested = map["category_id"] as? String
        if (requested.isNullOrEmpty() ||
            queries.selectCategoryById(requested).executeAsOneOrNull() == null
        ) {
            // Dart's fromMap also remaps a group whose category has not arrived.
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

    private fun deleteGroupCascade(id: String) = database.transaction {
        queries.selectItemsInGroupAll(id).executeAsList().forEach { deleteItemCascade(it) }
        queries.deleteGroup(id)
    }

    // ------------------------------------------------------------------
    // item
    // ------------------------------------------------------------------

    private suspend fun upsertItem(row: Map<String, Any?>) {
        // The foreign key requires the parent group to exist first.
        ensureGroupExists(row["group_id"] as? String)
        // Dart applyFetchedRow rewrites data.path to the local media path so a
        // file received from another device can be opened here.
        val map = row.toMutableMap()
        val media = rewriteMediaPath(map)
        val model = ItemModel.fromMap(map)
        val id = model.id ?: return
        val existing = queries.selectItemById(id).executeAsOneOrNull()
        val thumbnail = MapCodec.bytesToBase64(model.thumbnail)
        // Fetched notes are stored as already downloaded (Dart does the same).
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

        // The file may already exist locally (for example a duplicate note
        // sharing the same file); record it so deletion can reason about it.
        registerItemFile(id, media)
    }

    /**
     * Rewrites `data.path` for an item that carries a file. Returns the file
     * name and resolved local path, or null when there is nothing to rewrite.
     */
    private suspend fun rewriteMediaPath(map: MutableMap<String, Any?>): MediaFile? {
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
        return MediaFile(fileName, localPath)
    }

    private suspend fun registerItemFile(itemId: String, media: MediaFile?) {
        if (media == null) return
        val resolver = mediaPaths ?: return
        if (!resolver.exists(media.path)) return
        if (queries.selectItemFileById(itemId).executeAsOneOrNull() == null) {
            queries.insertItemFile(itemId, media.fileName)
        }
    }

    private fun parseJsonObject(value: Any?): JsonObject? = when (value) {
        is JsonObject -> value
        is String -> runCatching {
            Json.parseToJsonElement(value) as? JsonObject
        }.getOrNull()
        else -> null
    }

    private fun deleteItemCascade(id: String) = database.transaction {
        queries.deleteItemFile(id)
        queries.deleteItem(id)
    }

    /**
     * Dart `ensureGroupExists`: insert a placeholder group under DND with
     * `updated_at = 0`, so a real group row always overwrites it when it
     * arrives.
     */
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

    /** Returns the DND category id, creating the DND row when it is missing. */
    private fun dndCategoryId(): String {
        queries.selectCategoryByTitle("DND").executeAsOneOrNull()?.let { return it.id }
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

/** Local thumbnail column access used by [ThumbnailService]. */
class SqlDelightThumbnailStore(private val database: NoteSafeDatabase) : LocalThumbnailStore {
    private val queries get() = database.notesQueries

    override suspend fun getThumbnail(table: String, rowId: String): ByteArray? {
        val encoded = when (table) {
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

    override suspend fun rowExists(table: String, rowId: String): Boolean = when (table) {
        "category" -> queries.selectCategoryById(rowId).executeAsOneOrNull() != null
        "itemgroup" -> queries.selectGroupById(rowId).executeAsOneOrNull() != null
        "item" -> queries.selectItemById(rowId).executeAsOneOrNull() != null
        else -> false
    }
}

/**
 * Local `files` rows for [FileService], plus the row helpers the file steps
 * need (`itemExists`, `deleteItemWithChange`, `setRowState`).
 *
 * `files` keeps the encrypted upload metadata; the plaintext path in `path`
 * is the local source of an upload or the destination of a download.
 */
class SqlDelightFileStore(private val database: NoteSafeDatabase) : LocalFileStore {
    private val queries get() = database.notesQueries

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
        // `files.change_id` cascades on delete in the Dart schema; the driver
        // here does not enable foreign keys, so drop the rows explicitly.
        queries.selectFilesForChange(changeId).executeAsList()
            .forEach { queries.deleteFile(it.id) }
        val rowId = changeId.substringAfter('|', "")
        if (rowId.isNotEmpty()) {
            // `change.deleteWithItem`: the note (and its itemfile row) goes
            // before the queued change so the foreign key stays satisfied.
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

private fun Files.toFileRow() = FileRow(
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

/**
 * Converts a decrypted row into the loosely typed map the model `fromMap`
 * helpers expect. Nested objects/arrays keep their JSON text because the core
 * models store `data` as a string.
 */
private fun JsonObject.toDartMap(): Map<String, Any?> =
    entries.associate { (key, value) -> key to value.toDartValue() }

private fun JsonElement.toDartValue(): Any? = when (this) {
    is JsonNull -> null
    is JsonObject, is JsonArray -> toString()
    is JsonPrimitive -> when {
        isString -> content
        booleanOrNull != null -> booleanOrNull
        longOrNull != null -> longOrNull
        doubleOrNull != null -> doubleOrNull
        else -> content
    }
}
