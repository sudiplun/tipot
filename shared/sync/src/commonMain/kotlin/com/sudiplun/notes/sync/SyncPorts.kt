package com.sudiplun.notes.sync

import kotlinx.serialization.json.JsonObject

/** Keys stored in the local `preferences` table, matching the Flutter app. */
object SyncPreferenceKeys {
    const val LAST_CHANGES_FETCHED_AT = "last_changes_fetched_at"
    const val HAS_VALID_PLAN = "has_valid_plan"
    const val SYNC_RUNNING_AT = "sync_running_at"
}

/** Minimal preference access; implemented over SQLDelight by the app layer. */
interface SyncPreferences {
    suspend fun get(key: String): String?
    suspend fun put(key: String, value: String)
    suspend fun delete(key: String)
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
}
