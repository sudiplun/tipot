package com.sudiplun.notes.auth

import com.sudiplun.notes.core.MapCodec
import com.sudiplun.notes.database.NoteSafeDatabase
import com.sudiplun.notes.sync.SyncPreferenceKeys
import com.sudiplun.notes.sync.SyncPreferences
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.functions.functions
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Raised when `register_device` reports the plan's device limit. */
class DeviceLimitExceededException(message: String) : Exception(message)

/** `devices` table access; the edge function owns the plan checks. */
interface DeviceApi {
    /** @throws DeviceLimitExceededException when the plan's device limit is hit. */
    suspend fun register(deviceId: String, title: String)

    /** `remove_device`: detach the device from the account on sign-out. */
    suspend fun remove(deviceId: String)
}

/**
 * Port of the `register_device` / `remove_device` edge-function calls.
 *
 * `register_device` takes `{ "deviceId", "title" }` and answers 400 with
 * `{ "error": "Device limit exceeded." }` or `{ "error": "Registered with
 * another user." }`; the message is what the Flutter UI shows.
 */
class SupabaseDeviceApi(private val supabase: SupabaseClient) : DeviceApi {

    override suspend fun register(deviceId: String, title: String) {
        val response = supabase.functions.invoke(REGISTER) {
            method = HttpMethod.Post
            contentType(ContentType.Application.Json)
            setBody(body(deviceId, title))
            expectSuccess = false
        }
        ensureAccepted(response.status.value, response.bodyAsText())
    }

    override suspend fun remove(deviceId: String) {
        // Dart ignores a failing removal on sign-out; so does this.
        supabase.functions.invoke(REMOVE) {
            method = HttpMethod.Post
            header("deviceId", deviceId)
            contentType(ContentType.Application.Json)
            setBody("{}")
            expectSuccess = false
        }
    }

    private fun body(deviceId: String, title: String): String =
        buildJsonObject {
            put("deviceId", deviceId)
            put("title", title)
        }.toString()

    private fun ensureAccepted(status: Int, body: String) {
        if (status in 200..299) return
        val error = remoteError(body) ?: "register_device failed ($status)"
        if (error.contains("limit", ignoreCase = true)) {
            throw DeviceLimitExceededException(error)
        }
        throw Exception(error)
    }

    private fun remoteError(body: String): String? = runCatching {
        val decoded = Json.parseToJsonElement(body) as? JsonObject
        (decoded?.get("error") as? kotlinx.serialization.json.JsonPrimitive)
            ?.contentOrNull
    }.getOrNull()

    private companion object {
        const val REGISTER = "register_device"
        const val REMOVE = "remove_device"
    }
}

/**
 * Local rows touched by registration and sign-out: the `profile` row and the
 * categories created before the account existed.
 *
 * Ports `ModelProfile.upcertChangeFromServer`, `ModelCategory.associateWithProfile`
 * and the sign-out wipe of `ModelCategory.deleteAll`.
 */
class LocalAccountStore(private val database: NoteSafeDatabase) {

    private val queries get() = database.notesQueries

    /** Insert the profile when absent; the Flutter app updates only fields. */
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

    /** Adopt categories created offline under this profile. */
    fun associateCategoriesWithProfile(userId: String) {
        queries.associateCategoriesWithProfile(userId)
    }

    /** Sign-out wipe; `itemgroup` and `item` cascade with the category. */
    fun deleteAllCategories() {
        queries.deleteAllCategories()
    }
}

/** The device name shown in the account's device list. */
interface DeviceInfo {
    fun title(): String
}

/** Fallback for a platform without a backend, matching `getDeviceName`. */
object UnsupportedDeviceInfo : DeviceInfo {
    override fun title(): String = "Unknown Device"
}

/**
 * Port of `AppTask.registerDevice` plus the `device_id` preference handling.
 *
 * The device id is a client-side UUID v4 created once (page_signin also creates
 * it after sign-in); `device_registered` stores the user it belongs to, which is
 * what makes onboarding move on to the key setup.
 */
@OptIn(ExperimentalUuidApi::class)
class DeviceRegistrar(
    private val auth: AuthGateway,
    private val api: DeviceApi,
    private val preferences: SyncPreferences,
    private val store: LocalAccountStore,
    private val now: () -> Long = { MapCodec.nowUtc() },
) {

    /** Creates and stores the device id on first use, like the Flutter app. */
    suspend fun deviceId(): String {
        preferences.get(SyncPreferenceKeys.DEVICE_ID)
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }
        val created = Uuid.random().toString()
        preferences.put(SyncPreferenceKeys.DEVICE_ID, created)
        return created
    }

    /**
     * Registers this device and records the profile.
     *
     * The preference is written only after the function accepts the device, so a
     * device-limit failure can be retried after removing another device.
     */
    suspend fun register(deviceTitle: String): RegisterOutcome {
        val userId = auth.userId()
            ?: return RegisterOutcome.Failed("not signed in")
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
            RegisterOutcome.Failed(t.message ?: "register device failed")
        }
    }

    /** `remove_device` on sign-out; the API already ignores its own failures. */
    suspend fun remove(deviceId: String) {
        api.remove(deviceId)
    }
}
