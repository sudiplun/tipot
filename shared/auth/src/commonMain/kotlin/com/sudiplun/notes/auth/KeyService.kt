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

/** The server `keys` row of one user. */
interface KeyApi {
    suspend fun fetch(userId: String): ServerKeys?
    suspend fun upsert(keys: ServerKeys)
}

/** `keys` table over PostgREST; one row per user id. */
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

/**
 * Port of `generateKeys` / `generatePasswordKeys` and the unlock steps of
 * `page_password_key_input.dart` / `page_access_key_input.dart`.
 *
 * The master key is always 32 random bytes. Only how it is wrapped differs:
 *
 *  - access key: another random 32-byte key, shown once as 24 BIP39 words
 *    (`<userId>_kt = "key"`, no `salt` in the server row);
 *  - password: Argon2id13 of the password with a per-account salt
 *    (`<userId>_kt = "password"`, `salt` in the server row).
 *
 * Either way `<userId>_mk` holds the master key and `<userId>_ak` the unlock
 * key (access key or, for password accounts, the password in Flutter — which
 * this port does not write, since only the simulation prefill used it).
 */
@OptIn(ExperimentalEncodingApi::class)
class KeyService(
    private val crypto: CryptoService,
    private val secureStorage: SecureStorage,
    private val preferences: SyncPreferences,
    private val api: KeyApi,
    /** Argon2id runs off the UI thread, like the Flutter `await` calls. */
    private val cryptoDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {

    suspend fun fetch(userId: String): ServerKeys? = api.fetch(userId)

    /**
     * Generates both keys and publishes them.
     *
     * The returned 24 words are the only copy of the access key: the server
     * row is encrypted with it and it is never sent anywhere.
     */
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

    /** Generates the master key and wraps it with the password-derived key. */
    suspend fun createPasswordKey(userId: String, password: String) {
        val masterKey = crypto.generateKey()
        val salt = crypto.generateSalt()
        // Argon2id13 with the Flutter limits (opsLimit 16, memLimit 256 MiB).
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

    /** True when this device holds the master key for [userId]. */
    suspend fun hasLocalKeys(userId: String): Boolean =
        secureStorage.read(masterKeyKey(userId)) != null

    /** Which unlock key this device stored, if any. */
    suspend fun storedKeyType(userId: String): KeyType? =
        KeyType.fromWire(secureStorage.read(keyTypeKey(userId)))

    /**
     * Unlocks with the password. A wrong password fails the secretbox MAC, so
     * this reports false instead of storing a corrupt key.
     */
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

    /** Unlocks with the 24 words; invalid words fail like a bad key. */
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

    /** Sign-out: drops this device's keys for [userId] (`SyncUtils.signout`). */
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
        /** Secure-storage keys, shared with the Flutter client. */
        fun masterKeyKey(userId: String): String = SupabaseSyncSession.masterKeyKeyFor(userId)

        fun accessKeyKey(userId: String): String = "${userId}_ak"

        fun keyTypeKey(userId: String): String = "${userId}_kt"
    }
}
