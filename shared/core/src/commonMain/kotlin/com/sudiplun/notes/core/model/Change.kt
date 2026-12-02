package com.sudiplun.notes.core.model

import com.sudiplun.notes.core.MapCodec
import kotlinx.serialization.Serializable

/**
 * Port of lib/models/model_change.dart — table `change`.
 * [data] is the encrypted payload string; [map] is a JSON-encoded Map<String, Any?>.
 * Dart's `id` format is "<userId>|<rowId>".
 */
@Serializable
data class Change(
    val id: String,
    val name: String,
    val data: String,
    val type: Int,
    val thumbnail: String? = null,
    val map: String? = null,
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "name" to name,
        "data" to data,
        "type" to type,
        "thumbnail" to thumbnail,
        "map" to map,
    )

    companion object {
        fun fromMap(m: Map<String, Any?>) = Change(
            id = m["id"] as? String ?: "",
            name = m["name"] as? String ?: "",
            data = m["data"] as? String ?: "",
            type = MapCodec.getInt(m, "type"),
            thumbnail = m["thumbnail"] as? String,
            map = m["map"] as? String,
        )
    }
}
