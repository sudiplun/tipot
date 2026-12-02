package com.sudiplun.notes.core

import com.sudiplun.notes.core.model.Category
import com.sudiplun.notes.core.model.Item
import com.sudiplun.notes.core.model.Profile
import kotlin.test.Test
import kotlin.test.assertEquals

/** Guards the numeric enum values and the map fallbacks against regressions. */
class WireContractTest {
    @Test
    fun itemTypeValuesMatchDart() {
        assertEquals(100_000, ItemType.TEXT.value)
        assertEquals(110_000, ItemType.IMAGE.value)
        assertEquals(130_000, ItemType.AUDIO.value)
        assertEquals(180_000, ItemType.TASK.value)
        assertEquals(180_010, ItemType.COMPLETED_TASK.value)
        assertEquals(ItemType.DOCUMENT, ItemType.fromValue(140_000))
    }

    @Test
    fun changeTaskValuesAreNotOrdinals() {
        assertEquals(0, SyncChangeTask.DELETE.value)
        assertEquals(10, SyncChangeTask.PUSH_MAP.value)
        assertEquals(20, SyncChangeTask.PUSH_FILE.value)
        assertEquals(140, SyncChangeTask.DELETE_THUMBNAIL.value)
    }

    @Test
    fun nullAndMissingKeysResolveToDefaults() {
        val m = mapOf<String, Any?>("email" to null, "type" to null)
        assertEquals("", MapCodec.getString(m, "email"))
        assertEquals(0, MapCodec.getInt(m, "type"))
        assertEquals("fallback", MapCodec.getString(m, "missing", "fallback"))
    }

    @Test
    fun profileRoundTripsThroughWireKeys() {
        val p = Profile(id = "u1", email = "a@b.c", thumbnail = byteArrayOf(1, 2, 3))
        val row = p.toMap()
        assertEquals("AQID", row["thumbnail"])
        assertEquals("u1", Profile.fromMap(row).id)
        assertEquals("a@b.c", Profile.fromMap(row).email)
    }

    @Test
    fun itemTypeIsStoredAsInt() {
        val row = Item(id = "i1", groupId = "g1", type = ItemType.VIDEO).toMap()
        assertEquals(120_000, row["type"])
        assertEquals(ItemType.VIDEO, Item.fromMap(row).type)
    }

    @Test
    fun categoryEmptyTitleBecomesCategory() {
        assertEquals("Category", Category(title = "").toMap()["title"])
    }
}
