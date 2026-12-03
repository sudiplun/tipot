package com.sudiplun.notes.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The `data` map of an image or document note. */
data class MediaInfo(
    val path: String? = null,
    val mime: String? = null,
    /** Content hash plus extension; also the `itemfile` hash. */
    val name: String? = null,
    val size: Long? = null,
    /** Document notes carry the original file name here. */
    val title: String? = null,
)

/** Flutter stores these as JSON in `item.data`; read them without a schema. */
object MediaData {
    fun parse(data: String?): MediaInfo? {
        val map = when (val stored = data) {
            is String -> runCatching {
                Json.parseToJsonElement(stored) as? JsonObject
            }.getOrNull()
            else -> null
        } ?: return null
        fun text(key: String): String? =
            (map[key] as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() }
        return MediaInfo(
            path = text("path"),
            mime = text("mime"),
            name = text("name"),
            size = text("size")?.toLongOrNull(),
            title = text("title"),
        )
    }
}
