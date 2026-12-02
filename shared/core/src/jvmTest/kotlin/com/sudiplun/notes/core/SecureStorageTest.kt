package com.sudiplun.notes.core

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SecureStorageTest {
    private val delegate = FakeSecureStorage()
    private val storage = CachingSecureStorage(delegate)

    @Test
    fun missingKeyWithAFixedDefaultReturnsTheDefault() = runTest {
        assertEquals("Note Safe", storage.read(SecureStorageDefaults.APP_NAME))
        assertEquals("ntsmedia", storage.read(SecureStorageDefaults.MEDIA_DIR))
        assertEquals("ntsbackup", storage.read(SecureStorageDefaults.BACKUP_DIR))
        assertEquals("notetoself.db", storage.read(SecureStorageDefaults.DB_FILE))
        assertNull(storage.read("master_key"))
    }

    @Test
    fun readIsCachedForTheSession() = runTest {
        delegate.values["master_key"] = "abc"
        assertEquals("abc", storage.read("master_key"))

        delegate.values["master_key"] = "changed"
        assertEquals("abc", storage.read("master_key"), "the session cache wins")
    }

    @Test
    fun writeUpdatesTheStoreAndTheCache() = runTest {
        storage.write("master_key", "abc")
        assertEquals("abc", delegate.values["master_key"])
        assertEquals("abc", storage.read("master_key"))

        storage.write("master_key", "def")
        assertEquals("def", delegate.values["master_key"])
        assertEquals("def", storage.read("master_key"))
    }

    @Test
    fun deleteDropsTheCachedValue() = runTest {
        delegate.values["master_key"] = "abc"
        storage.read("master_key")
        storage.delete("master_key")

        assertNull(delegate.values["master_key"])
        assertEquals("Note Safe", storage.read(SecureStorageDefaults.APP_NAME))
        assertNull(storage.read("master_key"))
    }

    @Test
    fun containsKeyFollowsTheStoreAndCachesTheValue() = runTest {
        delegate.values["master_key"] = "abc"
        assertTrue(storage.containsKey("master_key"))
        assertEquals("abc", storage.read("master_key"))
        assertFalse(storage.containsKey("missing"))
    }

    @Test
    fun fixedDefaultsCanBeOverriddenInTheStore() = runTest {
        delegate.values[SecureStorageDefaults.APP_NAME] = "My Safe"
        assertEquals("My Safe", storage.read(SecureStorageDefaults.APP_NAME))
    }

    private class FakeSecureStorage : SecureStorage {
        val values = mutableMapOf<String, String>()

        override suspend fun read(key: String): String? = values[key]

        override suspend fun write(key: String, value: String) {
            values[key] = value
        }

        override suspend fun delete(key: String) {
            values.remove(key)
        }

        override suspend fun containsKey(key: String): Boolean = values.containsKey(key)
    }
}
