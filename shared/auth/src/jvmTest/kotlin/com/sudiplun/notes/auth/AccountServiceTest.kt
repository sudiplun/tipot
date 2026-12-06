package com.sudiplun.notes.auth

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.sudiplun.notes.core.SecureStorage
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.database.NoteSafeDatabase
import com.sudiplun.notes.sync.SyncPreferenceKeys
import com.sudiplun.notes.sync.SyncPreferences
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountServiceTest {
    private lateinit var driver: JdbcSqliteDriver
    private lateinit var database: NoteSafeDatabase
    private lateinit var storage: FakeSecureStorage
    private lateinit var preferences: FakePreferences
    private lateinit var auth: FakeAuthGateway
    private lateinit var keyApi: FakeKeyApi
    private lateinit var deviceApi: FakeDeviceApi
    private lateinit var keys: KeyService
    private lateinit var devices: DeviceRegistrar
    private lateinit var account: AccountService

    @BeforeTest
    fun setUp() {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        NoteSafeDatabase.Schema.create(driver)
        database = NoteSafeDatabase(driver)
        storage = FakeSecureStorage()
        preferences = FakePreferences()
        auth = FakeAuthGateway()
        keyApi = FakeKeyApi()
        deviceApi = FakeDeviceApi()
        val store = LocalAccountStore(database)
        keys = KeyService(CryptoService(), storage, preferences, keyApi)
        devices = DeviceRegistrar(auth, deviceApi, preferences, store)
        account = AccountService(auth, keys, devices, preferences, store)
    }

    @AfterTest
    fun tearDown() {
        driver.close()
    }

    private suspend fun signedIn() {
        auth.userId = USER_ID
        auth.email = "$USER_ID@notesafe.app"
    }

    @Test
    fun withoutASessionTheFlowStartsAtSignIn() = runTest {
        assertEquals(OnboardingStep.SignedOut, account.step())
    }

    @Test
    fun aNewDeviceIsRegisteredBeforeTheKeys() = runTest {
        signedIn()
        assertEquals(OnboardingStep.RegisterDevice, account.step())
    }

    @Test
    fun withoutAServerRowTheFlowOffersBothKeyTypes() = runTest {
        signedIn()
        preferences.put(SyncPreferenceKeys.DEVICE_REGISTERED, USER_ID)

        assertEquals(OnboardingStep.ChooseKeyType, account.step())
    }

    @Test
    fun aRowWithASaltNeedsThePassword() = runTest {
        signedIn()
        preferences.put(SyncPreferenceKeys.DEVICE_REGISTERED, USER_ID)
        keyApi.row = ServerKeys(USER_ID, "cipher", "nonce", "salt")

        val step = assertNotNull(account.step() as? OnboardingStep.UnlockPassword)
        assertEquals("salt", step.keys.salt)
    }

    @Test
    fun aRowWithoutASaltNeedsTheWords() = runTest {
        signedIn()
        preferences.put(SyncPreferenceKeys.DEVICE_REGISTERED, USER_ID)
        keyApi.row = ServerKeys(USER_ID, "cipher", "nonce")

        val step = assertNotNull(account.step() as? OnboardingStep.UnlockAccessKey)
        assertNull(step.keys.salt)
    }

    @Test
    fun theFlowIsReadyOnceTheMasterKeyIsLocal() = runTest {
        signedIn()
        preferences.put(SyncPreferenceKeys.DEVICE_REGISTERED, USER_ID)
        storage.values[KeyService.masterKeyKey(USER_ID)] = "bWFzdGVy"

        assertEquals(OnboardingStep.Ready, account.step())
    }

    @Test
    fun registeringStoresTheDeviceAndAdoptsOfflineCategories() = runTest {
        signedIn()
        insertCategory("local-category")

        val outcome = account.registerDevice("Linux ims")

        assertEquals(RegisterOutcome.Success, outcome)
        assertEquals(listOf("Linux ims"), deviceApi.registered.map { it.second })
        assertEquals(USER_ID, preferences.get(SyncPreferenceKeys.DEVICE_REGISTERED))
        assertNotNull(preferences.get(SyncPreferenceKeys.DEVICE_ID))
        assertEquals(1, database.notesQueries.selectAllProfiles().executeAsList().size)
        assertEquals(
            USER_ID,
            database.notesQueries.selectCategoryById("local-category").executeAsOne().profile_id,
        )
    }

    @Test
    fun aDeviceLimitLeavesTheDeviceUnregistered() = runTest {
        signedIn()
        deviceApi.failure = DeviceLimitExceededException("Device limit exceeded.")

        val outcome = account.registerDevice("Linux ims")

        assertEquals(RegisterOutcome.DeviceLimitExceeded, outcome)
        assertNull(preferences.get(SyncPreferenceKeys.DEVICE_REGISTERED))
    }

    @Test
    fun theAccessKeyRoundTripRestoresTheSameMasterKey() {
        runTest {
            signedIn()
            val setup = assertNotNull(account.createAccessKey())
            assertEquals(24, setup.words.split(" ").size)
            val stored = assertNotNull(storage.read(KeyService.masterKeyKey(USER_ID)))
            assertEquals(KeyType.ACCESS_KEY.wireValue, storage.read(KeyService.keyTypeKey(USER_ID)))
            assertEquals("yes", preferences.get(SyncPreferenceKeys.HAS_ENCRYPTION_KEYS))

            keys.clear(USER_ID)
            assertFalse(keys.hasLocalKeys(USER_ID))

            assertTrue(account.unlockWithAccessKey(setup.words, keyApi.row!!))
            assertEquals(stored, storage.read(KeyService.masterKeyKey(USER_ID)))
            assertEquals(KeyType.ACCESS_KEY, keys.storedKeyType(USER_ID))
        }
    }

    @Test
    fun invalidWordsDoNotUnlock() {
        runTest {
            signedIn()
            account.createAccessKey()
            keys.clear(USER_ID)

            assertFalse(account.unlockWithAccessKey("one two three", keyApi.row!!))
            assertFalse(keys.hasLocalKeys(USER_ID))
        }
    }

    @Test
    fun thePasswordRoundTripRejectsTheWrongPassword() {
        runTest {
            signedIn()
            assertTrue(account.createPasswordKey(PASSWORD))
            val stored = assertNotNull(storage.read(KeyService.masterKeyKey(USER_ID)))
            assertEquals(KeyType.PASSWORD.wireValue, storage.read(KeyService.keyTypeKey(USER_ID)))
            assertNotNull(keyApi.row?.salt)

            keys.clear(USER_ID)
            assertFalse(account.unlockWithPassword("$PASSWORD-typo", keyApi.row!!))
            assertFalse(keys.hasLocalKeys(USER_ID))

            assertTrue(account.unlockWithPassword(PASSWORD, keyApi.row!!))
            assertEquals(stored, storage.read(KeyService.masterKeyKey(USER_ID)))
        }
    }

    @Test
    fun signingOutClearsTheDeviceTheKeysAndTheNotes() {
        runTest {
            signedIn()
            account.registerDevice("Linux ims")
            account.createAccessKey()
            insertCategory("local-category")

            assertTrue(account.signOut())

            assertEquals(listOf(deviceApi.deviceId), deviceApi.removed)
            assertTrue(auth.signedOut)
            assertNull(preferences.get(SyncPreferenceKeys.DEVICE_REGISTERED))
            assertNull(preferences.get(SyncPreferenceKeys.DEVICE_ID))
            assertNull(preferences.get(SyncPreferenceKeys.HAS_VALID_PLAN))
            assertNull(storage.read(KeyService.masterKeyKey(USER_ID)))
            assertNull(storage.read(KeyService.accessKeyKey(USER_ID)))
            assertEquals(0, database.notesQueries.selectAllCategories().executeAsList().size)
            assertEquals(OnboardingStep.SignedOut, account.step())
        }
    }

    @Test
    fun thePasswordRulesMatchTheFlutterForm() {
        assertTrue(PasswordRules.check("Str0ng!Passw").satisfiesRules)
        assertFalse(PasswordRules.check("Str0ng!Passw").hasSequence)

        assertFalse(PasswordRules.check("short1!A").longEnough)
        assertFalse(PasswordRules.check("nouppercase1!").hasUppercase)
        assertFalse(PasswordRules.check("NOLOWERCASE1!").hasLowercase)
        assertFalse(PasswordRules.check("NoDigits!here").hasDigit)
        assertFalse(PasswordRules.check("NoSpecials1234").hasSpecial)

        assertTrue(PasswordRules.check("Abcd1!Abcd1!").hasSequence)
        assertTrue(PasswordRules.check("Dcba1!Abcd1!").hasSequence)
        assertTrue(PasswordRules.check("Abc1!Xyz123456").hasSequence)
        assertFalse(PasswordRules.check("Ab1d2!Xzq4a5").hasSequence)

        assertFalse(
            PasswordRules.isAcceptable(
                "Str0ng!Passw",
                examples = listOf("Str0ng!Passw"),
            ),
        )
        assertTrue(PasswordRules.isAcceptable("Str0ng!Passw"))
    }

    private fun insertCategory(id: String) {
        database.notesQueries.insertCategory(
            id = id,
            profile_id = null,
            title = id,
            color = "#6C5CE7",
            position = 0,
            archived_at = 0,
            at = 1_000,
            state = null,
            updated_at = 1_000,
            thumbnail = null,
        )
    }

    private companion object {
        const val USER_ID = "user-1"
        const val PASSWORD = "Str0ng!Passw"
    }
}

