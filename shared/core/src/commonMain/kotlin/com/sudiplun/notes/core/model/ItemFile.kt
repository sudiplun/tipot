package com.sudiplun.notes.core.model

import kotlinx.serialization.Serializable

/** Port of lib/models/model_item_file.dart — table `itemfile`. */
@Serializable
data class ItemFile(val id: String, val fileHash: String) {
    /** Dart uses `hash` as the column name, not `fileHash`. */
    fun toMap(): Map<String, Any?> = mapOf("id" to id, "hash" to fileHash)

    companion object {
        fun fromMap(m: Map<String, Any?>) = ItemFile(
            id = m["id"] as? String ?: "",
            fileHash = m["hash"] as? String ?: "",
        )
    }
}
