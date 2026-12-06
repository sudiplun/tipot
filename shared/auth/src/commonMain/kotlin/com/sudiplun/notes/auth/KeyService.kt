package com.sudiplun.notes.auth

import com.sudiplun.notes.core.SecureStorage
import com.sudiplun.notes.crypto.Bip39
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.sync.SupabaseSyncSession
import com.sudiplun.notes.sync.SyncPreferenceKeys
import com.sudiplun.notes.sync.SyncPreferences
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.filter.FilterOperator
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface KeyApi {
    suspend fun fetch(userId: String): ServerKeys?
    suspend fun upsert(keys: ServerKeys)
}

class SupabaseKeyApi(private val supabase: SupabaseClient) : KeyApi {

    override suspend fun fetch(userId: String): ServerKeys? =
        supabase.from(TABLE)
            .select { filter { eq("id", userId) } }
            .decodeSingleOrNull<ServerKeys>()

    override suspend fun upsert(keys: ServerKeys) {
        supabase.from(TABLE).upsert(keys)
    }

    private companion object {
        const val TABLE = "keys"
    }
}

@OptIn(ExperimentalEncodingApi::class)
class KeyService(
    private val crypto: CryptoService,
    private val secureStorage: SecureStorage,
    private val preferences: SyncPreferences,
    private val api: KeyApi,
    private val cryptoDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {

    suspend fun fetch(userId: String): ServerKeys? = api.fetch(userId)

    suspend fun createAccessKey(userId: String): AccessKeySetup {
        val masterKey = crypto.generateKey()
        val accessKey = crypto.generateKey()
        val wrapped = crypto.encryptBytes(plain = masterKey, key = accessKey)
        api.upsert(
            ServerKeys(
                id = userId,
                cipher = encode(wrapped.cipher),
                nonce = encode(wrapped.nonce),
            ),
        )
        store(userId, masterKey, accessKey, KeyType.ACCESS_KEY)
        return AccessKeySetup(Bip39.entropyToMnemonic(accessKey))
    }

    suspend fun createPasswordKey(userId: String, password: String) {
        val masterKey = crypto.generateKey()
        val salt = crypto.generateSalt()
        val passwordKey = withContext(cryptoDispatcher) {
            crypto.deriveKeyFromPassword(password, salt)
        }
        val wrapped = crypto.encryptBytes(plain = masterKey, key = passwordKey)
        api.upsert(
            ServerKeys(
                id = userId,
                cipher = encode(wrapped.cipher),
                nonce = encode(wrapped.nonce),
                salt = encode(salt),
            ),
        )
        store(userId, masterKey, passwordKey, KeyType.PASSWORD)
    }

    suspend fun changePasswordKey(userId: String, password: String): Boolean {
        val encodedMaster = secureStorage.read(masterKeyKey(userId)) ?: return false
        val masterKey = decode(encodedMaster)
        val salt = crypto.generateSalt()
        val passwordKey = withContext(cryptoDispatcher) {
            crypto.deriveKeyFromPassword(password, salt)
        }
        val wrapped = crypto.encryptBytes(plain = masterKey, key = passwordKey)
        api.upsert(
            ServerKeys(
                id = userId,
                cipher = encode(wrapped.cipher),
                nonce = encode(wrapped.nonce),
                salt = encode(salt),
            ),
        )
        store(userId, masterKey, passwordKey, KeyType.PASSWORD)
        return true
    }

    suspend fun currentAccessKeyWords(userId: String): String? {
        val encodedAccess = secureStorage.read(accessKeyKey(userId)) ?: return null
        return runCatching {
            Bip39.entropyToMnemonic(decode(encodedAccess))
        }.getOrNull()
    }

    suspend fun hasLocalKeys(userId: String): Boolean =
        secureStorage.read(masterKeyKey(userId)) != null

    suspend fun storedKeyType(userId: String): KeyType? =
        KeyType.fromWire(secureStorage.read(keyTypeKey(userId)))

    suspend fun unlockWithPassword(
        userId: String,
        password: String,
        keys: ServerKeys,
    ): Boolean {
        val salt = keys.salt?.let { decode(it) } ?: return false
        val passwordKey = withContext(cryptoDispatcher) {
            crypto.deriveKeyFromPassword(password, salt)
        }
        val masterKey = decryptMasterKey(keys, passwordKey) ?: return false
        store(userId, masterKey, passwordKey, KeyType.PASSWORD)
        return true
    }

    suspend fun unlockWithAccessKey(
        userId: String,
        words: String,
        keys: ServerKeys,
    ): Boolean {
        val accessKey = runCatching { Bip39.mnemonicToEntropy(words) }.getOrNull()
            ?: return false
        val masterKey = decryptMasterKey(keys, accessKey) ?: return false
        store(userId, masterKey, accessKey, KeyType.ACCESS_KEY)
        return true
    }

    suspend fun clear(userId: String) {
        secureStorage.delete(masterKeyKey(userId))
        secureStorage.delete(accessKeyKey(userId))
        secureStorage.delete(keyTypeKey(userId))
    }

    private fun decryptMasterKey(keys: ServerKeys, unlockKey: ByteArray): ByteArray? =
        runCatching {
            crypto.decryptBytes(
                cipher = decode(keys.cipher),
                nonce = decode(keys.nonce),
                key = unlockKey,
            )
        }.getOrNull()

    private suspend fun store(
        userId: String,
        masterKey: ByteArray,
        accessKey: ByteArray,
        type: KeyType,
    ) {
        secureStorage.write(masterKeyKey(userId), encode(masterKey))
        secureStorage.write(accessKeyKey(userId), encode(accessKey))
        secureStorage.write(keyTypeKey(userId), type.wireValue)
        preferences.put(SyncPreferenceKeys.HAS_ENCRYPTION_KEYS, "yes")
    }

    private fun encode(bytes: ByteArray): String = Base64.Default.encode(bytes)

    private fun decode(value: String): ByteArray = Base64.Default.decode(value)

    companion object {
        fun masterKeyKey(userId: String): String = SupabaseSyncSession.masterKeyKeyFor(userId)

        fun accessKeyKey(userId: String): String = "${userId}_ak"

        fun keyTypeKey(userId: String): String = "${userId}_kt"
    }
}
