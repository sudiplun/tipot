package com.sudiplun.notes.core

enum class ItemType(val value: Int) {
    TEXT(100_000),
    IMAGE(110_000),
    VIDEO(120_000),
    AUDIO(130_000),
    DOCUMENT(140_000),
    LOCATION(150_000),
    CONTACT(160_000),
    DATE(170_000),
    TASK(180_000),
    COMPLETED_TASK(180_010);

    companion object {
        fun fromValue(value: Int?): ItemType? = entries.firstOrNull { it.value == value }
    }
}

enum class SyncChangeTask(val value: Int) {
    DELETE(0),
    PUSH_MAP(10),
    PUSH_FILE(20),
    PUSH_MAP_THUMBNAIL_FILE(30),
    PUSH_MAP_FILE(40),
    PUSH_THUMBNAIL_FILE(50),
    PUSH_MAP_THUMBNAIL(60),
    PUSH_THUMBNAIL(70),
    FETCH_THUMBNAIL(80),
    FETCH_THUMBNAIL_FILE(90),
    FETCH_FILE(100),
    PUSH_MAP_DELETE_THUMBNAIL_FILE(110),
    PUSH_MAP_DELETE_THUMBNAIL(120),
    DELETE_THUMBNAIL_FILE(130),
    DELETE_THUMBNAIL(140);

    companion object {
        fun fromValue(value: Int?): SyncChangeTask? = entries.firstOrNull { it.value == value }
    }
}

enum class SyncState(val value: Int) {
    INITIAL(0),
    UPLOADING(10),
    UPLOADED(20),
    DOWNLOADING(30),
    DOWNLOADED(40),
    DOWNLOADABLE(50);

    companion object {
        fun fromValue(value: Int?): SyncState? = entries.firstOrNull { it.value == value }
    }
}

enum class FtsBackend {
    FTS5,
    FTS4,
    PLAIN,
}
