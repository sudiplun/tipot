package com.sudiplun.notes.core.model

import com.sudiplun.notes.core.MapCodec
import kotlinx.serialization.Serializable

/** Port of lib/models/model_file.dart — table `files` (encrypted uploads). */
@Serializable
data class FileRecord(
    val id: String,
    val changeId: String,
    val filePath: String,
    val size: Int,
    val keyCipher: String,
    val keyNonce: String,
    val parts: Int,
    val partsUploaded: Int = 0,
    val uploadedAt: Int = 0,
    val b2Id: String? = null,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "change_id" to changeId,
        "path" to filePath,
        "size" to size,
        "key_cipher" to keyCipher,
        "key_nonce" to keyNonce,
        "parts" to parts,
        "parts_uploaded" to partsUploaded,
        "uploaded_at" to uploadedAt,
        "b2_id" to b2Id,
    )

    companion object {
        fun fromMap(m: Map<String, Any?>) = FileRecord(
            id = m["id"] as? String ?: "",
            changeId = m["change_id"] as? String ?: "",
            filePath = m["path"] as? String ?: "",
            size = MapCodec.getInt(m, "size"),
            keyCipher = m["key_cipher"] as? String ?: "",
            keyNonce = m["key_nonce"] as? String ?: "",
            parts = MapCodec.getInt(m, "parts"),
            partsUploaded = MapCodec.getInt(m, "parts_uploaded"),
            uploadedAt = MapCodec.getInt(m, "uploaded_at"),
            b2Id = m["b2_id"] as? String,
        )
    }
}

/** Port of the `parts` table (upload bookkeeping). */
@Serializable
data class FilePart(val id: String, val fileId: String, val partNumber: Int)
