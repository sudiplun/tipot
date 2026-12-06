package com.sudiplun.notes.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface SecureStorage {
    suspend fun read(key: String): String?

    suspend fun write(key: String, value: String)

    suspend fun delete(key: String)

    suspend fun containsKey(key: String): Boolean
}

object SecureStorageDefaults {
    const val APP_NAME = "app_name"
    const val MEDIA_DIR = "media_dir"
    const val BACKUP_DIR = "backup_dir"
    const val DB_FILE = "db_file"

    private val values =
        mapOf(
            APP_NAME to "Tipot",
            MEDIA_DIR to "ntsmedia",
            BACKUP_DIR to "ntsbackup",
            DB_FILE to "notetoself.db",
        )

    fun valueFor(key: String): String? = values[key]
}

class CachingSecureStorage(private val delegate: SecureStorage) : SecureStorage {
    private val cache = mutableMapOf<String, String?>()
    private val mutex = Mutex()

    override suspend fun read(key: String): String? =
        mutex.withLock {
            if (cache.containsKey(key)) {
                return cache[key] ?: SecureStorageDefaults.valueFor(key)
            }
            val value = delegate.read(key)
            cache[key] = value
            value ?: SecureStorageDefaults.valueFor(key)
        }

    override suspend fun write(key: String, value: String) =
        mutex.withLock {
            delegate.write(key, value)
            cache[key] = value
        }

    override suspend fun containsKey(key: String): Boolean =
        mutex.withLock {
            if (cache.containsKey(key)) return cache[key] != null
            if (!delegate.containsKey(key)) return false
            cache[key] = delegate.read(key)
            true
        }

    override suspend fun delete(key: String) =
        mutex.withLock {
            cache.remove(key)
            delegate.delete(key)
        }
}
