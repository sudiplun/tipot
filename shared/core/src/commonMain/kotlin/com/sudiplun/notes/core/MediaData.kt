package com.sudiplun.notes.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The `data` map of an image, video, audio or document note. */
data class MediaInfo(
    val path: String? = null,
    val mime: String? = null,
    /** Content hash plus extension; also the `itemfile` hash. */
    val name: String? = null,
    val size: Long? = null,
    /** Document notes carry the original file name here. */
    val title: String? = null,
    /** Video width / height, as `VideoInfoExtractor` reads it. */
    val aspect: Double? = null,
    /** Formatted video/audio duration, as Flutter stores it. */
    val duration: String? = null,
)

/** The `data` map of a contact note, as Flutter's picker stores it. */
data class ContactInfo(
    val name: String? = null,
    val firstName: String? = null,
    val lastName: String? = null,
    val phones: List<String> = emptyList(),
    val emails: List<String> = emptyList(),
    val addresses: List<String> = emptyList(),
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
            aspect = text("aspect")?.toDoubleOrNull(),
            duration = text("duration"),
        )
    }

    /**
     * Rewrites only the `title` key of a media note's data, keeping every
     * other key (including ones this parser does not know) untouched.
     */
    fun withTitle(data: String?, title: String?): String? {
        val map = when (data) {
            is String -> runCatching {
                Json.parseToJsonElement(data) as? JsonObject
            }.getOrNull()
            else -> null
        } ?: return data
        val rewritten = JsonObject(
            buildMap {
                putAll(map)
                if (title.isNullOrEmpty()) remove("title") else put("title", JsonPrimitive(title))
            },
        )
        return rewritten.toString()
    }
}

/** `page_contact_pick` stores `name` plus string arrays. */
object ContactData {
    fun parse(data: String?): ContactInfo? {
        val map = when (val stored = data) {
            is String -> runCatching {
                Json.parseToJsonElement(stored) as? JsonObject
            }.getOrNull()
            else -> null
        } ?: return null
        fun text(key: String): String? =
            (map[key] as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() }
        fun strings(key: String): List<String> =
            (map[key] as? JsonArray).orEmpty().mapNotNull { value ->
                (value as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() }
            }
        return ContactInfo(
            name = text("name"),
            firstName = text("first"),
            lastName = text("last"),
            phones = strings("phones"),
            emails = strings("emails"),
            addresses = strings("addresses"),
        )
    }

    /** The `data` map `page_contact_pick` stores for a picked contact. */
    fun encode(info: ContactInfo): String = JsonObject(
        buildMap {
            put("name", JsonPrimitive(info.name.orEmpty()))
            put("first", JsonPrimitive(info.firstName.orEmpty()))
            put("last", JsonPrimitive(info.lastName.orEmpty()))
            put("phones", JsonArray(info.phones.map { JsonPrimitive(it) }))
            put("emails", JsonArray(info.emails.map { JsonPrimitive(it) }))
            put("addresses", JsonArray(info.addresses.map { JsonPrimitive(it) }))
        },
    ).toString()

    /** The `DND|#contact|..` note text, which search reads instead of `data`. */
    fun encodeText(info: ContactInfo): String {
        val phones = info.phones.joinToString("|")
        return "DND|#contact|${info.name.orEmpty()}|" +
            "${info.firstName.orEmpty()}|${info.lastName.orEmpty()}|$phones"
    }
}

/** `DND|#location` stores `lat` and `lng`; both null when either is missing. */
object LocationData {
    fun parse(data: String?): GeoPosition? {
        val map = when (val stored = data) {
            is String -> runCatching {
                Json.parseToJsonElement(stored) as? JsonObject
            }.getOrNull()
            else -> null
        } ?: return null
        fun number(key: String): Double? =
            (map[key] as? JsonPrimitive)?.content?.toDoubleOrNull()
        val latitude = number("lat") ?: return null
        val longitude = number("lng") ?: return null
        return GeoPosition(latitude, longitude)
    }

    /** `DND|#location` stores this map, as Flutter's picker writes it. */
    fun encode(latitude: Double, longitude: Double): String = JsonObject(
        mapOf(
            "lat" to JsonPrimitive(latitude),
            "lng" to JsonPrimitive(longitude),
        ),
    ).toString()
}
