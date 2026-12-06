package com.sudiplun.notes.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class MediaInfo(
    val path: String? = null,
    val mime: String? = null,
    val name: String? = null,
    val size: Long? = null,
    val title: String? = null,
    val aspect: Double? = null,
    val duration: String? = null,
)

data class ContactInfo(
    val name: String? = null,
    val firstName: String? = null,
    val lastName: String? = null,
    val phones: List<String> = emptyList(),
    val emails: List<String> = emptyList(),
    val addresses: List<String> = emptyList(),
)

object MediaData {
    fun parse(data: String?): MediaInfo? {
        val map =
            when (val stored = data) {
                is String ->
                    runCatching { Json.parseToJsonElement(stored) as? JsonObject }.getOrNull()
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

    fun withTitle(data: String?, title: String?): String? {
        val map =
            when (data) {
                is String ->
                    runCatching { Json.parseToJsonElement(data) as? JsonObject }.getOrNull()
                else -> null
            } ?: return data
        val rewritten =
            JsonObject(
                buildMap {
                    putAll(map)
                    if (title.isNullOrEmpty()) remove("title")
                    else put("title", JsonPrimitive(title))
                }
            )
        return rewritten.toString()
    }
}

object ContactData {
    fun parse(data: String?): ContactInfo? {
        val map =
            when (val stored = data) {
                is String ->
                    runCatching { Json.parseToJsonElement(stored) as? JsonObject }.getOrNull()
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

    fun encode(info: ContactInfo): String =
        JsonObject(
                buildMap {
                    put("name", JsonPrimitive(info.name.orEmpty()))
                    put("first", JsonPrimitive(info.firstName.orEmpty()))
                    put("last", JsonPrimitive(info.lastName.orEmpty()))
                    put("phones", JsonArray(info.phones.map { JsonPrimitive(it) }))
                    put("emails", JsonArray(info.emails.map { JsonPrimitive(it) }))
                    put("addresses", JsonArray(info.addresses.map { JsonPrimitive(it) }))
                }
            )
            .toString()

    fun encodeText(info: ContactInfo): String {
        val phones = info.phones.joinToString("|")
        return "DND|#contact|${info.name.orEmpty()}|" +
            "${info.firstName.orEmpty()}|${info.lastName.orEmpty()}|$phones"
    }
}

object LocationData {
    fun parse(data: String?): GeoPosition? {
        val map =
            when (val stored = data) {
                is String ->
                    runCatching { Json.parseToJsonElement(stored) as? JsonObject }.getOrNull()
                else -> null
            } ?: return null

        fun number(key: String): Double? = (map[key] as? JsonPrimitive)?.content?.toDoubleOrNull()
        val latitude = number("lat") ?: return null
        val longitude = number("lng") ?: return null
        return GeoPosition(latitude, longitude)
    }

    fun encode(latitude: Double, longitude: Double): String =
        JsonObject(mapOf("lat" to JsonPrimitive(latitude), "lng" to JsonPrimitive(longitude)))
            .toString()
}
