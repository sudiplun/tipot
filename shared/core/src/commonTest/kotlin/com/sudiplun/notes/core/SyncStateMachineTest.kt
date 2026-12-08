package com.sudiplun.notes.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncStateMachineTest {
    @Test
    fun categoryAndGroupUseThumbnailVariantOnlyWhenThumbnailPresent() {
        for (table in listOf("category", "itemgroup")) {
            assertEquals(
                SyncChangeTask.PUSH_MAP,
                SyncStateMachine.pushChangeTaskType(table, thumbnailIsNull = true),
            )
            assertEquals(
                SyncChangeTask.PUSH_MAP_THUMBNAIL,
                SyncStateMachine.pushChangeTaskType(table, thumbnailIsNull = false),
            )
        }
    }

    @Test
    fun itemTypeSelectsMediaPipeline() {
        val expected =
            mapOf(
                ItemType.TEXT to SyncChangeTask.PUSH_MAP,
                ItemType.LOCATION to SyncChangeTask.PUSH_MAP,
                ItemType.CONTACT to SyncChangeTask.PUSH_MAP,
                ItemType.TASK to SyncChangeTask.PUSH_MAP,
                ItemType.COMPLETED_TASK to SyncChangeTask.PUSH_MAP,
                ItemType.DATE to SyncChangeTask.PUSH_MAP,
                ItemType.IMAGE to SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE,
                ItemType.VIDEO to SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE,
                ItemType.DOCUMENT to SyncChangeTask.PUSH_MAP_FILE,
                ItemType.AUDIO to SyncChangeTask.PUSH_MAP_FILE,
            )
        for ((itemType, task) in expected) {
            assertEquals(
                task,
                SyncStateMachine.pushChangeTaskType(
                    "item",
                    thumbnailIsNull = true,
                    itemType = itemType,
                ),
                "item type $itemType",
            )
        }
    }

    @Test
    fun contactWithAPhotoUsesTheThumbnailPipeline() {
        assertEquals(
            SyncChangeTask.PUSH_MAP_THUMBNAIL,
            SyncStateMachine.pushChangeTaskType(
                "item",
                thumbnailIsNull = false,
                itemType = ItemType.CONTACT,
            ),
        )
        assertEquals(
            SyncChangeTask.PUSH_MAP,
            SyncStateMachine.pushChangeTaskType(
                "item",
                thumbnailIsNull = true,
                itemType = ItemType.CONTACT,
            ),
        )
    }

    @Test
    fun unknownTableFallsBackToPlainMapPush() {
        assertEquals(
            SyncChangeTask.PUSH_MAP,
            SyncStateMachine.pushChangeTaskType("profile", thumbnailIsNull = false),
        )
    }

    @Test
    fun nextSyncStateMatchesDartTable() {
        val expected =
            mapOf(
                SyncChangeTask.DELETE to SyncState.INITIAL,
                SyncChangeTask.PUSH_MAP to SyncState.UPLOADED,
                SyncChangeTask.PUSH_FILE to SyncState.UPLOADED,
                SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE to SyncState.UPLOADING,
                SyncChangeTask.PUSH_MAP_FILE to SyncState.UPLOADING,
                SyncChangeTask.PUSH_THUMBNAIL_FILE to SyncState.UPLOADING,
                SyncChangeTask.PUSH_MAP_THUMBNAIL to SyncState.UPLOADING,
                SyncChangeTask.PUSH_THUMBNAIL to SyncState.UPLOADED,
                SyncChangeTask.FETCH_THUMBNAIL to SyncState.DOWNLOADED,
                SyncChangeTask.FETCH_THUMBNAIL_FILE to SyncState.DOWNLOADING,
                SyncChangeTask.FETCH_FILE to SyncState.DOWNLOADED,
                SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL_FILE to SyncState.INITIAL,
                SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL to SyncState.INITIAL,
                SyncChangeTask.DELETE_THUMBNAIL_FILE to SyncState.INITIAL,
                SyncChangeTask.DELETE_THUMBNAIL to SyncState.INITIAL,
            )
        assertEquals(SyncChangeTask.entries.toSet(), expected.keys)
        for ((task, state) in expected) {
            assertEquals(state, SyncStateMachine.nextSyncState(task), "state for $task")
        }
    }

    @Test
    fun nextTaskTypeMatchesDartTable() {
        val expected =
            mapOf(
                SyncChangeTask.DELETE to SyncChangeTask.DELETE,
                SyncChangeTask.PUSH_MAP to SyncChangeTask.DELETE,
                SyncChangeTask.PUSH_FILE to SyncChangeTask.DELETE,
                SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE to SyncChangeTask.PUSH_THUMBNAIL_FILE,
                SyncChangeTask.PUSH_MAP_FILE to SyncChangeTask.PUSH_FILE,
                SyncChangeTask.PUSH_THUMBNAIL_FILE to SyncChangeTask.PUSH_FILE,
                SyncChangeTask.PUSH_MAP_THUMBNAIL to SyncChangeTask.PUSH_THUMBNAIL,
                SyncChangeTask.PUSH_THUMBNAIL to SyncChangeTask.DELETE,
                SyncChangeTask.FETCH_THUMBNAIL to SyncChangeTask.DELETE,
                SyncChangeTask.FETCH_THUMBNAIL_FILE to SyncChangeTask.FETCH_FILE,
                SyncChangeTask.FETCH_FILE to SyncChangeTask.DELETE,
                SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL_FILE to
                    SyncChangeTask.DELETE_THUMBNAIL_FILE,
                SyncChangeTask.PUSH_MAP_DELETE_THUMBNAIL to SyncChangeTask.DELETE_THUMBNAIL,
                SyncChangeTask.DELETE_THUMBNAIL_FILE to SyncChangeTask.DELETE_THUMBNAIL,
                SyncChangeTask.DELETE_THUMBNAIL to SyncChangeTask.DELETE,
            )
        assertEquals(SyncChangeTask.entries.toSet(), expected.keys)
        for ((task, next) in expected) {
            assertEquals(next, SyncStateMachine.nextTaskType(task), "next for $task")
        }
    }

    @Test
    fun mediaUploadDetectionMatchesDart() {
        val media =
            setOf(
                SyncChangeTask.PUSH_MAP_FILE,
                SyncChangeTask.PUSH_MAP_THUMBNAIL,
                SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE,
                SyncChangeTask.PUSH_THUMBNAIL,
                SyncChangeTask.PUSH_THUMBNAIL_FILE,
                SyncChangeTask.PUSH_FILE,
            )
        for (task in SyncChangeTask.entries) {
            assertEquals(task in media, SyncStateMachine.isMediaUploadTask(task), "task $task")
        }
        assertFalse(SyncStateMachine.isMediaUploadTask(null))
    }

    @Test
    fun editKeepsInFlightMediaUpload() {
        assertEquals(
            SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE,
            SyncStateMachine.nextTaskAfterUpdate(
                table = "item",
                thumbnailIsNull = false,
                itemType = ItemType.IMAGE,
                mediaChanges = false,
                pending = SyncChangeTask.PUSH_MAP_THUMBNAIL_FILE,
            ),
        )
        assertEquals(
            SyncChangeTask.PUSH_MAP_FILE,
            SyncStateMachine.nextTaskAfterUpdate(
                table = "item",
                thumbnailIsNull = true,
                itemType = ItemType.DOCUMENT,
                mediaChanges = false,
                pending = SyncChangeTask.PUSH_FILE,
            ),
        )
    }

    @Test
    fun plainEditWithoutMediaCollapsesToMapPush() {
        val next =
            SyncStateMachine.nextTaskAfterUpdate(
                table = "item",
                thumbnailIsNull = true,
                itemType = ItemType.TEXT,
                mediaChanges = false,
                pending = null,
            )
        assertEquals(SyncChangeTask.PUSH_MAP, next)
        assertFalse(SyncStateMachine.isMediaUploadTask(next))
    }

    @Test
    fun mediaChangeRecomputesTask() {
        assertEquals(
            SyncChangeTask.PUSH_MAP_FILE,
            SyncStateMachine.nextTaskAfterUpdate(
                table = "item",
                thumbnailIsNull = true,
                itemType = ItemType.AUDIO,
                mediaChanges = true,
                pending = null,
            ),
        )
        assertTrue(SyncStateMachine.isMediaUploadTask(SyncChangeTask.PUSH_MAP_FILE))
    }
}
