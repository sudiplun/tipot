package com.sudiplun.tipot.sync

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

data class SyncConfig(val supabaseUrl: String, val supabaseKey: String)

data class SyncStatus(
    val running: Boolean = false,
    val lastSyncedAt: Long? = null,
    val pendingChanges: Int = 0,
    val error: String? = null,
    val offline: Boolean = false,
)

interface SyncEngine {
    val status: StateFlow<SyncStatus>
    val events: SharedFlow<SyncEvent>

    suspend fun start(config: SyncConfig)

    suspend fun triggerSync()

    fun scheduleSync() {}

    suspend fun stop()
}

sealed interface SyncEvent {
    data class Pushed(val count: Int) : SyncEvent

    data class Fetched(val count: Int) : SyncEvent

    data class Failed(val reason: String) : SyncEvent
}
