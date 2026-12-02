package com.sudiplun.notes.core

/**
 * Platform device authentication (biometrics or the device credential),
 * matching `local_auth` in the Flutter app: `biometricOnly = false`, so a
 * PIN/pattern/passcode is accepted when no biometric is enrolled.
 */
interface BiometricAuth {
    /** `LocalAuthentication.isDeviceSupported()`. */
    suspend fun isDeviceSupported(): Boolean

    /**
     * Shows the system prompt.
     *
     * @return true when the user authenticated; false when they cancelled,
     *   failed, or the prompt could not be shown.
     */
    suspend fun authenticate(reason: String): Boolean
}

/**
 * Port of the Flutter app's `checkAuthAndLoad` guard:
 *  - a device without usable authentication never prompts (and therefore must
 *    not block the app, like `Platform.isLinux` in Dart);
 *  - a prompt error is treated as a failed unlock, not a crash.
 */
class BiometricAuthGuard(private val auth: BiometricAuth) {

    suspend fun isSupported(): Boolean =
        runCatching { auth.isDeviceSupported() }.getOrDefault(false)

    /** Returns true only when the device is supported and the prompt succeeds. */
    suspend fun unlock(reason: String): Boolean {
        if (!isSupported()) return false
        return runCatching { auth.authenticate(reason) }.getOrDefault(false)
    }
}
