package com.sudiplun.notes.crypto

import java.io.File
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@OptIn(ExperimentalEncodingApi::class)
class CryptoInteropTest {
    private val root = jsonFixture()
    private val crypto = CryptoService()

    private fun hex(value: String): ByteArray {
        if (value.isEmpty()) return ByteArray(0)
        return ByteArray(value.length / 2) {
            value.substring(it * 2, it * 2 + 2).toInt(16).toByte()
        }
    }

    private fun bytesToHex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    @Test
    fun argon2idMatchesDart() {
        val a = root["argon2id"]!!.jsonObject
        val salt = hex(a["saltHex"]!!.jsonPrimitive.content)
        val expected = hex(a["derivedKeyHex"]!!.jsonPrimitive.content)
        val derived = crypto.deriveKeyFromPassword(a["password"]!!.jsonPrimitive.content, salt)
        assertContentEquals(expected, derived, "Argon2id13 derivation differs from Dart")
    }

    @Test
    fun secretBoxOpensDartCiphertext() {
        val s = root["secretbox"]!!.jsonObject
        val plain =
            crypto.decryptBytes(
                cipher = hex(s["cipherHex"]!!.jsonPrimitive.content),
                nonce = hex(s["nonceHex"]!!.jsonPrimitive.content),
                key = hex(s["keyHex"]!!.jsonPrimitive.content),
            )
        assertContentEquals(hex(s["plainHex"]!!.jsonPrimitive.content), plain)
    }

    @Test
    fun secretStreamDecryptsAllDartFramingCases() {
        val s = root["secretstream"]!!.jsonObject
        val key = hex(s["keyHex"]!!.jsonPrimitive.content)
        for (case in listOf("partial", "exact4096", "empty")) {
            val c = s[case]!!.jsonObject
            val cipher = hex(c["cipherHex"]!!.jsonPrimitive.content)
            val plain = crypto.decryptFile(cipher, key)
            assertContentEquals(
                hex(c["plainHex"]!!.jsonPrimitive.content),
                plain,
                "secretstream case '$case' differs from Dart",
            )
            assertEquals(c["cipherLength"]!!.jsonPrimitive.content.toInt(), cipher.size)
        }
    }

    @Test
    fun bip39MatchesDartWordlistAndChecksum() {
        val b = root["bip39"]!!.jsonObject
        val entropy = hex(b["entropyHex"]!!.jsonPrimitive.content)
        assertEquals(b["mnemonic"]!!.jsonPrimitive.content, Bip39.entropyToMnemonic(entropy))
        assertContentEquals(entropy, Bip39.mnemonicToEntropy(b["mnemonic"]!!.jsonPrimitive.content))
        assertTrue(Bip39.isValid(b["mnemonic"]!!.jsonPrimitive.content))
    }

    @Test
    fun sha256MatchesKnownVector() {
        val s = root["sha256"]!!.jsonObject
        assertEquals(
            s["digestHex"]!!.jsonPrimitive.content,
            Sha256.hex(Sha256.hash(s["input"]!!.jsonPrimitive.content.encodeToByteArray())),
        )
    }

    @Test
    fun changeCipherRoundTrips() {
        val master = ByteArray(32) { it.toByte() }
        val plain = """{"name":"item","text":"encrypted row"}""".encodeToByteArray()
        val c = crypto.encryptChange(plain, master)
        assertContentEquals(plain, crypto.decryptChange(c, master))
    }

    @Test
    fun emitsPayloadsForDartVerifier() {
        val s = root["secretstream"]!!.jsonObject
        val key = hex(s["keyHex"]!!.jsonPrimitive.content)
        val plain = ByteArray(10_000) { (it and 0xff).toByte() }
        val encrypted = crypto.encryptFile(plain, key)

        val box = root["secretbox"]!!.jsonObject
        val boxKey = hex(box["keyHex"]!!.jsonPrimitive.content)
        val boxNonce = hex(box["nonceHex"]!!.jsonPrimitive.content)
        val boxPlain = """{"id":"kotlin","text":"hello from Kotlin"}""".encodeToByteArray()
        val boxCipher = createSodiumBackend().secretBoxEasy(boxPlain, boxNonce, boxKey)

        val payload =
            """
            {
              "secretstream": {
                "keyHex": "${s["keyHex"]!!.jsonPrimitive.content}",
                "plainHex": "${bytesToHex(plain)}",
                "cipherBase64": "${Base64.Default.encode(encrypted.cipher)}"
              },
              "secretbox": {
                "keyHex": "${box["keyHex"]!!.jsonPrimitive.content}",
                "nonceHex": "${box["nonceHex"]!!.jsonPrimitive.content}",
                "plainHex": "${bytesToHex(boxPlain)}",
                "cipherBase64": "${Base64.Default.encode(boxCipher)}"
              }
            }
            """
                .trimIndent()

        val out = File("build/crypto_interop/kotlin_crypto_output.json")
        out.parentFile.mkdirs()
        out.writeText(payload)
        assertTrue(out.exists())
    }

    companion object {
        private fun jsonFixture() =
            Json.parseToJsonElement(
                    CryptoInteropTest::class
                        .java
                        .classLoader
                        .getResourceAsStream("crypto_fixtures.json")!!
                        .bufferedReader()
                        .readText()
                )
                .jsonObject
    }
}
