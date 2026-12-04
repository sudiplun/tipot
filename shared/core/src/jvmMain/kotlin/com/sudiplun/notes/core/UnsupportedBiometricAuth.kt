package com.sudiplun.notes.core

class UnsupportedBiometricAuth : BiometricAuth {
    override suspend fun isDeviceSupported(): Boolean = false

    override suspend fun authenticate(reason: String): Boolean = false
}
