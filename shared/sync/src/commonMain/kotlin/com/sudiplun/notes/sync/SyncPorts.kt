package com.sudiplun.notes.sync

import kotlinx.serialization.json.JsonObject

/** Keys stored in the local `preferences` table, matching the Flutter app. */
object SyncPreferenceKeys {
    const val LAST_CHANGES_FETCHED_AT = "last_changes_fetched_at"
    const val HAS_VALID_PLAN = "has_valid_plan"
    const val SYNC_RUNNING_AT = "sync_running_at"
    const val DEVICE_ID = "device_id"
    const val DEVICE_REGISTERED = "device_registered"
    const val HAS_ENCRYPTION_KEYS = "has_encryption_keys"
    const val PUSHED_LOCAL_CONTENT_FOR_SYNC = "pushed_local_content_for_sync"
}

/** Minimal preference access; implemented over SQLDelight by the app layer. */
interface SyncPreferences {
    suspend fun get(key: String): String?
    suspend fun put(key: String, value: String)
    suspend fun delete(key: String)
}

/**
 * Platform resolver for media file locations, port of Dart `getFilePath`:
 * `documentsDir/<mediaDir>/<mimeDirectory>/<fileName>`.
 *
 * The media directory (a secure-storage value in Flutter) is supplied by the
 * platform implementation; shared code only asks for the final path and whether
 * the file is present.
 */
interface LocalMediaPaths {
    /** @param mimeDirectory the first segment of the item's MIME type (`image`). */
    suspend fun filePath(mimeDirectory: String, fileName: String): String
    suspend fun exists(path: String): Boolean

    companion object {
        /** Flutter's default secure-storage `media_dir` value. */
        const val DEFAULT_MEDIA_DIR = "ntsmedia"
    }
}

/**
 * Applies decrypted server rows to the local entity tables.
 *
 * Implementations must reproduce `upcertFromServer` semantics:
 *  - insert when the row is absent;
 *  - update only when the incoming `updated_at` is strictly newer;
 *  - preserve the local thumbnail when the incoming row has none (thumbnails
 *    travel through their own sync step);
 *  - for `item`, create a placeholder `itemgroup` (under DND, `updated_at = 0`)
 *    when the parent group has not arrived yet.
 */
interface LocalRowStore {
    suspend fun upsertFromServer(table: String, rowId: String, row: JsonObject, hasThumbnail: Boolean)

    /** Port of `deletedFromServer`: unconditional cascade delete by row id. */
    suspend fun deleteFromServer(table: String, rowId: String)

    /**
     * The row's `data` map as stored locally, after any path rewrite. Used to
     * seed the media change so a download targets the local file location.
     * Returns null when the store does not expose it.
     */
    suspend fun localData(table: String, rowId: String): JsonObject? = null
}
