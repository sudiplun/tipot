package com.sudiplun.notes.sync

import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.core.SyncState
import com.sudiplun.notes.core.SyncStateMachine
import com.sudiplun.notes.core.model.Change
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.database.ChangeQueue
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

data class PushResult(val pushed: Int, val hasMore: Boolean)

data class FetchResult(val applied: Int, val failed: Int)

interface MapSyncSteps {
    suspend fun push(): PushResult

    suspend fun fetch(): FetchResult
}

class MapSyncService(
    private val crypto: CryptoService,
    private val changes: ChangeQueue,
    private val remote: RemoteSyncApi,
    private val preferences: SyncPreferences,
    private val store: LocalRowStore,
    private val userId: String,
    private val deviceId: String,
    private val masterKey: suspend () -> ByteArray?,
    private val nowIso: () -> String,
) : MapSyncSteps {
    override suspend fun push(): PushResult {
        val key = masterKey() ?: return PushResult(0, false)

        val batches = mutableListOf<TableChanges>()
        val queued = mutableListOf<Change>()
        var hasMore = false

        for (table in SYNC_TABLES) {
            val limit = if (table == "item") ITEM_BATCH_LIMIT.toLong() else Long.MAX_VALUE
            val rows = changes.forTableAndTypes(table, MAP_PUSH_TASKS, limit)
            if (rows.isEmpty()) continue
            // Advance only the changes that actually made it into the batch:
            // a row with unreadable envelope data must stay queued, otherwise
            // it is silently dropped without ever reaching the server.
            val sending = rows.mapNotNull { change -> change.decodedData()?.let { change to it } }
            if (sending.isEmpty()) continue
            batches += TableChanges(table, sending.map { it.second })
            queued += sending.map { it.first }
            if (table == "item" && rows.size >= ITEM_BATCH_LIMIT) hasMore = true
        }

        if (batches.isEmpty()) return PushResult(0, false)

        for (change in queued) {
            val rowId = change.id.substringAfter('|', "")
            if (rowId.isNotEmpty()) {
                store.setRowState(change.name, rowId, SyncState.UPLOADING)
            }
        }
        try {
            remote.pushChanges(deviceId, batches)
        } catch (e: RemoteSyncException) {
            for (change in queued) {
                val rowId = change.id.substringAfter('|', "")
                if (rowId.isNotEmpty()) {
                    store.setRowState(change.name, rowId, SyncState.INITIAL)
                }
            }
            if (e.planExpired) preferences.put(SyncPreferenceKeys.HAS_VALID_PLAN, "no")
            throw e
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            for (change in queued) {
                val rowId = change.id.substringAfter('|', "")
                if (rowId.isNotEmpty()) {
                    store.setRowState(change.name, rowId, SyncState.INITIAL)
                }
            }
            throw t
        }
        for (change in queued) {
            val current = SyncChangeTask.fromValue(change.type) ?: continue
            val rowId = change.id.substringAfter('|', "")
            val nextState = SyncStateMachine.nextSyncState(current)
            if (rowId.isNotEmpty()) {
                store.setRowState(change.name, rowId, nextState)
            }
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

    override suspend fun fetch(): FetchResult {
        val key = masterKey() ?: return FetchResult(0, 0)
        val lastAt =
            preferences.get(SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT) ?: INITIAL_CHANGE_CURSOR
        val cursorBeforeFetch = nowIso()

        val response =
            try {
                remote.fetchChanges(deviceId, lastAt)
            } catch (e: RemoteSyncException) {
                if (e.planExpired) preferences.put(SyncPreferenceKeys.HAS_VALID_PLAN, "no")
                throw e
            }
        var applied = 0
        var maxServerAt: String? = null
        val failed = mutableListOf<Pair<String, EncryptedChangeRow>>()

        for (table in SYNC_TABLES) {
            val rows = response[table] ?: continue
            for (element in rows) {
                val row =
                    runCatching { EncryptedChangeRow.fromJson(element) }.getOrNull() ?: continue
                row.serverAt
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { serverAt ->
                        if (maxServerAt == null || serverAt > maxServerAt!!) {
                            maxServerAt = serverAt
                        }
                    }
                try {
                    if (applyRow(table, row, key)) applied++
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    failed += table to row
                }
            }
        }

        var stillFailing = 0
        for ((table, row) in failed) {
            try {
                if (applyRow(table, row, key)) applied++ else stillFailing++
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                stillFailing++
            }
        }

        if (response.isNotEmpty() && stillFailing == 0) {
            preferences.put(
                SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT,
                maxServerAt ?: cursorBeforeFetch,
            )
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
        val hasThumbnail = (row["thumbnail"]?.let { (it as? JsonPrimitive)?.intOrNull } ?: 0) == 1

        if (deleted > 0) {
            store.deleteFromServer(table, rowId)
            return true
        }

        val clean = JsonObject(row.filterKeys { it != "deleted" && it != "thumbnail" })
        store.upsertFromServer(table, rowId, clean, hasThumbnail)

        // A newer local copy means the upsert was rejected. Queueing a media
        // fetch now would overwrite the pending local push change for the
        // same id with a download task, losing the local edit.
        val serverUpdatedAt = (clean["updated_at"] as? JsonPrimitive)?.longOrNull
        if (serverUpdatedAt != null) {
            val localUpdatedAt = store.updatedAt(table, rowId)
            if (localUpdatedAt != null && localUpdatedAt != serverUpdatedAt) return true
        }

        val task = mediaTaskFor(table, clean, hasThumbnail)
        if (task != null) {
            val mediaData = store.localData(table, rowId) ?: decodeDataMap(clean["data"])
            changes.upcert(
                Change(
                    id = encrypted.id,
                    name = table,
                    data = "",
                    type = task.value,
                    thumbnail = null,
                    map = mediaData?.toString(),
                )
            )
        }
        return true
    }

    private fun Change.decodedData(): JsonObject? =
        runCatching { Json.parseToJsonElement(data) as? JsonObject }.getOrNull()

    companion object {
        const val ITEM_BATCH_LIMIT = 100

        fun mediaTaskFor(table: String, row: JsonObject, hasThumbnail: Boolean): SyncChangeTask? =
            when (table) {
                "category",
                "itemgroup" -> if (hasThumbnail) SyncChangeTask.FETCH_THUMBNAIL else null

                "item" ->
                    when (ItemType.fromValue((row["type"] as? JsonPrimitive)?.intOrNull)) {
                        ItemType.DOCUMENT,
                        ItemType.AUDIO -> SyncChangeTask.FETCH_FILE

                        ItemType.IMAGE,
                        ItemType.VIDEO -> SyncChangeTask.FETCH_THUMBNAIL_FILE

                        ItemType.CONTACT ->
                            if (hasThumbnail) SyncChangeTask.FETCH_THUMBNAIL else null

                        else -> null
                    }

                else -> null
            }

        private fun decodeDataMap(value: kotlinx.serialization.json.JsonElement?): JsonObject? =
            when (value) {
                is JsonObject -> value
                is JsonPrimitive ->
                    value.contentOrNull?.let {
                        runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull()
                    }
                else -> null
            }
    }
}
