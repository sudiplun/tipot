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

enum class RealtimeStatus {
    Subscribed,
    Error,
}

interface RealtimeListener {
    suspend fun subscribe(
        userId: String,
        onInsert: suspend (deviceId: String?) -> Unit,
        onStatus: (RealtimeStatus) -> Unit,
    )

    suspend fun unsubscribe()
}

interface RealtimeSync {
    suspend fun ensureStarted()

    suspend fun stop()
}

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
            fallbackJob =
                scope.launch {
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
                onInsert = { remoteDeviceId -> if (remoteDeviceId != deviceId) onRemoteChange() },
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
            RealtimeStatus.Error ->
                scope.launch {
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
        retryJob =
            scope.launch {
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

        changesJob =
            scope.launch {
                newChannel
                    .postgresChangeFlow<PostgresAction.Insert>(SCHEMA) {
                        table = TABLE
                        filter("user_id", FilterOperator.EQ, userId)
                    }
                    .collect { insert ->
                        val remoteDeviceId =
                            (insert.record["device_id"] as? JsonPrimitive)?.contentOrNull
                        onInsert(remoteDeviceId)
                    }
            }

        statusJob =
            scope.launch {
                newChannel.status.collect { status ->
                    when (status) {
                        RealtimeChannel.Status.SUBSCRIBED -> onStatus(RealtimeStatus.Subscribed)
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
