package com.sudiplun.notes.database

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.core.model.Change
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChangeQueueTest {
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var queue: ChangeQueue

    @BeforeTest
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        NoteSafeDatabase.Schema.create(driver)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        queue = ChangeQueue(NoteSafeDatabase(driver))
    }

    @AfterTest fun tearDown() = driver.close()

    private fun change(
        id: String,
        table: String = "item",
        type: SyncChangeTask = SyncChangeTask.PUSH_MAP,
        data: String = "cipher",
    ) =
        Change(
            id = id,
            name = table,
            data = data,
            type = type.value,
            thumbnail = null,
            map = """{"type":100000}""",
        )

    @Test
    fun upcertInsertsThenUpdatesAllFields() {
        queue.upcert(change("u1|row1"))
        assertEquals(1L, queue.count())
        assertEquals("item", queue.get("u1|row1")!!.name)

        queue.upcert(
            change(
                "u1|row1",
                table = "category",
                type = SyncChangeTask.PUSH_MAP_THUMBNAIL,
                data = "v2",
            )
        )
        assertEquals(1L, queue.count(), "upcert must not duplicate the row")
        val row = queue.get("u1|row1")!!
        assertEquals("category", row.name)
        assertEquals(SyncChangeTask.PUSH_MAP_THUMBNAIL.value, row.type)
        assertEquals("v2", row.data)
    }

    @Test
    fun queriesFilterByTypeAndTable() {
        queue.upcert(change("u|a", table = "item", type = SyncChangeTask.PUSH_MAP))
        queue.upcert(change("u|b", table = "item", type = SyncChangeTask.PUSH_MAP_FILE))
        queue.upcert(change("u|c", table = "itemgroup", type = SyncChangeTask.PUSH_MAP))
        queue.upcert(change("u|d", table = "category", type = SyncChangeTask.PUSH_MAP_THUMBNAIL))

        assertEquals(listOf("u|b"), queue.byType(SyncChangeTask.PUSH_MAP_FILE).map { it.id })
        assertEquals(
            setOf("u|a", "u|b", "u|c"),
            queue
                .byTypes(listOf(SyncChangeTask.PUSH_MAP, SyncChangeTask.PUSH_MAP_FILE))
                .map { it.id }
                .toSet(),
        )
        assertEquals(listOf("u|a"), queue.forTable("item", limit = 1).map { it.id })
        assertEquals(2L, queue.forTable("item").size.toLong())
        assertEquals(
            listOf("u|b"),
            queue.forTableAndTypes("item", listOf(SyncChangeTask.PUSH_MAP_FILE)).map { it.id },
        )
        assertEquals(emptyList(), queue.byTypes(emptyList()))
    }

    @Test
    fun updateTypeAndDelete() {
        queue.upcert(change("u|a"))
        queue.updateType("u|a", SyncChangeTask.PUSH_THUMBNAIL)
        assertEquals(SyncChangeTask.PUSH_THUMBNAIL.value, queue.get("u|a")!!.type)

        queue.delete("u|a")
        assertNull(queue.get("u|a"))
        assertEquals(0L, queue.count())
    }
}
