package com.sudiplun.notes.core

interface BiometricAuth {
    suspend fun isDeviceSupported(): Boolean

    suspend fun authenticate(reason: String): Boolean
}

class BiometricAuthGuard(private val auth: BiometricAuth) {

    suspend fun isSupported(): Boolean =
        runCatching { auth.isDeviceSupported() }.getOrDefault(false)

    suspend fun unlock(reason: String): Boolean {
        if (!isSupported()) return false
        return runCatching { auth.authenticate(reason) }.getOrDefault(false)
    }
}
