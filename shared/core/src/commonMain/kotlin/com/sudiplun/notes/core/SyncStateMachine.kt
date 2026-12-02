package com.sudiplun.notes.core

/**
 * Port of the change-queue state machine in `lib/models/model_change.dart`.
 *
 * A queued change walks through task steps, then is deleted. Media steps must
 * never be dropped when a row is edited, otherwise the file never reaches the
 * server and other devices receive a note without its attachment.
 */
object SyncStateMachine {

    /** Dart `getPushChangeTaskType(table, thumbnailIsNull, map)`. */
    fun pushChangeTaskType(
        table: String,
        thumbnailIsNull: Boolean,
        itemType: ItemType? = null,
    ): SyncChangeTask = when (table) {
        "category", "itemgroup" ->
            if (thumbnailIsNull) SyncChangeTask.PUSH_MAP else SyncChangeTask.PUSH_MAP_THUMBNAIL

        "item" -> when (itemType) {
            ItemType.TEXT,
            ItemType.LOCATION,
            ItemType.CONTACT,
            ItemType.TASK,
            ItemType.COMPLETED_TASK,
            -> SyncChangeTask.PUSH_MAP

            ItemType.IMAGE,
            ItemType.VIDEO,
            -> SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE

            ItemType.DOCUMENT,
            ItemType.AUDIO,
            -> SyncChangeTask.PUSH_MAP_FILE

            // DATE and unknown types fall through to the plain map push.
            else -> SyncChangeTask.PUSH_MAP
        }

        else -> SyncChangeTask.PUSH_MAP
    }

    /** Dart `getNextSyncState(current)`. */
    fun nextSyncState(current: SyncChangeTask): SyncState = when (current) {
        SyncChangeTask.PUSH_MAP,
        SyncChangeTask.PUSH_FILE,
        SyncChangeTask.PUSH_THUMBNAIL,
        -> SyncState.UPLOADED

        SyncChangeTask.PUSH_MAP_FILE,
        SyncChangeTask.PUSH_MAP_THUMBNAIL,
        SyncChangeTask.PUSH_THUMBNAIL_FILE,
        SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE,
        -> SyncState.UPLOADING

        SyncChangeTask.FETCH_THUMBNAIL_FILE -> SyncState.DOWNLOADING

        SyncChangeTask.FETCH_THUMBNAIL,
        SyncChangeTask.FETCH_FILE,
        -> SyncState.DOWNLOADED

        else -> SyncState.INITIAL
    }

    /** Dart `getNextTaskType(current)`; [SyncChangeTask.DELETE] means "drop the row". */
    fun nextTaskType(current: SyncChangeTask): SyncChangeTask = when (current) {
        SyncChangeTask.DELETE,
        SyncChangeTask.PUSH_MAP,
        SyncChangeTask.PUSH_FILE,
        SyncChangeTask.PUSH_THUMBNAIL,
        -> SyncChangeTask.DELETE

        SyncChangeTask.PUSH_MAP_FILE -> SyncChangeTask.PUSH_FILE
        SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE -> SyncChangeTask.PUSH_THUMBNAIL_FILE
        SyncChangeTask.PUSH_THUMBNAIL_FILE -> SyncChangeTask.PUSH_FILE
        SyncChangeTask.PUSH_MAP_THUMBNAIL -> SyncChangeTask.PUSH_THUMBNAIL

        SyncChangeTask.FETCH_THUMBNAIL_FILE -> SyncChangeTask.FETCH_FILE
        SyncChangeTask.FETCH_THUMBNAIL,
        SyncChangeTask.FETCH_FILE,
        -> SyncChangeTask.DELETE

        SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL_FILE -> SyncChangeTask.DELETE_THUMBNAIL_FILE
        SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL,
        SyncChangeTask.DELETE_THUMBNAIL_FILE,
        -> SyncChangeTask.DELETE_THUMBNAIL
        SyncChangeTask.DELETE_THUMBNAIL -> SyncChangeTask.DELETE
    }

    /** Dart `isMediaUploadTask(type)`. */
    fun isMediaUploadTask(type: SyncChangeTask?): Boolean = when (type) {
        SyncChangeTask.PUSH_MAP_FILE,
        SyncChangeTask.PUSH_MAP_THUMBNAIL,
        SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE,
        SyncChangeTask.PUSH_THUMBNAIL,
        SyncChangeTask.PUSH_THUMBNAIL_FILE,
        SyncChangeTask.PUSH_FILE,
        -> true

        else -> false
    }

    /** Dart `nextTaskAfterUpdate(...)`, preserving an in-flight media upload. */
    fun nextTaskAfterUpdate(
        table: String,
        thumbnailIsNull: Boolean,
        itemType: ItemType?,
        mediaChanges: Boolean,
        pending: SyncChangeTask?,
    ): SyncChangeTask =
        if (mediaChanges || isMediaUploadTask(pending)) {
            pushChangeTaskType(table, thumbnailIsNull, itemType)
        } else {
            SyncChangeTask.PUSH_MAP
        }
}
