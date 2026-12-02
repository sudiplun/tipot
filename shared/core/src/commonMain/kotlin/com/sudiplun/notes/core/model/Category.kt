package com.sudiplun.notes.core.model

import com.sudiplun.notes.core.MapCodec
import kotlinx.serialization.Serializable

/** Port of lib/models/model_category.dart — table `category`. */
@Serializable
data class Category(
    val id: String = "",
    val profileId: String? = null,
    val title: String = "",
    val thumbnail: ByteArray? = null,
    val color: String = "",
    val state: Int = 0,
    val position: Int = 0,
    val archivedAt: Long = 0,
    val updatedAt: Long = MapCodec.nowUtc(),
    val at: Long = MapCodec.nowUtc(),
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "id" to id,
        "profile_id" to profileId,
        // Dart substitutes "Category" for an empty title on write.
        "title" to if (title.isEmpty()) "Category" else title,
        "thumbnail" to MapCodec.bytesToBase64(thumbnail),
        "color" to color,
        "state" to state,
        "position" to position,
        "archived_at" to archivedAt,
        "updated_at" to updatedAt,
        "at" to at,
    )

    companion object {
        /** [positionCount] and [colorForPosition] reproduce the Dart fromMap fallbacks. */
        fun fromMap(
            m: Map<String, Any?>,
            positionCount: Int = 0,
            colorForPosition: (Int) -> String = { "#000000" },
        ): Category {
            val hasColor = m.containsKey("color")
            return Category(
                id = MapCodec.getString(m, "id", randomId()),
                profileId = m["profile_id"] as? String,
                title = MapCodec.getString(m, "title"),
                thumbnail = MapCodec.base64ToBytes(m["thumbnail"]),
                color = if (hasColor && m["color"] != null) m["color"] as String
                        else colorForPosition(positionCount),
                state = MapCodec.getInt(m, "state"),
                position = MapCodec.getInt(m, "position", positionCount * 1000),
                archivedAt = MapCodec.getLong(m, "archived_at", 0L),
                updatedAt = MapCodec.getLong(m, "updated_at", MapCodec.nowUtc()),
                at = MapCodec.getLong(m, "at", MapCodec.nowUtc()),
            )
        }

        fun randomId(): String = kotlin.random.Random.Default.nextBytes(16)
            .joinToString("") { "%02x".format(it) }
    }
}
