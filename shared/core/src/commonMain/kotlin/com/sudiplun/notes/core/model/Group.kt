package com.sudiplun.notes.core.model

import com.sudiplun.notes.core.MapCodec
import kotlinx.serialization.Serializable

/** Port of lib/models/model_item_group.dart — table `itemgroup` (class ModelGroup). */
@Serializable
data class Group(
    val id: String? = Category.randomId(),
    val categoryId: String = "",
    val title: String = "",
    val thumbnail: ByteArray? = null,
    val pinned: Int = 0,
    val position: Int = 0,
    val archivedAt: Long = 0,
    val color: String = "",
    val at: Long = MapCodec.nowUtc(),
    val updatedAt: Long = MapCodec.nowUtc(),
    val data: String? = null,
    val state: Int = 0,
) {
    /**
     * Mirrors Dart toMap(). An empty title becomes the localized "notes" date
     * title; the caller (UI/sync layer) supplies it via [dateTitle] because it
     * depends on the active locale.
     */
    fun toMap(dateTitle: String? = null): Map<String, Any?> = mapOf(
        "id" to id,
        "category_id" to categoryId,
        "title" to if (title.isEmpty()) (dateTitle ?: title) else title,
        "thumbnail" to MapCodec.bytesToBase64(thumbnail),
        "pinned" to pinned,
        "position" to position,
        "archived_at" to archivedAt,
        "color" to color,
        "at" to at,
        "updated_at" to updatedAt,
        "data" to data,
        "state" to state,
    )

    companion object {
        fun fromMap(
            m: Map<String, Any?>,
            dndCategoryId: String? = null,
            positionCount: Int = 0,
            colorForPosition: (Int) -> String = { "#000000" },
        ): Group {
            val requestedCategory = m["category_id"] as? String
            val categoryId = if (requestedCategory.isNullOrEmpty()) (dndCategoryId ?: "")
                             else requestedCategory
            val hasColor = m.containsKey("color")
            return Group(
                id = m["id"] as? String ?: Category.randomId(),
                categoryId = categoryId,
                title = MapCodec.getString(m, "title"),
                thumbnail = MapCodec.base64ToBytes(m["thumbnail"]),
                pinned = MapCodec.getInt(m, "pinned"),
                position = MapCodec.getInt(m, "position", positionCount * 1000),
                archivedAt = MapCodec.getLong(m, "archived_at", 0L),
                color = if (hasColor && m["color"] != null) m["color"] as String
                        else colorForPosition(positionCount),
                at = MapCodec.getLong(m, "at", MapCodec.nowUtc()),
                updatedAt = MapCodec.getLong(m, "updated_at", MapCodec.nowUtc()),
                data = m["data"] as? String,
                state = MapCodec.getInt(m, "state"),
            )
        }
    }
}
