package com.sudiplun.notes.crypto

import com.goterl.lazysodium.Sodium
import com.goterl.lazysodium.interfaces.SecretStream
import com.sun.jna.NativeLong

class LazysodiumBackend(private val sodium: Sodium) : SodiumBackend {
    override fun randomBytes(size: Int): ByteArray =
        ByteArray(size).also { sodium.randombytes_buf(it, size) }

    override fun secretBoxKeygen(): ByteArray =
        ByteArray(SodiumConstants.SECRETBOX_KEY_BYTES).also { sodium.crypto_secretbox_keygen(it) }

    override fun secretBoxEasy(message: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray {
        val cipher = ByteArray(message.size + SodiumConstants.SECRETBOX_MAC_BYTES)
        val rc = sodium.crypto_secretbox_easy(cipher, message, message.size.toLong(), nonce, key)
        check(rc == 0) { "crypto_secretbox_easy failed: $rc" }
        return cipher
    }

    override fun secretBoxOpenEasy(cipher: ByteArray, nonce: ByteArray, key: ByteArray): ByteArray {
        require(cipher.size >= SodiumConstants.SECRETBOX_MAC_BYTES) { "ciphertext too short" }
        val message = ByteArray(cipher.size - SodiumConstants.SECRETBOX_MAC_BYTES)
        val rc =
            sodium.crypto_secretbox_open_easy(message, cipher, cipher.size.toLong(), nonce, key)
        check(rc == 0) { "crypto_secretbox_open_easy failed" }
        return message
    }

    override fun argon2id(
        password: ByteArray,
        salt: ByteArray,
        outLen: Int,
        opsLimit: Long,
        memLimit: Long,
    ): ByteArray {
        val out = ByteArray(outLen)
        val rc =
            sodium.crypto_pwhash(
                out,
                outLen.toLong(),
                password,
                password.size.toLong(),
                salt,
                opsLimit,
                NativeLong(memLimit),
                SodiumConstants.ARGON2ID_ALG,
            )
        check(rc == 0) { "crypto_pwhash failed: $rc" }
        return out
    }

    override fun secretStreamKeygen(): ByteArray =
        ByteArray(SodiumConstants.SECRETSTREAM_KEY_BYTES).also {
            sodium.crypto_secretstream_xchacha20poly1305_keygen(it)
        }

    override fun secretStreamInitPush(key: ByteArray): SecretStreamPush {
        val state = SecretStream.State()
        val header = ByteArray(SodiumConstants.SECRETSTREAM_HEADER_BYTES)
        val rc = sodium.crypto_secretstream_xchacha20poly1305_init_push(state, header, key)
        check(rc == 0) { "secretstream init_push failed: $rc" }
        return object : SecretStreamPush {
            override val header: ByteArray = header

            override fun push(message: ByteArray, tag: Byte): ByteArray {
                val cipher = ByteArray(message.size + SodiumConstants.SECRETSTREAM_ABYTES)
                val rc2 =
                    sodium.crypto_secretstream_xchacha20poly1305_push(
                        state,
                        cipher,
                        LongArray(1),
                        message,
                        message.size.toLong(),
                        null,
                        0,
                        tag,
                    )
                check(rc2 == 0) { "secretstream push failed: $rc2" }
                return cipher
            }
        }
    }

    override fun secretStreamInitPull(header: ByteArray, key: ByteArray): SecretStreamPull {
        val state = SecretStream.State()
        val rc = sodium.crypto_secretstream_xchacha20poly1305_init_pull(state, header, key)
        check(rc == 0) { "secretstream init_pull failed: $rc" }
        return object : SecretStreamPull {
            override fun pull(cipher: ByteArray): SecretStreamChunk {
                require(cipher.size >= SodiumConstants.SECRETSTREAM_ABYTES) { "chunk too short" }
                val message = ByteArray(cipher.size - SodiumConstants.SECRETSTREAM_ABYTES)
                val tag = ByteArray(1)
                val rc2 =
                    sodium.crypto_secretstream_xchacha20poly1305_pull(
                        state,
                        message,
                        LongArray(1),
                        tag,
                        cipher,
                        cipher.size.toLong(),
                        null,
                        0,
                    )
                check(rc2 == 0) { "secretstream pull failed: $rc2" }
                return SecretStreamChunk(message, tag[0])
            }
        }
    }
}
