package com.sudiplun.notes.sync

import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.core.SyncStateMachine
import com.sudiplun.notes.core.model.Change
import com.sudiplun.notes.crypto.CryptoService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Result of porting one `encryptAndPushChange` call. */
data class EnqueuedChange(
    /** Row for the local `change` table (call [com.sudiplun.notes.database.ChangeQueue.upcert]). */
    val change: Change,
    val task: SyncChangeTask,
    /** Decoded `data` column, kept for thumbnail/file downloads. */
    val dataMap: JsonObject?,
)

/**
 * Builds the encrypted `change.data` payload pushed by the Flutter app.
 *
 * Wire format (verified against `encryptAndPushChange` in utils_sync.dart):
 * ```
 * {
 *   "id": "<userId>|<rowId>",
 *   "user_id": "...",
 *   "updated_at": <row.updated_at>,
 *   "device_id": "...",
 *   "cipher_text": "<base64 secretbox(full row json)>",
 *   "cipher_nonce": "...",
 *   "key_cipher": "<base64 secretbox(row key, master key)>",
 *   "key_nonce": "..."
 * }
 * ```
 * The inner plaintext is the full local row map with two additional flags:
 * `thumbnail` coerced to 0/1 and `deleted` set to 0/1/2.
 */
class ChangeEnqueuer(private val crypto: CryptoService) {

    fun build(
        row: JsonObject,
        table: String,
        masterKey: ByteArray,
        userId: String,
        deviceId: String,
        deleteTask: Int = 0,
        mediaChanges: Boolean = true,
        pending: SyncChangeTask? = null,
    ): EnqueuedChange {
        val rowId = row["id"]?.jsonPrimitive?.contentOrNull
            ?: error("row is missing a string id")
        val updatedAt = row["updated_at"]?.jsonPrimitive?.longOrNull
            ?: error("row $rowId is missing updated_at")
        val thumbnail = row["thumbnail"]
            ?.takeUnless { it is kotlinx.serialization.json.JsonNull }
            ?.jsonPrimitive
            ?.contentOrNull
        val itemType = row["type"]?.jsonPrimitive?.intOrNull?.let(ItemType::fromValue)

        // Replacing an existing key preserves its position in a JsonObject, as
        // Dart's ordered Map does; `deleted` is appended last. The `table`
        // field is part of the plaintext in the Flutter app.
        val plaintext = buildJsonObject {
            row.forEach { (key, value) -> put(key, value) }
            put("table", table)
            put("thumbnail", if (thumbnail == null) 0 else 1)
            put("deleted", deleteTask)
        }
        val cipher = crypto.encryptChange(plaintext.toString().encodeToByteArray(), masterKey)

        val changeId = "$userId|$rowId"
        val changeData = buildJsonObject {
            put("id", changeId)
            put("user_id", userId)
            put("updated_at", updatedAt)
            put("device_id", deviceId)
            put("cipher_text", cipher.cipherText)
            put("cipher_nonce", cipher.cipherNonce)
            put("key_cipher", cipher.keyCipher)
            put("key_nonce", cipher.keyNonce)
        }

        val task = when (deleteTask) {
            2 -> SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL_FILE
            1 -> SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL
            else -> SyncStateMachine.nextTaskAfterUpdate(
                table = table,
                thumbnailIsNull = thumbnail == null,
                itemType = itemType,
                mediaChanges = mediaChanges,
                pending = pending,
            )
        }

        return EnqueuedChange(
            change = Change(
                id = changeId,
                name = table,
                data = changeData.toString(),
                type = task.value,
                thumbnail = thumbnail,
                map = decodeDataMap(row["data"])?.toString(),
            ),
            task = task,
            dataMap = decodeDataMap(row["data"]),
        )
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
