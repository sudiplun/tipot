package com.sudiplun.notes.core.model

/**
 * lib/models/model_preferences.dart and model_setting.dart are not data models
 * but facades over key/value tables. Their contracts are captured here:
 *
 * - `preferences(id TEXT PRIMARY KEY, value TEXT NOT NULL)` is always read
 *   asynchronously from SQLite; `has_encryption_keys` defaults to "no".
 * - `setting(id TEXT PRIMARY KEY, value TEXT NOT NULL, at INTEGER)` is cached
 *   in memory (ModelSetting.settingJson) and read synchronously.
 */
object PreferencesKeys {
    const val HAS_ENCRYPTION_KEYS = "has_encryption_keys"
    const val PROCESS_MEDIA = "process_media"
    const val INSTALLED_AT = "installed_at"
}

enum class KeyType(val value: String) {
    KEY("key"), PASSWORD("password");

    companion object {
        fun from(value: String?) = entries.firstOrNull { it.value == value }
    }
}
