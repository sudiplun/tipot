package com.sudiplun.notes.auth

import kotlinx.serialization.Serializable

@Serializable
data class ServerKeys(
    val id: String,
    val cipher: String,
    val nonce: String,
    val salt: String? = null,
)

enum class KeyType(val wireValue: String) {
    PASSWORD("password"),
    ACCESS_KEY("key"),
    ;

    companion object {
        fun fromWire(value: String?): KeyType? =
            entries.firstOrNull { it.wireValue == value }
    }
}

sealed interface AuthOutcome {
    data object Success : AuthOutcome
    data object EmailInUse : AuthOutcome
    data object WeakPassword : AuthOutcome
    data object InvalidCredentials : AuthOutcome
    data object TooManyAttempts : AuthOutcome

    data object ConfirmationRequired : AuthOutcome
    data class Failed(val reason: String) : AuthOutcome
}

sealed interface RegisterOutcome {
    data object Success : RegisterOutcome
    data object DeviceLimitExceeded : RegisterOutcome
    data class Failed(val reason: String) : RegisterOutcome
}

data class AccessKeySetup(val words: String)
