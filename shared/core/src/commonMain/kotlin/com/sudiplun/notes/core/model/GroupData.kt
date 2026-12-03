package com.sudiplun.notes.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Reader for the group settings that Flutter keeps in `ModelGroup.data`. */
object GroupData {
    /**
     * `date_time` is 1 when the group shows its date rows and 0 when it does
     * not. Flutter defaults to showing them when the key is absent.
     */
    fun showDateTime(data: String?): Boolean {
        if (data.isNullOrBlank()) return true
        val root = runCatching { Json.parseToJsonElement(data) }
            .getOrNull() as? JsonObject ?: return true
        val value = root["date_time"] as? JsonPrimitive ?: return true
        return value.content != "0" && value.content != "false"
    }

    /**
     * `note_border` is 1 when each note is drawn on its rounded card and 0
     * when it is not (`page_items.loadGroupSettings`); absent means on.
     */
    fun noteBorder(data: String?): Boolean {
        if (data.isNullOrBlank()) return true
        val root = runCatching { Json.parseToJsonElement(data) }
            .getOrNull() as? JsonObject ?: return true
        val value = root["note_border"] as? JsonPrimitive ?: return true
        return value.content != "0" && value.content != "false"
    }

    /**
     * `ModelGroup.data` after the Date/Time switch changes: keep the other
     * settings and write `date_time` as the integer 1 or 0, like Flutter.
     */
    fun setShowDateTime(data: String?, show: Boolean): String =
        write(data, "date_time", show)

    /** `ModelGroup.data` after the Note border switch changes. */
    fun setNoteBorder(data: String?, show: Boolean): String =
        write(data, "note_border", show)

    /**
     * The group edit page's OK: Flutter writes only the switches it touched,
     * which is the same map because an absent key reads as on.
     */
    fun setSettings(data: String?, showDateTime: Boolean, noteBorder: Boolean): String =
        write(write(data, "date_time", showDateTime), "note_border", noteBorder)

    private fun write(data: String?, key: String, value: Boolean): String {
        val source = data?.let {
            runCatching { Json.parseToJsonElement(it) }.getOrNull() as? JsonObject
        }
        val updated = source.orEmpty().toMutableMap()
        updated[key] = JsonPrimitive(if (value) 1 else 0)
        return JsonObject(updated).toString()
    }
}
