package com.sudiplun.notes.auth

import com.sudiplun.notes.core.MapCodec
import com.sudiplun.notes.database.NoteSafeDatabase
import com.sudiplun.notes.sync.SyncPreferenceKeys
import com.sudiplun.notes.sync.SyncPreferences
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.functions.functions
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

class DeviceLimitExceededException(message: String) : Exception(message)

interface DeviceApi {
    suspend fun register(deviceId: String, title: String)

    suspend fun remove(deviceId: String)

    suspend fun disable(deviceId: String)

    suspend fun listDevices(): List<RegisteredDevice>
}

class SupabaseDeviceApi(private val supabase: SupabaseClient) : DeviceApi {
    override suspend fun register(deviceId: String, title: String) {
        val response =
            supabase.functions.invoke(REGISTER) {
                method = HttpMethod.Post
                contentType(ContentType.Application.Json)
                setBody(body(deviceId, title))
                expectSuccess = false
            }
        ensureAccepted(response.status.value, response.bodyAsText())
    }

    override suspend fun remove(deviceId: String) {
        supabase.functions.invoke(REMOVE) {
            method = HttpMethod.Post
            header("deviceId", deviceId)
            contentType(ContentType.Application.Json)
            setBody("{}")
            expectSuccess = false
        }
    }

    override suspend fun disable(deviceId: String) {
        val response =
            supabase.functions.invoke(REMOVE) {
                method = HttpMethod.Post
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("deviceId", deviceId) }.toString())
                expectSuccess = false
            }
        if (response.status.value !in 200..299) {
            throw Exception(
                remoteError(response.bodyAsText())
                    ?: "remove_device failed (${response.status.value})"
            )
        }
    }

    override suspend fun listDevices(): List<RegisteredDevice> =
        supabase
            .from(DEVICES_TABLE)
            .select {
                order("status", Order.DESCENDING)
                order("last_at", Order.DESCENDING)
            }
            .decodeList<RegisteredDevice>()

    private fun body(deviceId: String, title: String): String =
        buildJsonObject {
                put("deviceId", deviceId)
                put("title", title)
            }
            .toString()

    private fun ensureAccepted(status: Int, body: String) {
        if (status in 200..299) return
        val error = remoteError(body) ?: "register_device failed ($status)"
        if (error.contains("limit", ignoreCase = true)) {
            throw DeviceLimitExceededException(error)
        }
        throw Exception(error)
    }

    private fun remoteError(body: String): String? =
        runCatching {
                val decoded = Json.parseToJsonElement(body) as? JsonObject
                (decoded?.get("error") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            }
            .getOrNull()

    private companion object {
        const val REGISTER = "register_device"
        const val REMOVE = "remove_device"
        const val DEVICES_TABLE = "devices"
    }
}

class LocalAccountStore(private val database: NoteSafeDatabase) {
    private val queries
        get() = database.notesQueries

    fun upsertProfile(userId: String, email: String?, now: Long = MapCodec.nowUtc()) {
        queries.upsertProfile(
            id = userId,
            email = email ?: "",
            username = null,
            thumbnail = null,
            url = null,
            type = null,
            updated_at = now,
            at = now,
        )
    }

    fun associateCategoriesWithProfile(userId: String) {
        queries.associateCategoriesWithProfile(userId)
    }

    fun deleteAllCategories() {
        queries.deleteAllCategories()
    }

    /** Drops every queued change so a later session cannot replay the old user's notes. */
    fun deleteAllChanges() {
        queries.selectAllChanges().executeAsList().forEach { queries.deleteChange(it.id) }
    }
}

interface DeviceInfo {
    fun title(): String
}

object UnsupportedDeviceInfo : DeviceInfo {
    override fun title(): String = "Unknown Device"
}

@OptIn(ExperimentalUuidApi::class)
class DeviceRegistrar(
    private val auth: AuthGateway,
    private val api: DeviceApi,
    private val preferences: SyncPreferences,
    private val store: LocalAccountStore,
    private val now: () -> Long = { MapCodec.nowUtc() },
) {
    suspend fun deviceId(): String {
        preferences
            .get(SyncPreferenceKeys.DEVICE_ID)
            ?.takeIf { it.isNotEmpty() }
            ?.let {
                return it
            }
        val created = Uuid.random().toString()
        preferences.put(SyncPreferenceKeys.DEVICE_ID, created)
        return created
    }

    suspend fun register(deviceTitle: String): RegisterOutcome {
        val userId = auth.userId() ?: return RegisterOutcome.Failed("not signed in")
        val deviceId = deviceId()
        return try {
            api.register(deviceId, deviceTitle)
            preferences.put(SyncPreferenceKeys.DEVICE_REGISTERED, userId)
            store.upsertProfile(userId, auth.email(), now())
            store.associateCategoriesWithProfile(userId)
            RegisterOutcome.Success
        } catch (e: DeviceLimitExceededException) {
            RegisterOutcome.DeviceLimitExceeded
        } catch (t: Throwable) {
            val msg = t.message.orEmpty()
            if (msg.contains("limit", ignoreCase = true)) {
                RegisterOutcome.DeviceLimitExceeded
            } else {
                RegisterOutcome.Failed(msg.ifEmpty { "register device failed" })
            }
        }
    }

    suspend fun remove(deviceId: String) {
        api.remove(deviceId)
    }

    suspend fun disable(deviceId: String) {
        api.disable(deviceId)
    }

    suspend fun listDevices(): List<RegisteredDevice> = api.listDevices()

    suspend fun currentDeviceId(): String? =
        preferences.get(SyncPreferenceKeys.DEVICE_ID)?.takeIf { it.isNotEmpty() }
}
