package com.sudiplun.notes.sync

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.database.ChangeQueue
import com.sudiplun.notes.database.NoteSafeDatabase
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ChangeInteropTest {
    private val fixture: JsonObject =
        Json.parseToJsonElement(
                ChangeInteropTest::class
                    .java
                    .classLoader
                    .getResourceAsStream("change_fixture.json")!!
                    .bufferedReader()
                    .readText()
            )
            .jsonObject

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
            val database = NoteSafeDatabase(driver)
            val queue = ChangeQueue(database)
            val remote =
                object : RemoteSyncApi {
                    override suspend fun pushChanges(
                        deviceId: String,
                        batches: List<TableChanges>,
                    ) = Unit

                    override suspend fun fetchChanges(
                        deviceId: String,
                        lastAt: String,
                    ): Map<String, List<JsonObject>> = mapOf("category" to listOf(envelope))
                }
            val prefs =
                object : SyncPreferences {
                    val values = mutableMapOf<String, String>()

                    override suspend fun get(key: String) = values[key]

                    override suspend fun put(key: String, value: String) {
                        values[key] = value
                    }

                    override suspend fun delete(key: String) {
                        values.remove(key)
                    }
                }
            val store = SqlDelightLocalRowStore(database)

            val service =
                MapSyncService(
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
            val row = database.notesQueries.selectCategoryById("row-1").executeAsOne()
            assertEquals("Work", row.title)
            assertTrue(queue.all().isEmpty())
        } finally {
            driver.close()
        }
    }

    private fun hex(value: String): ByteArray =
        ByteArray(value.length / 2) { value.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    private fun bytesToHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
