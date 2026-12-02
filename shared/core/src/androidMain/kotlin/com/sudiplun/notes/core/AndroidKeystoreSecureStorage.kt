package com.sudiplun.notes.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Android [SecureStorage] over the Android Keystore.
 *
 * Values are AES-GCM encrypted with a non-exportable Keystore key and stored
 * as `base64(iv):base64(ciphertext)` in SharedPreferences, so the plaintext
 * never touches disk. Key names match the Flutter client.
 */
class AndroidKeystoreSecureStorage(
    context: Context,
    preferencesName: String = "ntsapp_secure",
) : SecureStorage {

    private val preferences =
        context.applicationContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    override suspend fun read(key: String): String? = withContext(Dispatchers.IO) {
        preferences.getString(key, null)?.let { decrypt(it) }
    }

    override suspend fun write(key: String, value: String) = withContext(Dispatchers.IO) {
        preferences.edit().putString(key, encrypt(value)).commit()
        Unit
    }

    override suspend fun delete(key: String) = withContext(Dispatchers.IO) {
        preferences.edit().remove(key).commit()
        Unit
    }

    override suspend fun containsKey(key: String): Boolean = withContext(Dispatchers.IO) {
        preferences.contains(key)
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return "${encode(cipher.iv)}:${encode(ciphertext)}"
    }

    private fun decrypt(stored: String): String? {
        val parts = stored.split(':')
        if (parts.size != 2) return null
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(128, decode(parts[0])))
            String(cipher.doFinal(decode(parts[1])), Charsets.UTF_8)
        }.getOrNull()
    }

    @Synchronized
    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private fun decode(value: String): ByteArray = Base64.decode(value, Base64.DEFAULT)

    private companion object {
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val ALIAS = "ntsapp_secure_storage"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
