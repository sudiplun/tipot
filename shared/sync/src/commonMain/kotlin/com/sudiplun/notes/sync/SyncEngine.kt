package com.sudiplun.notes.sync

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** Backend configuration, injected from the platform build (BuildKonfig/.env). */
data class SyncConfig(
    val supabaseUrl: String,
    val supabaseKey: String,
)

data class SyncStatus(
    val running: Boolean = false,
    val lastSyncedAt: Long? = null,
    val pendingChanges: Int = 0,
    val error: String? = null,
)

/**
 * Phase 2 contract for the port of lib/utils/utils_sync.dart (1,455 LOC).
 *
 * Implementations must keep the existing wire format:
 *  - per-row payloads wrapped with a random key and AES-equivalent secretbox
 *    (see CryptoService.encryptChange)
 *  - batched push transactions against the `changes` table
 *  - encrypted thmbs/media uploads to Supabase Storage
 *  - Realtime `sync_events` listener plus the 60 s fallback poll
 */
interface SyncEngine {
    val status: StateFlow<SyncStatus>
    val events: SharedFlow<SyncEvent>

    suspend fun start(config: SyncConfig)
    suspend fun triggerSync()

    /** Coalesces a local change into one later cycle (`scheduleSync`). */
    fun scheduleSync() {}

    suspend fun stop()
}

sealed interface SyncEvent {
    data class Pushed(val count: Int) : SyncEvent
    data class Fetched(val count: Int) : SyncEvent
    data class Failed(val reason: String) : SyncEvent
}
