package com.sudiplun.notes.sync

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
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

class SupabaseRemoteSyncApi(private val supabase: SupabaseClient) : RemoteSyncApi {
    override suspend fun pushChanges(deviceId: String, batches: List<TableChanges>) {
        val body = buildJsonObject {
            put(
                "allChanges",
                buildJsonArray {
                    batches.forEach { batch ->
                        add(
                            buildJsonObject {
                                put("table", batch.table)
                                put("changes", JsonArray(batch.changes))
                            }
                        )
                    }
                },
            )
        }

        val response = invoke("push_changes", deviceId, body)
        ensureSuccess(response.status.value, response.bodyAsText())
    }

    override suspend fun fetchChanges(
        deviceId: String,
        lastAt: String,
    ): Map<String, List<JsonObject>> {
        val body = buildJsonObject { put("lastAt", lastAt) }
        val response = invoke("fetch_changes", deviceId, body)
        val text = response.bodyAsText()
        ensureSuccess(response.status.value, text)

        val decoded =
            runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
                ?: return emptyMap()

        return decoded
            .mapNotNull { (table, element) ->
                val rows = element as? JsonArray ?: return@mapNotNull null
                table to rows.mapNotNull { it as? JsonObject }
            }
            .toMap()
    }

    private suspend fun invoke(function: String, deviceId: String, body: JsonObject) =
        supabase.functions.invoke(function) {
            method = HttpMethod.Post
            header("deviceId", deviceId)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
            expectSuccess = false
        }

    private fun ensureSuccess(status: Int, body: String) {
        if (status in 200..299) return
        throw RemoteSyncException(status, remoteError(body))
    }

    private fun remoteError(body: String): String {
        val error =
            runCatching {
                    val element = Json.parseToJsonElement(body)
                    ((element as? JsonObject)?.get("error") as? JsonPrimitive)?.contentOrNull
                }
                .getOrNull()
        return error ?: body
    }
}
