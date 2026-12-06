package com.sudiplun.notes.crypto

interface SodiumBackend {
    fun randomBytes(size: Int): ByteArray

    fun secretBoxKeygen(): ByteArray

    fun secretBoxEasy(message: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray

    fun secretBoxOpenEasy(cipher: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray

    fun argon2id(
        password: ByteArray,
        salt: ByteArray,
        outLen: Int,
        opsLimit: Long,
        memLimit: Long,
    ): ByteArray

    fun secretStreamKeygen(): ByteArray

    fun secretStreamInitPush(key: ByteArray): SecretStreamPush

    fun secretStreamInitPull(header: ByteArray, key: ByteArray): SecretStreamPull
}

interface SecretStreamPush {
    val header: ByteArray

    fun push(message: ByteArray, tag: Byte): ByteArray
}

interface SecretStreamPull {
    fun pull(cipher: ByteArray): SecretStreamChunk
}

data class SecretStreamChunk(val data: ByteArray, val tag: Byte) {
    override fun equals(other: Any?): Boolean =
        other is SecretStreamChunk && tag == other.tag && data.contentEquals(other.data)

    override fun hashCode(): Int = 31 * data.contentHashCode() + tag
}

expect fun createSodiumBackend(): SodiumBackend

object SodiumConstants {
    const val SECRETBOX_KEY_BYTES = 32
    const val SECRETBOX_NONCE_BYTES = 24
    const val SECRETBOX_MAC_BYTES = 16
    const val PWHASH_SALT_BYTES = 16

    const val SECRETSTREAM_KEY_BYTES = 32
    const val SECRETSTREAM_HEADER_BYTES = 24
    const val SECRETSTREAM_ABYTES = 17
    const val SECRETSTREAM_CHUNK_SIZE = 4096

    const val TAG_MESSAGE: Byte = 0
    const val TAG_FINAL: Byte = 3

    const val ARGON2ID_OPS_LIMIT = 16L
    const val ARGON2ID_MEM_LIMIT = 268_435_456L
    const val ARGON2ID_ALG = 2
}
