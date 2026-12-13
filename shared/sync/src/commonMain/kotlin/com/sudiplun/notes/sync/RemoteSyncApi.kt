package com.sudiplun.notes.sync

import com.sudiplun.notes.crypto.ChangeCipher
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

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
    fun toChangeCipher() =
        ChangeCipher(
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

data class TableChanges(val table: String, val changes: List<JsonObject>)

interface RemoteSyncApi {
    suspend fun pushChanges(deviceId: String, batches: List<TableChanges>)

    suspend fun fetchChanges(deviceId: String, lastAt: String): Map<String, List<JsonObject>>
}

class RemoteSyncException(val status: Int, val remoteError: String) :
    Exception("Sync request failed ($status): $remoteError") {
    val planExpired: Boolean
        get() = remoteError == "Plan expired"

    val storageLimitExceeded: Boolean
        get() = remoteError == "Storage limit exceeded"

    val deviceNotRegistered: Boolean
        get() = remoteError == "device not registered"
}

val SYNC_TABLES: List<String> = listOf("category", "itemgroup", "item")

val MAP_PUSH_TASKS: Set<com.sudiplun.notes.core.SyncChangeTask> =
    setOf(
        com.sudiplun.notes.core.SyncChangeTask.PUSH_MAP,
        com.sudiplun.notes.core.SyncChangeTask.PUSH_MAP_FILE,
        com.sudiplun.notes.core.SyncChangeTask.PUSH_MAP_THUMBNAIL,
        com.sudiplun.notes.core.SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE,
        com.sudiplun.notes.core.SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL_FILE,
        com.sudiplun.notes.core.SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL,
    )

const val INITIAL_CHANGE_CURSOR: String = "2011-11-11 11:11:11.111111+00"

const val NO_INTERNET_REASON: String = "No internet"
