package com.sudiplun.notes.sync

import com.sudiplun.notes.crypto.ChangeCipher
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * One encrypted row as returned by the `fetch_changes` edge function and
 * stored in the server's `changes` table.
 *
 * Only the fields the client consumes are modelled; server-only columns such
 * as `name`, `type` and `server_at` are ignored when present.
 */
@Serializable
data class EncryptedChangeRow(
    val id: String,
    @SerialName("user_id") val userId: String? = null,
    @SerialName("device_id") val deviceId: String? = null,
    @SerialName("updated_at") val updatedAt: Long? = null,
    @SerialName("cipher_text") val cipherText: String,
    @SerialName("cipher_nonce") val cipherNonce: String,
    @SerialName("key_cipher") val keyCipher: String,
    @SerialName("key_nonce") val keyNonce: String,
    @SerialName("server_at") val serverAt: String? = null,
) {
    fun toChangeCipher() = ChangeCipher(
        cipherText = cipherText,
        cipherNonce = cipherNonce,
        keyCipher = keyCipher,
        keyNonce = keyNonce,
    )

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun fromJson(element: JsonObject): EncryptedChangeRow =
            json.decodeFromJsonElement(serializer(), element)
    }
}

/** A `push_changes` batch: `{ "table": ..., "changes": [...] }`. */
data class TableChanges(
    val table: String,
    val changes: List<JsonObject>,
)

/**
 * Remote operations used by the map-sync half of the engine. Implemented over
 * Supabase edge functions (`push_changes`, `fetch_changes`) in Phase 2; fakes
 * drive the unit tests.
 */
interface RemoteSyncApi {
    suspend fun pushChanges(deviceId: String, batches: List<TableChanges>)

    /**
     * @param lastAt exclusive `server_at` cursor in ISO-8601 UTC.
     * @return table name -> encrypted rows, using the `category`/`itemgroup`/
     *   `item` keys returned by the function.
     * Implementations should throw [RemoteSyncException] for a non-2xx reply.
     */
    suspend fun fetchChanges(deviceId: String, lastAt: String): Map<String, List<JsonObject>>
}

/**
 * Failure returned by the `push_changes` / `fetch_changes` edge functions.
 * The Flutter app treats "Plan expired" specially (clears `has_valid_plan`).
 */
class RemoteSyncException(
    val status: Int,
    val remoteError: String,
) : Exception("Sync request failed ($status): $remoteError") {
    val planExpired: Boolean get() = remoteError == "Plan expired"
    val storageLimitExceeded: Boolean get() = remoteError == "Storage limit exceeded"
    val deviceNotRegistered: Boolean get() = remoteError == "device not registered"
}

/** Tables synced as encrypted maps, in the Flutter app's push order. */
val SYNC_TABLES: List<String> = listOf("category", "itemgroup", "item")

/** Steps that carry a map payload; port of `requiresMapPushForTable`. */
val MAP_PUSH_TASKS: Set<com.sudiplun.notes.core.SyncChangeTask> = setOf(
    com.sudiplun.notes.core.SyncChangeTask.PUSH_MAP,
    com.sudiplun.notes.core.SyncChangeTask.PUSH_MAP_FILE,
    com.sudiplun.notes.core.SyncChangeTask.PUSH_MAP_THUMBNAIL,
    com.sudiplun.notes.core.SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE,
    com.sudiplun.notes.core.SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL_FILE,
    com.sudiplun.notes.core.SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL,
)

/** Dart uses the literal `2011-11-11 11:11:11.111111+00` as its first cursor. */
const val INITIAL_CHANGE_CURSOR: String = "2011-11-11 11:11:11.111111+00"
