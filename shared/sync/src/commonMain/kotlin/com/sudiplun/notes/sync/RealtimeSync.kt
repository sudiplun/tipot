package com.sudiplun.notes.sync

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Channel status as far as the retry logic is concerned. */
enum class RealtimeStatus {
    /** The `sync-events` channel is subscribed and delivering events. */
    Subscribed,

    /** The channel failed or timed out and must be recreated. */
    Error,
}

/**
 * Seam over the Supabase Realtime `sync-events` subscription so the retry and
 * fallback logic can be tested without a live project.
 */
interface RealtimeListener {
    /**
     * Subscribes to `INSERT` events on `public.sync_events` filtered to
     * [userId].
     *
     * @param onInsert invoked with the event's `device_id` for every insert
     *   (the caller filters out its own device).
     * @param onStatus invoked when the channel is subscribed or breaks.
     */
    suspend fun subscribe(
        userId: String,
        onInsert: suspend (deviceId: String?) -> Unit,
        onStatus: (RealtimeStatus) -> Unit,
    )

    /** Removes the channel and stops delivering callbacks. */
    suspend fun unsubscribe()
}

/** Re-arms the Realtime listener; implemented by [RealtimeSyncCoordinator]. */
interface RealtimeSync {
    /** Idempotent: starts the listener and fallback poll if not already running. */
    suspend fun ensureStarted()

    /** Stops the listener, retries and the fallback poll. */
    suspend fun stop()
}

/**
 * Port of `SyncUtils.startRealtimeSync` / `stopRealtimeSync` plus the 60 s
 * `startAutoSync` fallback timer.
 *
 * Behaviour kept from the Flutter app:
 *  - the subscription is idempotent unless it has been stopped;
 *  - a missing signed-in user is a no-op;
 *  - inserts from the local `device_id` are ignored;
 *  - a channel error removes it and retries with a 5 s delay that doubles up
 *    to 60 s; a successful subscribe resets it to 5 s;
 *  - an independent 60 s timer triggers a sync even if Realtime is down.
 */
class RealtimeSyncCoordinator(
    private val listener: RealtimeListener,
    private val preferences: SyncPreferences,
    private val scope: CoroutineScope,
    private val currentUserId: suspend () -> String?,
    private val onRemoteChange: () -> Unit,
    private val fallbackMillis: Long = FALLBACK_MILLIS,
    private val initialRetryMillis: Long = INITIAL_RETRY_MILLIS,
    private val maxRetryMillis: Long = MAX_RETRY_MILLIS,
) : RealtimeSync {

    private var started = false
    private var starting = false
    private var deviceId = ""
    private var fallbackJob: Job? = null
    private var retryJob: Job? = null
    private var retryMillis = initialRetryMillis

    override suspend fun ensureStarted() {
        if (started || starting) return
        val userId = currentUserId() ?: return
        starting = true
        try {
            deviceId = preferences.get(SyncPreferenceKeys.DEVICE_ID).orEmpty()
            fallbackJob = scope.launch {
                while (isActive) {
                    delay(fallbackMillis)
                    onRemoteChange()
                }
            }
            started = true
            subscribe(userId)
        } finally {
            starting = false
        }
    }

    private suspend fun subscribe(userId: String) {
        try {
            listener.subscribe(
                userId = userId,
                onInsert = { remoteDeviceId ->
                    if (remoteDeviceId != deviceId) onRemoteChange()
                },
                onStatus = ::handleStatus,
            )
            retryJob?.cancel()
            retryJob = null
        } catch (t: Throwable) {
            scheduleRetry()
        }
    }

    private fun handleStatus(status: RealtimeStatus) {
        if (!started) return
        when (status) {
            RealtimeStatus.Subscribed -> retryMillis = initialRetryMillis
            // Drop the broken channel before retrying, like the Dart listener.
            RealtimeStatus.Error -> scope.launch {
                if (!started) return@launch
                listener.unsubscribe()
                scheduleRetry()
            }
        }
    }

    private fun scheduleRetry() {
        if (retryJob != null || !started) return
        val wait = retryMillis
        retryMillis = minOf(retryMillis * 2, maxRetryMillis)
        retryJob = scope.launch {
            delay(wait)
            retryJob = null
            if (!started) return@launch
            val userId = currentUserId() ?: return@launch
            subscribe(userId)
        }
    }

    override suspend fun stop() {
        started = false
        starting = false
        fallbackJob?.cancel()
        fallbackJob = null
        retryJob?.cancel()
        retryJob = null
        retryMillis = initialRetryMillis
        listener.unsubscribe()
    }

    companion object {
        const val FALLBACK_MILLIS = 60_000L
        const val INITIAL_RETRY_MILLIS = 5_000L
        const val MAX_RETRY_MILLIS = 60_000L
    }
}

/**
 * [RealtimeListener] over the supabase-kt Realtime plugin.
 *
 * Channel `sync-events`, PostgreSQL `INSERT` on `public.sync_events` filtered
 * by `user_id = <userId>`, matching the Flutter client. The app must install
 * the `Realtime` plugin and supply the signed-in user id.
 */
class SupabaseRealtimeListener(
    private val supabase: SupabaseClient,
    private val scope: CoroutineScope,
) : RealtimeListener {

    private var channel: RealtimeChannel? = null
    private var changesJob: Job? = null
    private var statusJob: Job? = null

    override suspend fun subscribe(
        userId: String,
        onInsert: suspend (deviceId: String?) -> Unit,
        onStatus: (RealtimeStatus) -> Unit,
    ) {
        unsubscribe()
        val newChannel = supabase.channel(CHANNEL)
        channel = newChannel

        changesJob = scope.launch {
            newChannel.postgresChangeFlow<PostgresAction.Insert>(SCHEMA) {
                table = TABLE
                filter("user_id", FilterOperator.EQ, userId)
            }.collect { insert ->
                val remoteDeviceId = (insert.record["device_id"] as? JsonPrimitive)?.contentOrNull
                onInsert(remoteDeviceId)
            }
        }

        statusJob = scope.launch {
            newChannel.status.collect { status ->
                when (status) {
                    RealtimeChannel.Status.SUBSCRIBED -> onStatus(RealtimeStatus.Subscribed)
                    // supabase-kt has no error enum; an unexpected drop back to
                    // UNSUBSCRIBED is the recoverable failure state.
                    RealtimeChannel.Status.UNSUBSCRIBED -> onStatus(RealtimeStatus.Error)
                    else -> Unit
                }
            }
        }

        newChannel.subscribe()
    }

    override suspend fun unsubscribe() {
        changesJob?.cancel()
        changesJob = null
        statusJob?.cancel()
        statusJob = null
        channel?.let { supabase.realtime.removeChannel(it) }
        channel = null
    }

    private companion object {
        const val CHANNEL = "sync-events"
        const val SCHEMA = "public"
        const val TABLE = "sync_events"
    }
}
