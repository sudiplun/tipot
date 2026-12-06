package com.sudiplun.notes.database

import com.sudiplun.notes.core.MapCodec

class SettingStore(private val database: NoteSafeDatabase) {
    private val queries
        get() = database.notesQueries

    fun all(): Map<String, String> =
        queries.selectAllSettings().executeAsList().associate { it.id to it.value_ }

    fun get(key: String): String? = queries.selectSettingById(key).executeAsOneOrNull()?.value_

    fun get(key: String, default: String): String = get(key) ?: default

    fun getBoolean(key: String, default: Boolean = false): Boolean =
        when (get(key)) {
            "yes",
            "1",
            "true" -> true
            "no",
            "0",
            "false" -> false
            else -> default
        }

    fun getDouble(key: String): Double? = get(key)?.toDoubleOrNull()

    fun put(key: String, value: String) {
        val at = MapCodec.nowUtc()
        if (queries.selectSettingById(key).executeAsOneOrNull() == null) {
            queries.insertSetting(id = key, value_ = value, at = at)
        } else {
            queries.updateSettingValue(value_ = value, at = at, id = key)
        }
    }

    fun delete(key: String) = queries.deleteSetting(key)
}
