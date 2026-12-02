package com.sudiplun.notes.auth

import kotlinx.serialization.Serializable

/**
 * Row of the server `keys` table: the master key encrypted with the user's
 * unlock key (password-derived or random access key), plus the Argon2id salt
 * for password accounts. Column names match the Flutter client.
 */
@Serializable
data class ServerKeys(
    val id: String,
    val cipher: String,
    val nonce: String,
    /** Null for access-key accounts; the Flutter app writes no salt there. */
    val salt: String? = null,
)

/** How the master key is unlocked, stored as `<userId>_kt`. */
enum class KeyType(val wireValue: String) {
    PASSWORD("password"),
    ACCESS_KEY("key"),
    ;

    companion object {
        fun fromWire(value: String?): KeyType? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/** Result of an email/password sign-in or sign-up. */
sealed interface AuthOutcome {
    data object Success : AuthOutcome
    data object EmailInUse : AuthOutcome
    data object WeakPassword : AuthOutcome
    data object InvalidCredentials : AuthOutcome
    data object TooManyAttempts : AuthOutcome

    /** The account was created but no session was returned (confirmation on). */
    data object ConfirmationRequired : AuthOutcome
    data class Failed(val reason: String) : AuthOutcome
}

/** Result of `register_device`. */
sealed interface RegisterOutcome {
    data object Success : RegisterOutcome
    data object DeviceLimitExceeded : RegisterOutcome
    data class Failed(val reason: String) : RegisterOutcome
}

/** The 24 BIP39 words shown once after generating an access key. */
data class AccessKeySetup(val words: String)
