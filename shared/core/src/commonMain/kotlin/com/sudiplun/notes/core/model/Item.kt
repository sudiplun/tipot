package com.sudiplun.notes.core.model

import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.MapCodec
import kotlinx.serialization.Serializable

/** Port of lib/models/model_item.dart — table `item`. */
@Serializable
data class Item(
    val id: String? = Category.randomId(),
    val groupId: String = "",
    val text: String = "",
    val thumbnail: ByteArray? = null,
    val starred: Int = 0,
    val pinned: Int = 0,
    val archivedAt: Long = 0,
    val type: ItemType = ItemType.TEXT,
    val state: Int = 0,
    val data: String? = null,
    val at: Long = MapCodec.nowUtc(),
    val updatedAt: Long = MapCodec.nowUtc(),
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "group_id" to groupId,
        "text" to text,
        "thumbnail" to MapCodec.bytesToBase64(thumbnail),
        "starred" to starred,
        "pinned" to pinned,
        "archived_at" to archivedAt,
        "type" to type.value,
        "state" to state,
        "data" to data,
        "at" to at,
        "updated_at" to updatedAt,
    )

    companion object {
        fun fromMap(m: Map<String, Any?>): Item {
            val rawType = m["type"]
            val type = when (rawType) {
                is ItemType -> rawType
                else -> ItemType.fromValue((rawType as? Number)?.toInt())
                    ?: ItemType.TEXT // Dart throws on unknown values; default keeps the port resilient.
            }
            return Item(
                id = m["id"] as? String ?: Category.randomId(),
                groupId = MapCodec.getString(m, "group_id"),
                text = MapCodec.getString(m, "text"),
                thumbnail = MapCodec.base64ToBytes(m["thumbnail"]),
                starred = MapCodec.getInt(m, "starred"),
                pinned = MapCodec.getInt(m, "pinned"),
                archivedAt = MapCodec.getLong(m, "archived_at", 0L),
                type = type,
                state = MapCodec.getInt(m, "state"),
                data = m["data"] as? String,
                at = MapCodec.getLong(m, "at", MapCodec.nowUtc()),
                updatedAt = MapCodec.getLong(m, "updated_at", MapCodec.nowUtc()),
            )
        }
    }
}
