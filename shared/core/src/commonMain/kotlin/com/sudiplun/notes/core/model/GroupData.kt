package com.sudiplun.notes.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object GroupData {
    fun showDateTime(data: String?): Boolean {
        if (data.isNullOrBlank()) return true
        val root = runCatching { Json.parseToJsonElement(data) }
            .getOrNull() as? JsonObject ?: return true
        val value = root["date_time"] as? JsonPrimitive ?: return true
        return value.content != "0" && value.content != "false"
    }

    fun noteBorder(data: String?): Boolean {
        if (data.isNullOrBlank()) return true
        val root = runCatching { Json.parseToJsonElement(data) }
            .getOrNull() as? JsonObject ?: return true
        val value = root["note_border"] as? JsonPrimitive ?: return true
        return value.content != "0" && value.content != "false"
    }

    fun taskMode(data: String?): Boolean {
        if (data.isNullOrBlank()) return false
        val root = runCatching { Json.parseToJsonElement(data) }
            .getOrNull() as? JsonObject ?: return false
        val value = root["task_mode"] as? JsonPrimitive ?: return false
        return value.content == "1" || value.content == "true"
    }

    fun setShowDateTime(data: String?, show: Boolean): String =
        write(data, "date_time", show)

    fun setNoteBorder(data: String?, show: Boolean): String =
        write(data, "note_border", show)

    fun setTaskMode(data: String?, enabled: Boolean): String =
        write(data, "task_mode", enabled)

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
