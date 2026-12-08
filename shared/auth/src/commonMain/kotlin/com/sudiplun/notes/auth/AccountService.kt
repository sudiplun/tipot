package com.sudiplun.notes.auth

import com.sudiplun.notes.sync.SyncPreferenceKeys
import com.sudiplun.notes.sync.SyncPreferences

sealed interface OnboardingStep {
    data object SignedOut : OnboardingStep

    data object RegisterDevice : OnboardingStep

    data object ChooseKeyType : OnboardingStep

    data class UnlockPassword(val keys: ServerKeys) : OnboardingStep

    data class UnlockAccessKey(val keys: ServerKeys) : OnboardingStep

    data object Ready : OnboardingStep
}

data class PasswordCheck(
    val longEnough: Boolean,
    val hasUppercase: Boolean,
    val hasLowercase: Boolean,
    val hasDigit: Boolean,
    val hasSpecial: Boolean,
    val hasSequence: Boolean,
) {
    val satisfiesRules: Boolean
        get() = longEnough && hasUppercase && hasLowercase && hasDigit && hasSpecial
}

object PasswordRules {
    private val special = Regex("""[!@#$%^&*(),.?":{}|<>]""")

    fun check(password: String): PasswordCheck {
        val withoutSpaces = password.replace(" ", "")
        return PasswordCheck(
            longEnough = withoutSpaces.length >= 10,
            hasUppercase = password.any { it.isUpperCase() },
            hasLowercase = password.any { it.isLowerCase() },
            hasDigit = password.any { it.isDigit() },
            hasSpecial = special.containsMatchIn(password),
            hasSequence = hasSequence(password),
        )
    }

    fun isAcceptable(password: String, examples: List<String> = emptyList()): Boolean {
        val check = check(password)
        return check.satisfiesRules && !check.hasSequence && password !in examples
    }

    private fun hasSequence(input: String): Boolean {
        for (i in 0..input.length - 3) {
            val a = input[i]
            val b = input[i + 1]
            val c = input[i + 2]
            if (a.isDigit() && b.isDigit() && c.isDigit()) {
                val step = b - a
                if (step == 1 || step == -1) {
                    if (c - b == step) return true
                }
            }
            if (a.isLetter() && b.isLetter() && c.isLetter()) {
                val first = a.lowercaseChar().code
                val second = b.lowercaseChar().code
                val third = c.lowercaseChar().code
                val step = second - first
                if (step == 1 || step == -1) {
                    if (third - second == step) return true
                }
            }
        }
        return false
    }
}

class AccountService(
    private val auth: AuthGateway,
    private val keys: KeyService,
    private val devices: DeviceRegistrar,
    private val preferences: SyncPreferences,
    private val store: LocalAccountStore,
    private val statusApi: AccountStatusApi? = null,
) {
    suspend fun step(): OnboardingStep {
        auth.ready()
        val userId = auth.userId() ?: return OnboardingStep.SignedOut
        if (preferences.get(SyncPreferenceKeys.DEVICE_REGISTERED) != userId) {
            return OnboardingStep.RegisterDevice
        }
        if (keys.hasLocalKeys(userId)) return OnboardingStep.Ready
        val row = keys.fetch(userId) ?: return OnboardingStep.ChooseKeyType
        return if (row.salt.isNullOrEmpty()) {
            OnboardingStep.UnlockAccessKey(row)
        } else {
            OnboardingStep.UnlockPassword(row)
        }
    }

    suspend fun signIn(email: String, password: String): AuthOutcome =
        auth.signIn(email.trim(), password)

    suspend fun signUp(email: String, password: String): AuthOutcome {
        val outcome = auth.signUp(email.trim(), password)
        if (outcome is AuthOutcome.Success) devices.deviceId()
        return outcome
    }

    suspend fun registerDevice(deviceTitle: String): RegisterOutcome = devices.register(deviceTitle)

    suspend fun createAccessKey(): AccessKeySetup? {
        auth.ready()
        val userId = auth.userId() ?: return null
        return keys.createAccessKey(userId)
    }

    suspend fun createPasswordKey(password: String): Boolean {
        auth.ready()
        val userId = auth.userId() ?: return false
        return runCatching { keys.createPasswordKey(userId, password) }.isSuccess
    }

    suspend fun unlockWithPassword(password: String, row: ServerKeys): Boolean {
        val userId = auth.userId() ?: return false
        return keys.unlockWithPassword(userId, password, row)
    }

    suspend fun unlockWithAccessKey(words: String, row: ServerKeys): Boolean {
        val userId = auth.userId() ?: return false
        return keys.unlockWithAccessKey(userId, words, row)
    }

    suspend fun verifyOtp(email: String, token: String, purpose: OtpPurpose): AuthOutcome {
        val outcome = auth.verifyOtp(email.trim(), token.trim(), purpose)
        if (outcome is AuthOutcome.Success && purpose == OtpPurpose.SIGN_UP) {
            devices.deviceId()
        }
        return outcome
    }

    suspend fun resendSignUpOtp(email: String): AuthOutcome = auth.resendSignUpOtp(email.trim())

    suspend fun sendPasswordResetOtp(email: String): AuthOutcome =
        auth.sendPasswordResetOtp(email.trim())

    suspend fun updateAccountPassword(newPassword: String): AuthOutcome =
        auth.updatePassword(newPassword)

    suspend fun signedInEmail(): String? {
        auth.ready()
        return auth.email()
    }

    suspend fun listDevices(): List<RegisteredDevice> = devices.listDevices()

    suspend fun disableDevice(deviceId: String) {
        devices.disable(deviceId)
    }

    suspend fun currentDeviceId(): String? = devices.currentDeviceId()

    suspend fun planStatus(): PlanStatus? {
        auth.ready()
        val userId = auth.userId() ?: return null
        val keyType = keys.storedKeyType(userId)
        val api = statusApi ?: return PlanStatus(0L, 0L, null, false, false, keyType)
        val used = api.fetchStorageBytes(userId)
        val plan = api.fetchLatestPlan(userId)
        val status = AccountStatusHelper.buildPlanStatus(used, plan, keyType)
        preferences.put(SyncPreferenceKeys.HAS_VALID_PLAN, if (status.planExpired) "no" else "yes")
        return status
    }

    suspend fun currentAccessKeyWords(): String? {
        auth.ready()
        val userId = auth.userId() ?: return null
        return keys.currentAccessKeyWords(userId)
    }

    suspend fun changePasswordKey(password: String): Boolean {
        auth.ready()
        val userId = auth.userId() ?: return false
        return runCatching { keys.changePasswordKey(userId, password) }.getOrDefault(false)
    }

    suspend fun signOut(): Boolean {
        val userId = auth.userId()
        val deviceId = preferences.get(SyncPreferenceKeys.DEVICE_ID)
        try {
            if (deviceId != null) devices.remove(deviceId)
            auth.signOut()
        } catch (t: Throwable) {}
        if (userId != null) keys.clear(userId)
        preferences.delete(SyncPreferenceKeys.HAS_VALID_PLAN)
        preferences.delete(SyncPreferenceKeys.DEVICE_REGISTERED)
        preferences.delete(SyncPreferenceKeys.DEVICE_ID)
        preferences.delete(SyncPreferenceKeys.HAS_ENCRYPTION_KEYS)
        preferences.delete(SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT)
        preferences.delete(SyncPreferenceKeys.PUSHED_LOCAL_CONTENT_FOR_SYNC)
        store.deleteAllCategories()
        store.deleteAllChanges()
        return true
    }
}
