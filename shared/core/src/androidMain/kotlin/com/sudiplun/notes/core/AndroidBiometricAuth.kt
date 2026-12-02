package com.sudiplun.notes.core

import android.app.Activity
import android.app.KeyguardManager
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Android [BiometricAuth] over the framework `BiometricPrompt` (API 28+).
 *
 * Device-credential fallback mirrors `biometricOnly = false` in the Flutter
 * app: API 29+ allows the PIN/pattern/passcode, API 28 shows an explicit
 * cancel button around the biometric prompt. Below API 28 the device is
 * reported as unsupported, so the app falls back to its normal unlock flow.
 */
class AndroidBiometricAuth(
    private val activity: Activity,
    private val cancelText: String = "Cancel",
) : BiometricAuth {

    override suspend fun isDeviceSupported(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val keyguard = activity.getSystemService(KeyguardManager::class.java)
        if (keyguard?.isDeviceSecure != true) return false
        return hasBiometricHardware()
    }

    override suspend fun authenticate(reason: String): Boolean {
        if (!isDeviceSupported()) return false
        return suspendCancellableCoroutine { continuation ->
            val executor = activity.mainExecutor
            val cancellationSignal = CancellationSignal()

            val builder = BiometricPrompt.Builder(activity).setTitle(reason)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setDeviceCredentialAllowed(true)
            } else {
                builder.setNegativeButton(cancelText, executor) { _, _ ->
                    cancellationSignal.cancel()
                }
            }

            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult,
                ) {
                    if (continuation.isActive) continuation.resume(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (continuation.isActive) continuation.resume(false)
                }
            }

            continuation.invokeOnCancellation { cancellationSignal.cancel() }
            builder.build().authenticate(cancellationSignal, executor, callback)
        }
    }

    private fun hasBiometricHardware(): Boolean {
        val manager = activity.packageManager
        if (manager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return manager.hasSystemFeature(PackageManager.FEATURE_FACE) ||
            manager.hasSystemFeature(PackageManager.FEATURE_IRIS)
    }
}
