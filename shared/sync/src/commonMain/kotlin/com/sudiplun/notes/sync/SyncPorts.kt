package com.sudiplun.notes.sync

import com.sudiplun.notes.core.SyncState
import kotlinx.serialization.json.JsonObject

object SyncPreferenceKeys {
    const val LAST_CHANGES_FETCHED_AT = "last_changes_fetched_at"
    const val HAS_VALID_PLAN = "has_valid_plan"
    const val SYNC_RUNNING_AT = "sync_running_at"
    const val DEVICE_ID = "device_id"
    const val DEVICE_REGISTERED = "device_registered"
    const val HAS_ENCRYPTION_KEYS = "has_encryption_keys"
    const val PUSHED_LOCAL_CONTENT_FOR_SYNC = "pushed_local_content_for_sync"
}

interface SyncPreferences {
    suspend fun get(key: String): String?

    suspend fun put(key: String, value: String)

    suspend fun delete(key: String)
}

interface LocalMediaPaths {
    suspend fun filePath(mimeDirectory: String, fileName: String): String

    suspend fun exists(path: String): Boolean

    companion object {
        const val DEFAULT_MEDIA_DIR = "ntsmedia"
    }
}

/** One decrypted change ready to be written to the local store. */
data class ServerRow(
    val table: String,
    val rowId: String,
    val row: JsonObject,
    val hasThumbnail: Boolean,
    val deleted: Boolean,
)

interface LocalRowStore {
    suspend fun upsertFromServer(
        table: String,
        rowId: String,
        row: JsonObject,
        hasThumbnail: Boolean,
    )

    suspend fun deleteFromServer(table: String, rowId: String)

    suspend fun localData(table: String, rowId: String): JsonObject? = null

    /** The row's stored `updated_at`, used to detect a local write that won. */
    suspend fun updatedAt(table: String, rowId: String): Long? = null

    suspend fun setRowState(table: String, rowId: String, state: SyncState) {}

    /**
     * Writes a fetched batch. Implementations backed by a database should wrap
     * the whole batch in one transaction: a commit per row is what made a
     * large sync take seconds.
     */
    suspend fun applyServerRows(rows: List<ServerRow>) {
        for (row in rows) {
            if (row.deleted) {
                deleteFromServer(row.table, row.rowId)
            } else {
                upsertFromServer(row.table, row.rowId, row.row, row.hasThumbnail)
            }
        }
    }
}
