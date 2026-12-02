package com.sudiplun.notes.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.database.ChangeQueue
import com.sudiplun.notes.database.NoteSafeDatabase
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Consumes a change envelope produced by the Flutter app
 * (`CryptoUtils.getEncryptedBytesMap`) via `tool/crypto_fixtures.dart`, proving
 * the Phase 2 fetch path reads real Dart payloads.
 */
class ChangeInteropTest {
    private val fixture: JsonObject = Json.parseToJsonElement(
        ChangeInteropTest::class.java.classLoader
            .getResourceAsStream("change_fixture.json")!!
            .bufferedReader()
            .readText(),
    ).jsonObject

    private val masterKey: ByteArray = hex(fixture["masterKeyHex"]!!.jsonPrimitive.content)
    private val plainRowHex = fixture["plainRowHex"]!!.jsonPrimitive.content
    private val envelope = fixture["envelope"]!!.jsonObject

    @Test
    fun decryptsDartChangeEnvelope() {
        val row = EncryptedChangeRow.fromJson(envelope)
        val plain = CryptoService().decryptChange(row.toChangeCipher(), masterKey)
        assertEquals(plainRowHex, bytesToHex(plain))
        assertEquals("user-1|row-1", row.id)
    }

    @Test
    fun fetchAppliesDartEnvelopeToLocalStore() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            NoteSafeDatabase.Schema.create(driver)
            val queue = ChangeQueue(NoteSafeDatabase(driver))
            val remote = object : RemoteSyncApi {
                override suspend fun pushChanges(deviceId: String, batches: List<TableChanges>) = Unit
                override suspend fun fetchChanges(
                    deviceId: String,
                    lastAt: String,
                ): Map<String, List<JsonObject>> = mapOf("category" to listOf(envelope))
            }
            val prefs = object : SyncPreferences {
                val values = mutableMapOf<String, String>()
                override suspend fun get(key: String) = values[key]
                override suspend fun put(key: String, value: String) {
                    values[key] = value
                }

                override suspend fun delete(key: String) {
                    values.remove(key)
                }
            }
            val upserts = mutableListOf<JsonObject>()
            val store = object : LocalRowStore {
                override suspend fun upsertFromServer(
                    table: String,
                    rowId: String,
                    row: JsonObject,
                    hasThumbnail: Boolean,
                ) {
                    assertEquals("category", table)
                    assertEquals("row-1", rowId)
                    upserts += row
                }

                override suspend fun deleteFromServer(table: String, rowId: String) =
                    error("unexpected delete")
            }

            val service = MapSyncService(
                crypto = CryptoService(),
                changes = queue,
                remote = remote,
                preferences = prefs,
                store = store,
                userId = "user-1",
                deviceId = "device-1",
                masterKey = { masterKey },
                nowIso = { "2026-12-02T00:00:00Z" },
            )

            val result = service.fetch()
            assertEquals(1, result.applied)
            assertEquals("Work", upserts.single()["title"]!!.jsonPrimitive.content)
            // No thumbnail in the Dart fixture, so no media download is queued.
            assertTrue(queue.all().isEmpty())
        } finally {
            driver.close()
        }
    }

    private fun hex(value: String): ByteArray =
        ByteArray(value.length / 2) {
            value.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }
}
