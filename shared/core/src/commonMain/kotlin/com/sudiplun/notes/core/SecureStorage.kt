package com.sudiplun.notes.core

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Platform key-value store for secrets (master key, media/backup directories,
 * app name, database file name).
 *
 * Implementations must keep values encrypted at rest:
 *  - Android: Android Keystore AES-GCM over SharedPreferences;
 *  - Linux desktop: libsecret via `secret-tool`.
 *
 * Values are opaque strings, matching `flutter_secure_storage` in the Flutter
 * app. The key names are shared with the Flutter client.
 */
interface SecureStorage {
    suspend fun read(key: String): String?
    suspend fun write(key: String, value: String)
    suspend fun delete(key: String)
    suspend fun containsKey(key: String): Boolean
}

/** Fixed fallbacks; the Flutter app never has to write these on first launch. */
object SecureStorageDefaults {
    const val APP_NAME = "app_name"
    const val MEDIA_DIR = "media_dir"
    const val BACKUP_DIR = "backup_dir"
    const val DB_FILE = "db_file"

    private val values = mapOf(
        APP_NAME to "Note Safe",
        MEDIA_DIR to "ntsmedia",
        BACKUP_DIR to "ntsbackup",
        DB_FILE to "notetoself.db",
    )

    /** The default for [key], or null when the key has no fixed fallback. */
    fun valueFor(key: String): String? = values[key]
}

/**
 * Port of `SecureStorage` caching in `lib/storage/storage_secure.dart`.
 *
 * Repeated reads in a session (startup and every page read the same handful of
 * values) are served from memory. A key with a fixed default returns that
 * default when the platform store has no value.
 */
class CachingSecureStorage(private val delegate: SecureStorage) : SecureStorage {
    private val cache = mutableMapOf<String, String?>()
    private val mutex = Mutex()

    override suspend fun read(key: String): String? = mutex.withLock {
        if (cache.containsKey(key)) {
            return cache[key] ?: SecureStorageDefaults.valueFor(key)
        }
        val value = delegate.read(key)
        cache[key] = value
        value ?: SecureStorageDefaults.valueFor(key)
    }

    override suspend fun write(key: String, value: String) = mutex.withLock {
        delegate.write(key, value)
        cache[key] = value
    }

    override suspend fun containsKey(key: String): Boolean = mutex.withLock {
        if (cache.containsKey(key)) return cache[key] != null
        if (!delegate.containsKey(key)) return false
        // Cache the value as well, matching the Dart implementation.
        cache[key] = delegate.read(key)
        true
    }

    override suspend fun delete(key: String) = mutex.withLock {
        cache.remove(key)
        delegate.delete(key)
    }
}
