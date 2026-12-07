package com.sudiplun.notes.core.model

import com.sudiplun.notes.core.ContactData
import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.MediaData
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

data class ReplyData(val id: String, val text: String, val type: Int = ItemType.TEXT.value) {
    val itemType: ItemType
        get() = ItemType.fromValue(type) ?: ItemType.TEXT

    companion object {
        private const val KEY = "reply_to"
        private const val MAX_PREVIEW_CHARS = 160

        fun parse(data: String?): ReplyData? {
            if (data.isNullOrBlank()) return null
            val root =
                runCatching { Json.parseToJsonElement(data) }.getOrNull() as? JsonObject
                    ?: return null
            val reply = root[KEY] as? JsonObject ?: return null
            val id =
                (reply["id"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
                    ?: return null
            val text = (reply["text"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val type = (reply["type"] as? JsonPrimitive)?.intOrNull ?: ItemType.TEXT.value
            return ReplyData(id = id, text = text, type = type)
        }

        fun attach(data: String?, reply: ReplyData?): String? {
            if (reply == null) return data
            val source =
                data?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() as? JsonObject }
            val updated = source.orEmpty().toMutableMap()
            updated[KEY] =
                JsonObject(
                    mapOf(
                        "id" to JsonPrimitive(reply.id),
                        "text" to JsonPrimitive(reply.text),
                        "type" to JsonPrimitive(reply.type),
                    )
                )
            return JsonObject(updated).toString()
        }

        fun fromItem(item: Item): ReplyData? {
            val id = item.id?.takeIf { it.isNotEmpty() } ?: return null
            val preview =
                when (item.type) {
                    ItemType.IMAGE,
                    ItemType.VIDEO,
                    ItemType.AUDIO,
                    ItemType.DOCUMENT ->
                        MediaData.parse(item.data)?.title?.takeIf { it.isNotBlank() }
                            ?: fallbackLabel(item.type)
                    ItemType.CONTACT ->
                        ContactData.parse(item.data)?.name?.takeIf { it.isNotBlank() }
                            ?: fallbackLabel(item.type)
                    ItemType.LOCATION -> fallbackLabel(item.type)
                    else -> item.text.trim()
                }.take(MAX_PREVIEW_CHARS)
            return ReplyData(id = id, text = preview, type = item.type.value)
        }

        private fun fallbackLabel(type: ItemType): String =
            when (type) {
                ItemType.IMAGE -> "Image"
                ItemType.VIDEO -> "Video"
                ItemType.AUDIO -> "Audio"
                ItemType.DOCUMENT -> "Document"
                ItemType.LOCATION -> "Location"
                ItemType.CONTACT -> "Contact"
                else -> ""
            }
    }
}
