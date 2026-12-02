package com.sudiplun.notes.auth

import com.sudiplun.notes.sync.SyncPreferenceKeys
import com.sudiplun.notes.sync.SyncPreferences

/** The screen the account flow needs next; ports `AppTask.checkCloudSync`. */
sealed interface OnboardingStep {
    /** No session: [AccountService.signIn] or [AccountService.signUp]. */
    data object SignedOut : OnboardingStep

    /** Signed in, but no device row yet: [AccountService.registerDevice]. */
    data object RegisterDevice : OnboardingStep

    /** No `keys` row for the user: create one of [OnboardingStep.ChooseKeyType]. */
    data object ChooseKeyType : OnboardingStep

    /** The row has a salt, so it needs the password. */
    data class UnlockPassword(val keys: ServerKeys) : OnboardingStep

    /** The row has no salt, so it needs the 24 words. */
    data class UnlockAccessKey(val keys: ServerKeys) : OnboardingStep

    /** Master key present: sync can run. */
    data object Ready : OnboardingStep
}

/**
 * Port of the password rules in `page_password_key_create.dart`.
 *
 * The Flutter form shows a rule per requirement plus a sequence warning, and
 * rejects the localized example passwords.
 */
data class PasswordCheck(
    val longEnough: Boolean,
    val hasUppercase: Boolean,
    val hasLowercase: Boolean,
    val hasDigit: Boolean,
    val hasSpecial: Boolean,
    /** Three or more consecutive letters or digits (`123`, `abc`, `cba`). */
    val hasSequence: Boolean,
) {
    /** True when every rule is satisfied; the sequence check is separate. */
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

    /** The form's validate: rules plus no sequence plus no example password. */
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

/**
 * The account flow behind the Compose shell: sign-in, device registration and
 * master-key setup, ending with the sync session filled.
 *
 * Ports `AppTask.checkCloudSync` / `registerDevice` / `checkEncryptionKeys`
 * and `SyncUtils.signout`. The `Ready` step is exactly what
 * `SupabaseSyncSession` needs: a signed-in user, the `device_id` preference
 * and the master key in secure storage.
 */
class AccountService(
    private val auth: AuthGateway,
    private val keys: KeyService,
    private val devices: DeviceRegistrar,
    private val preferences: SyncPreferences,
    private val store: LocalAccountStore,
) {

    /** Decides the next screen from the server and secure-storage state. */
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
        // page_signin also creates the device id right after signing in.
        if (outcome is AuthOutcome.Success) devices.deviceId()
        return outcome
    }

    suspend fun registerDevice(deviceTitle: String): RegisterOutcome =
        devices.register(deviceTitle)

    /** Null when signed out; otherwise the 24 words to show once. */
    suspend fun createAccessKey(): AccessKeySetup? {
        auth.ready()
        val userId = auth.userId() ?: return null
        return keys.createAccessKey(userId)
    }

    /** False when signed out or the server write fails. */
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

    /**
     * Port of `SyncUtils.signout`: detach the device, end the session, drop the
     * keys and preferences and wipe the local notes.
     *
     * The Flutter app keeps working offline after a sign-out only through the
     * "simulate onboarding" test mode; a real sign-out wipes the database,
     * because the notes can no longer be decrypted.
     */
    suspend fun signOut(): Boolean {
        val userId = auth.userId()
        val deviceId = preferences.get(SyncPreferenceKeys.DEVICE_ID)
        try {
            if (deviceId != null) devices.remove(deviceId)
            auth.signOut()
        } catch (t: Throwable) {
            // Dart logs and continues: a dead network must not trap the user
            // inside an account they no longer want to use.
        }
        if (userId != null) keys.clear(userId)
        preferences.delete(SyncPreferenceKeys.HAS_VALID_PLAN)
        preferences.delete(SyncPreferenceKeys.DEVICE_REGISTERED)
        preferences.delete(SyncPreferenceKeys.DEVICE_ID)
        preferences.delete(SyncPreferenceKeys.HAS_ENCRYPTION_KEYS)
        preferences.delete(SyncPreferenceKeys.LAST_CHANGES_FETCHED_AT)
        preferences.delete(SyncPreferenceKeys.PUSHED_LOCAL_CONTENT_FOR_SYNC)
        store.deleteAllCategories()
        return true
    }
}
