package com.sudiplun.notes.sync

import com.sudiplun.notes.database.ChangeQueue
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
import kotlinx.datetime.Clock

/**
 * Port of `SyncUtils.triggerSync` / `_handleChange` for the steps implemented
 * so far (map push + fetch).
 *
 * Kept behaviour:
 *  - concurrent requests are folded into the running cycle (`_syncAgain`);
 *  - `scheduleSync` debounces bursts by one second;
 *  - `sync_running_at` is refreshed while a cycle runs and removed afterwards;
 *  - a full `item` batch re-runs the cycle immediately;
 *  - a missing master key or a removed device skips the cycle.
 *
 * Media file upload/download runs after the thumbnail steps. A Realtime
 * listener (with its 60 s fallback poll) is re-armed at the start of every
 * cycle and stopped with the engine.
 */
class DefaultSyncEngine(
    private val steps: MapSyncSteps,
    /** Thumbnail upload/download, run after the map fetch. */
    private val thumbnails: ThumbnailSteps? = null,
    /** File upload/download, run after the thumbnail steps. */
    private val files: FileSteps? = null,
    /** Realtime `sync_events` listener plus the 60 s fallback poll. */
    private val realtime: RealtimeSync? = null,
    private val changes: ChangeQueue,
    private val preferences: SyncPreferences,
    /** `SyncUtils.canSync`: a sync needs the master key. */
    private val hasMasterKey: suspend () -> Boolean,
    /** `SyncUtils.checkDeviceStatus`: true when the device was signed out. */
    private val deviceRemoved: suspend () -> Boolean = { false },
    /** Scope used for the debounce timer. */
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
        _status.value = SyncStatus(pendingChanges = changes.count().toInt())
    }

    /** `_handleChange`: coalesce bursts into a single cycle. */
    override fun scheduleSync() {
        debounceJob?.cancel()
        debounceJob = scope.launch {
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
            // Let the running cycle pick this request up when it ends.
            syncAgain = true
            return
        }
        // Claim the cycle before the first suspension point.
        syncing = true
        var success = false
        try {
            if (!hasMasterKey()) return
            if (deviceRemoved()) return

            // The subscription does not survive a process restart, so re-arm
            // it (idempotently) whenever a cycle starts.
            realtime?.ensureStarted()

            _status.value = _status.value.copy(
                running = true,
                pendingChanges = changes.count().toInt(),
                error = null,
            )

            coroutineScope {
                val heartbeat = launch {
                    while (isActive) {
                        preferences.put(
                            SyncPreferenceKeys.SYNC_RUNNING_AT,
                            nowMillis().toString(),
                        )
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
                        // A capped item batch means the queue still has work.
                        if (push.hasMore) syncAgain = true
                    } while (syncAgain)
                } finally {
                    heartbeat.cancel()
                    preferences.delete(SyncPreferenceKeys.SYNC_RUNNING_AT)
                }
            }
            success = true
        } catch (e: RemoteSyncException) {
            _status.value = _status.value.copy(error = e.remoteError)
            _events.tryEmit(SyncEvent.Failed(e.remoteError))
        } catch (t: Throwable) {
            val reason = t.message ?: t::class.simpleName ?: "sync failed"
            _status.value = _status.value.copy(error = reason)
            _events.tryEmit(SyncEvent.Failed(reason))
        } finally {
            syncing = false
            _status.value = _status.value.copy(
                running = false,
                lastSyncedAt = if (success) nowMillis() else _status.value.lastSyncedAt,
                pendingChanges = changes.count().toInt(),
            )
        }
    }
}
