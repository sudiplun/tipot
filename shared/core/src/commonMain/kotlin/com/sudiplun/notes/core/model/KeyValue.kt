package com.sudiplun.notes.core.model

object PreferencesKeys {
    const val HAS_ENCRYPTION_KEYS = "has_encryption_keys"
    const val PROCESS_MEDIA = "process_media"
    const val INSTALLED_AT = "installed_at"
}

enum class KeyType(val value: String) {
    KEY("key"),
    PASSWORD("password");

    companion object {
        fun from(value: String?) = entries.firstOrNull { it.value == value }
    }
}
