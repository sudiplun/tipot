package com.sudiplun.notes.core

/**
 * Linux desktop fallback.
 *
 * The Flutter app skips device authentication on Linux (`Platform.isLinux`),
 * so desktop reports unsupported and the app continues to the normal
 * passphrase/master-key unlock flow.
 */
class UnsupportedBiometricAuth : BiometricAuth {
    override suspend fun isDeviceSupported(): Boolean = false

    override suspend fun authenticate(reason: String): Boolean = false
}
