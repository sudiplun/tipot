package com.sudiplun.notes.database

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingStoreTest {
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var database: NoteSafeDatabase
    private lateinit var settings: SettingStore

    @BeforeTest
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        NoteSafeDatabase.Schema.create(driver)
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        database = NoteSafeDatabase(driver)
        settings = SettingStore(database)
    }

    @AfterTest
    fun tearDown() = driver.close()

    @Test
    fun putInsertsThenUpdatesTheValue() {
        settings.put("theme", "dark")
        assertEquals("dark", settings.get("theme"))
        assertEquals("dark", settings.get("theme", "light"))

        settings.put("theme", "light")
        assertEquals("light", settings.get("theme"))
        assertEquals(1L, database.notesQueries.selectAllSettings().executeAsList().size.toLong())
    }

    @Test
    fun typedHelpersCoverTheFlutterSpellings() {
        settings.put("local_auth", "yes")
        assertTrue(settings.getBoolean("local_auth"))
        settings.put("local_auth", "no")
        assertFalse(settings.getBoolean("local_auth"))

        settings.put("fontScale", "1.3")
        assertEquals(1.3, settings.getDouble("fontScale"))
        assertNull(settings.getDouble("missing"))
        assertFalse(settings.getBoolean("missing"))
        assertTrue(settings.getBoolean("missing", default = true))
        assertEquals("fallback", settings.get("missing", "fallback"))
    }

    @Test
    fun deleteFallsBackToTheCallersDefault() {
        settings.put("time_format", "H24")
        settings.delete("time_format")

        assertNull(settings.get("time_format"))
        assertEquals("H12", settings.get("time_format", "H12"))
    }
}
