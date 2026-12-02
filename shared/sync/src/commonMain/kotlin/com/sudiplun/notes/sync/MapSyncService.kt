package com.sudiplun.notes.sync

import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.core.SyncStateMachine
import com.sudiplun.notes.core.model.Change
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.database.ChangeQueue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

data class PushResult(
    val pushed: Int,
    /** True when the `item` batch hit the 100-row cap. */
    val hasMore: Boolean,
)

data class FetchResult(
    val applied: Int,
    /** Rows that failed on both the first pass and the retry. */
    val failed: Int,
)

/** The map half of a sync cycle, as driven by the orchestrator. */
interface MapSyncSteps {
    suspend fun push(): PushResult
    suspend fun fetch(): FetchResult
}

/**
 * Map half of the sync cycle: encrypted `category` / `itemgroup` / `item`
 * payloads. Ports `pushMapChanges` and `fetchMapChanges` from utils_sync.dart;
 * thumbnails and media files are separate steps handled by later services.
 *
 * Media download steps discovered while applying rows are written to the same
 * `change` queue the Flutter app uses (`fetchThumbnail`, `fetchFile`, …), so a
 * single queue drives both implementations.
 */
class MapSyncService(
    private val crypto: CryptoService,
    private val changes: ChangeQueue,
    private val remote: RemoteSyncApi,
    private val preferences: SyncPreferences,
    private val store: LocalRowStore,
    private val userId: String,
    private val deviceId: String,
    private val masterKey: suspend () -> ByteArray?,
    /** Injectable clock; the cursor must be taken before the fetch request. */
    private val nowIso: () -> String,
) : MapSyncSteps {
    /**
     * Push one batch per table in Flutter's order, all in a single
     * `push_changes` invocation, then advance each queued change one step.
     */
    override suspend fun push(): PushResult {
        val key = masterKey() ?: return PushResult(0, false)

        val batches = mutableListOf<TableChanges>()
        val queued = mutableListOf<Change>()
        var hasMore = false

        for (table in SYNC_TABLES) {
            val limit = if (table == "item") ITEM_BATCH_LIMIT.toLong() else Long.MAX_VALUE
            val rows = changes.forTableAndTypes(table, MAP_PUSH_TASKS, limit)
            if (rows.isEmpty()) continue
            val payloads = rows.mapNotNull { it.decodedData() }
            if (payloads.isEmpty()) continue
            batches += TableChanges(table, payloads)
            queued += rows
            if (table == "item" && rows.size >= ITEM_BATCH_LIMIT) hasMore = true
        }

        if (batches.isEmpty()) return PushResult(0, false)

        try {
            remote.pushChanges(deviceId, batches)
        } catch (e: RemoteSyncException) {
            // Dart clears the plan flag and keeps the changes queued for retry.
            if (e.planExpired) preferences.put(SyncPreferenceKeys.HAS_VALID_PLAN, "no")
            throw e
        }
        for (change in queued) {
            val current = SyncChangeTask.fromValue(change.type) ?: continue
            val next = SyncStateMachine.nextTaskType(current)
            if (next == SyncChangeTask.DELETE) {
                changes.delete(change.id)
            } else {
                changes.updateType(change.id, next)
            }
        }
        preferences.put(SyncPreferenceKeys.HAS_VALID_PLAN, "yes")
        return PushResult(queued.size, hasMore)
    }

    /**
     * Fetch and apply remote rows. Failed rows are retried once after the batch
     * because a child may fail only until its parent (category/group) is
     * applied. The cursor is saved only when at least one table key was
     * returned, and it is the time taken *before* the request.
     */
    override suspend fun fetch(): FetchResult {
        val key = masterKey() ?: return FetchResult(0, 0)
        val lastAt = preferences.get(SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT)
            ?: INITIAL_CHANGE_CURSOR
        val cursorBeforeFetch = nowIso()

        val response = try {
            remote.fetchChanges(deviceId, lastAt)
        } catch (e: RemoteSyncException) {
            if (e.planExpired) preferences.put(SyncPreferenceKeys.HAS_VALID_PLAN, "no")
            throw e
        }
        var applied = 0
        val failed = mutableListOf<Pair<String, EncryptedChangeRow>>()

        for (table in SYNC_TABLES) {
            val rows = response[table] ?: continue
            for (element in rows) {
                val row = runCatching { EncryptedChangeRow.fromJson(element) }.getOrNull()
                    ?: continue
                try {
                    if (applyRow(table, row, key)) applied++
                } catch (t: Throwable) {
                    failed += table to row
                }
            }
        }

        var stillFailing = 0
        for ((table, row) in failed) {
            try {
                if (applyRow(table, row, key)) applied++ else stillFailing++
            } catch (t: Throwable) {
                stillFailing++
            }
        }

        // The Dart app treats the presence of a table key as "had changes",
        // even if the list is empty, and still advances the cursor.
        if (response.isNotEmpty()) {
            preferences.put(SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT, cursorBeforeFetch)
        }
        preferences.put(SyncPreferenceKeys.HAS_VALID_PLAN, "yes")
        return FetchResult(applied, stillFailing)
    }

    private suspend fun applyRow(
        table: String,
        encrypted: EncryptedChangeRow,
        masterKey: ByteArray,
    ): Boolean {
        val plain = crypto.decryptChange(encrypted.toChangeCipher(), masterKey)
        val row = Json.parseToJsonElement(plain.decodeToString()) as? JsonObject ?: return false
        val rowId = row["id"]?.let { (it as? JsonPrimitive)?.contentOrNull } ?: return false
        val deleted = row["deleted"]?.let { (it as? JsonPrimitive)?.intOrNull } ?: 0
        val hasThumbnail =
            (row["thumbnail"]?.let { (it as? JsonPrimitive)?.intOrNull } ?: 0) == 1

        if (deleted > 0) {
            store.deleteFromServer(table, rowId)
            return true
        }

        val clean = JsonObject(row.filterKeys { it != "deleted" && it != "thumbnail" })
        store.upsertFromServer(table, rowId, clean, hasThumbnail)

        val task = mediaTaskFor(table, clean, hasThumbnail)
        if (task != null) {
            // Prefer the stored data: the store rewrites data.path to the local
            // media location, and a later file download must write there.
            val mediaData = store.localData(table, rowId) ?: decodeDataMap(clean["data"])
            changes.upcert(
                Change(
                    id = encrypted.id,
                    name = table,
                    data = "",
                    type = task.value,
                    thumbnail = null,
                    map = mediaData?.toString(),
                ),
            )
        }
        return true
    }

    private fun Change.decodedData(): JsonObject? =
        runCatching { Json.parseToJsonElement(data) as? JsonObject }.getOrNull()

    companion object {
        const val ITEM_BATCH_LIMIT = 100

        /**
         * Port of the media-step selection at the end of `applyFetchedRow`.
         * Returns null when the row has no media to download.
         */
        fun mediaTaskFor(
            table: String,
            row: JsonObject,
            hasThumbnail: Boolean,
        ): SyncChangeTask? = when (table) {
            "category", "itemgroup" ->
                if (hasThumbnail) SyncChangeTask.FETCH_THUMBNAIL else null

            "item" -> when (ItemType.fromValue((row["type"] as? JsonPrimitive)?.intOrNull)) {
                ItemType.DOCUMENT,
                ItemType.AUDIO,
                -> SyncChangeTask.FETCH_FILE

                ItemType.IMAGE,
                ItemType.VIDEO,
                -> SyncChangeTask.FETCH_THUMBNAIL_FILE

                ItemType.CONTACT ->
                    if (hasThumbnail) SyncChangeTask.FETCH_THUMBNAIL else null

                else -> null
            }

            else -> null
        }

        private fun decodeDataMap(value: kotlinx.serialization.json.JsonElement?): JsonObject? =
            when (value) {
                is JsonObject -> value
                is JsonPrimitive -> value.contentOrNull?.let {
                    runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull()
                }
                else -> null
            }
    }
}
