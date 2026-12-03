package com.sudiplun.notes.database

import com.sudiplun.notes.core.MapCodec

/**
 * Port of `lib/models/model_setting.dart`: the local `setting` key/value table
 * Flutter caches in memory and reads synchronously.
 *
 * Values are stored as text, so the typed helpers cover the few settings that
 * Flutter keeps as booleans and numbers (`local_auth`, `fontScale`, ...).
 * Settings are device-local and never queued for sync, exactly like Dart.
 */
class SettingStore(private val database: NoteSafeDatabase) {
    private val queries get() = database.notesQueries

    fun all(): Map<String, String> =
        queries.selectAllSettings().executeAsList().associate { it.id to it.value_ }

    fun get(key: String): String? =
        queries.selectSettingById(key).executeAsOneOrNull()?.value_

    fun get(key: String, default: String): String = get(key) ?: default

    /** `ModelSetting.get(key, "no") == "yes"`, widened to the other spellings. */
    fun getBoolean(key: String, default: Boolean = false): Boolean =
        when (get(key)) {
            "yes", "1", "true" -> true
            "no", "0", "false" -> false
            else -> default
        }

    fun getDouble(key: String): Double? = get(key)?.toDoubleOrNull()

    /** `ModelSetting.set`: insert when absent, update the value otherwise. */
    fun put(key: String, value: String) {
        val at = MapCodec.nowUtc()
        if (queries.selectSettingById(key).executeAsOneOrNull() == null) {
            queries.insertSetting(id = key, value_ = value, at = at)
        } else {
            queries.updateSettingValue(value_ = value, at = at, id = key)
        }
    }

    /** `ModelSetting.delete`: back to the caller's default. */
    fun delete(key: String) = queries.deleteSetting(key)
}
