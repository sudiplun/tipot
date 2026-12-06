package com.sudiplun.notes.sync

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

class NoopSyncEngine : SyncEngine {
    private val _status = MutableStateFlow(SyncStatus())
    override val status = _status.asStateFlow()

    private val _events = MutableSharedFlow<SyncEvent>()
    override val events = _events.asSharedFlow()

    override suspend fun start(config: SyncConfig) {
        _status.value = _status.value.copy(running = false, error = "sync not implemented yet")
    }

    override suspend fun triggerSync() = Unit

    override suspend fun stop() {
        _status.value = SyncStatus()
    }
}