private class FakeSecureStorage : SecureStorage {
    val values = mutableMapOf<String, String>()

    override suspend fun read(key: String): String? = values[key]

    override suspend fun write(key: String, value: String) {
        values[key] = value
    }

    override suspend fun delete(key: String) {
        values.remove(key)
    }

    override suspend fun containsKey(key: String): Boolean = values.containsKey(key)
}

private class FakePreferences : SyncPreferences {
    val values = mutableMapOf<String, String>()

    override suspend fun get(key: String): String? = values[key]

    override suspend fun put(key: String, value: String) {
        values[key] = value
    }

    override suspend fun delete(key: String) {
        values.remove(key)
    }
}

private class FakeAuthGateway : AuthGateway {
    var userId: String? = null
    var email: String? = null
    var signedOut = false

    override suspend fun ready() = Unit

    override suspend fun userId(): String? = userId

    override suspend fun email(): String? = email

    override suspend fun signIn(email: String, password: String): AuthOutcome =
        AuthOutcome.Success

    override suspend fun signUp(email: String, password: String): AuthOutcome =
        AuthOutcome.Success

    override suspend fun verifyOtp(email: String, token: String, purpose: OtpPurpose): AuthOutcome =
        AuthOutcome.Success

    override suspend fun resendSignUpOtp(email: String): AuthOutcome =
        AuthOutcome.Success

    override suspend fun sendPasswordResetOtp(email: String): AuthOutcome =
        AuthOutcome.Success

    override suspend fun updatePassword(newPassword: String): AuthOutcome =
        AuthOutcome.Success

    override suspend fun signOut() {
        signedOut = true
        userId = null
        email = null
    }
}

private class FakeKeyApi : KeyApi {
    var row: ServerKeys? = null

    override suspend fun fetch(userId: String): ServerKeys? = row?.takeIf { it.id == userId }

    override suspend fun upsert(keys: ServerKeys) {
        row = keys
    }
}

private class FakeDeviceApi : DeviceApi {
    var failure: Throwable? = null
    var deviceId: String? = null
    val registered = mutableListOf<Pair<String, String>>()
    val removed = mutableListOf<String>()
    val disabled = mutableListOf<String>()
    var devices = listOf<RegisteredDevice>()

    override suspend fun register(deviceId: String, title: String) {
        failure?.let { throw it }
        this.deviceId = deviceId
        registered += deviceId to title
    }

    override suspend fun remove(deviceId: String) {
        removed += deviceId
    }

    override suspend fun disable(deviceId: String) {
        disabled += deviceId
    }

    override suspend fun listDevices(): List<RegisteredDevice> = devices
}
