package com.sudiplun.notes.core.model

enum class KeyType(val value: String) {
    KEY("key"),
    PASSWORD("password");

    companion object {
        fun from(value: String?) = entries.firstOrNull { it.value == value }
    }
}
