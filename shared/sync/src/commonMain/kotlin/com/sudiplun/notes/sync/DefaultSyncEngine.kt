package com.sudiplun.notes.sync

import com.sudiplun.notes.core.isNetworkFailure
import com.sudiplun.notes.database.ChangeQueue
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class DefaultSyncEngine(
    private val steps: MapSyncSteps,
    private val thumbnails: ThumbnailSteps? = null,
    private val files: FileSteps? = null,
    private val realtime: RealtimeSync? = null,
    private val changes: ChangeQueue,
    private val preferences: SyncPreferences,
    private val hasMasterKey: suspend () -> Boolean,
    private val deviceRemoved: suspend () -> Boolean = { false },
    private val scope: CoroutineScope,
    private val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val debounceMillis: Long = 1_000,
    private val heartbeatMillis: Long = 1_000,
) : SyncEngine {
    private val _status = MutableStateFlow(SyncStatus())
    override val status = _status.asStateFlow()

    private val _events = MutableSharedFlow<SyncEvent>(extraBufferCapacity = 16)
    override val events = _events.asSharedFlow()

    private var config: SyncConfig? = null
    private var debounceJob: Job? = null
    private var syncing = false
    private var syncAgain = false

    override suspend fun start(config: SyncConfig) {
        this.config = config
        realtime?.ensureStarted()

        _status.value = _status.value.copy(pendingChanges = changes.count().toInt())
    }

    override fun scheduleSync() {
        if (syncing) {
            syncAgain = true
            return
        }
        debounceJob?.cancel()
        debounceJob =
            scope.launch {
                delay(debounceMillis)
                triggerSync()
            }
    }

    override suspend fun triggerSync() = runCycle()

    override suspend fun stop() {
        debounceJob?.cancel()
        debounceJob = null
        realtime?.stop()
        preferences.delete(SyncPreferenceKeys.SYNC_RUNNING_AT)
        _status.value = SyncStatus()
    }

    private suspend fun runCycle() {
        if (syncing) {
            syncAgain = true
            return
        }
        syncing = true
        var success = false
        try {
            if (!hasMasterKey()) return
            if (deviceRemoved()) return

            realtime?.ensureStarted()

            _status.value =
                _status.value.copy(
                    running = true,
                    pendingChanges = changes.count().toInt(),
                    error = null,
                )

            coroutineScope {
                val heartbeat = launch {
                    while (isActive) {
                        preferences.put(SyncPreferenceKeys.SYNC_RUNNING_AT, nowMillis().toString())
                        delay(heartbeatMillis)
                    }
                }
                try {
                    do {
                        syncAgain = false
                        val push = steps.push()
                        _events.tryEmit(SyncEvent.Pushed(push.pushed))
                        val fetch = steps.fetch()
                        _events.tryEmit(SyncEvent.Fetched(fetch.applied))
                        files?.delete()
                        thumbnails?.delete()
                        thumbnails?.push()
                        thumbnails?.fetch()
                        files?.push()
                        files?.fetch()
                        if (push.hasMore) syncAgain = true
                    } while (syncAgain)
                } finally {
                    heartbeat.cancel()
                    preferences.delete(SyncPreferenceKeys.SYNC_RUNNING_AT)
                }
            }
            success = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteSyncException) {
            _status.value = _status.value.copy(error = e.remoteError, offline = false)
            _events.tryEmit(SyncEvent.Failed(e.remoteError))
        } catch (t: Throwable) {
            val offline = isNetworkFailure(t)
            val reason = t.message ?: t::class.simpleName ?: "sync failed"
            _status.value =
                _status.value.copy(error = if (offline) null else reason, offline = offline)
            _events.tryEmit(SyncEvent.Failed(if (offline) NO_INTERNET_REASON else reason))
        } finally {
            syncing = false
            _status.value =
                _status.value.copy(
                    running = false,
                    lastSyncedAt = if (success) nowMillis() else _status.value.lastSyncedAt,
                    pendingChanges = changes.count().toInt(),
                    offline = if (success) false else _status.value.offline,
                )
        }
    }
}
