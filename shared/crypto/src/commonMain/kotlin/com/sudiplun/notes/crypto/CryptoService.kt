package com.sudiplun.notes.crypto

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.min

data class SecretBoxResult(
    val cipher: ByteArray,
    val key: ByteArray,
    val nonce: ByteArray,
)

data class FileEncryptionResult(val key: ByteArray, val cipher: ByteArray)

/** Base64 fields stored for a synced row's encrypted payload. */
data class ChangeCipher(
    val cipherText: String,
    val cipherNonce: String,
    val keyCipher: String,
    val keyNonce: String,
)

/**
 * Port of lib/utils/utils_crypto.dart. Produces byte-identical primitives:
 * XSalsa20-Poly1305 secretbox and XChaCha20-Poly1305 secretstream with 4096-byte
 * plaintext chunks and Argon2id13 password derivation.
 */
@OptIn(ExperimentalEncodingApi::class)
class CryptoService(private val sodium: SodiumBackend = createSodiumBackend()) {

    fun generateKey(): ByteArray = sodium.secretBoxKeygen()

    fun generateSecretStreamKey(): ByteArray = sodium.secretStreamKeygen()

    fun generateSalt(): ByteArray = sodium.randomBytes(SodiumConstants.PWHASH_SALT_BYTES)

    fun generateNonce(): ByteArray = sodium.randomBytes(SodiumConstants.SECRETBOX_NONCE_BYTES)

    fun deriveKeyFromPassword(password: String, salt: ByteArray): ByteArray {
        require(salt.size == SodiumConstants.PWHASH_SALT_BYTES) { "salt must be 16 bytes" }
        return sodium.argon2id(
            password = password.encodeToByteArray(),
            salt = salt,
            outLen = SodiumConstants.SECRETBOX_KEY_BYTES,
            opsLimit = SodiumConstants.ARGON2ID_OPS_LIMIT,
            memLimit = SodiumConstants.ARGON2ID_MEM_LIMIT,
        )
    }

    fun encryptBytes(plain: ByteArray, key: ByteArray? = null): SecretBoxResult {
        val k = key ?: generateKey()
        val nonce = generateNonce()
        return SecretBoxResult(
            cipher = sodium.secretBoxEasy(plain, nonce, k),
            key = k,
            nonce = nonce,
        )
    }

    fun decryptBytes(cipher: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray =
        sodium.secretBoxOpenEasy(cipher, nonce, key)

    fun encryptFile(plain: ByteArray, key: ByteArray? = null): FileEncryptionResult {
        val k = key ?: generateSecretStreamKey()
        val push = sodium.secretStreamInitPush(k)
        val chunks = mutableListOf(push.header)
        var offset = 0
        var finalWritten = false
        while (offset < plain.size) {
            val end = min(offset + SodiumConstants.SECRETSTREAM_CHUNK_SIZE, plain.size)
            val chunk = plain.copyOfRange(offset, end)
            val isFinal = chunk.size < SodiumConstants.SECRETSTREAM_CHUNK_SIZE
            val tag = if (isFinal) SodiumConstants.TAG_FINAL else SodiumConstants.TAG_MESSAGE
            chunks += push.push(chunk, tag)
            if (isFinal) finalWritten = true
            offset = end
        }
        // Dart's sink appends an empty final chunk when the input length is an
        // exact multiple of the chunk size (including an empty file).
        if (!finalWritten) {
            chunks += push.push(ByteArray(0), SodiumConstants.TAG_FINAL)
        }
        return FileEncryptionResult(k, concat(chunks))
    }

    fun decryptFile(cipher: ByteArray, key: ByteArray): ByteArray {
        require(cipher.size >= SodiumConstants.SECRETSTREAM_HEADER_BYTES) { "cipher too short" }
        val header = cipher.copyOfRange(0, SodiumConstants.SECRETSTREAM_HEADER_BYTES)
        val pull = sodium.secretStreamInitPull(header, key)
        val out = mutableListOf<ByteArray>()
        var offset = SodiumConstants.SECRETSTREAM_HEADER_BYTES
        var sawFinal = false
        val frame = SodiumConstants.SECRETSTREAM_CHUNK_SIZE + SodiumConstants.SECRETSTREAM_ABYTES
        while (offset < cipher.size) {
            val end = min(offset + frame, cipher.size)
            val chunk = pull.pull(cipher.copyOfRange(offset, end))
            out += chunk.data
            if (chunk.tag == SodiumConstants.TAG_FINAL) sawFinal = true
            offset = end
        }
        require(sawFinal) { "secret stream did not end with a final tag" }
        return concat(out)
    }

    /** Matches getEncryptedBytesMap: a random row key wrapped by the master key. */
    fun encryptChange(plain: ByteArray, masterKey: ByteArray): ChangeCipher {
        val rowKey = generateKey()
        val row = encryptBytes(plain, rowKey)
        val wrapped = encryptBytes(rowKey, masterKey)
        return ChangeCipher(
            cipherText = Base64.Default.encode(row.cipher),
            cipherNonce = Base64.Default.encode(row.nonce),
            keyCipher = Base64.Default.encode(wrapped.cipher),
            keyNonce = Base64.Default.encode(wrapped.nonce),
        )
    }

    fun decryptChange(c: ChangeCipher, masterKey: ByteArray): ByteArray {
        val rowKey = decryptBytes(
            Base64.Default.decode(c.keyCipher),
            Base64.Default.decode(c.keyNonce),
            masterKey,
        )
        return decryptBytes(
            Base64.Default.decode(c.cipherText),
            Base64.Default.decode(c.cipherNonce),
            rowKey,
        )
    }

    private fun concat(parts: List<ByteArray>): ByteArray {
        val total = parts.sumOf { it.size }
        val out = ByteArray(total)
        var pos = 0
        for (p in parts) {
            p.copyInto(out, pos)
            pos += p.size
        }
        return out
    }
}
