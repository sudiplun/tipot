package com.sudiplun.notes

import com.sudiplun.notes.core.BiometricAuthGuard
import com.sudiplun.notes.core.CachingSecureStorage
import com.sudiplun.notes.core.JvmSecretToolSecureStorage
import com.sudiplun.notes.core.JvmSystemIntegrations
import com.sudiplun.notes.core.PeriodicBackgroundSync
import com.sudiplun.notes.core.SystemIntegrations
import com.sudiplun.notes.core.UnsupportedBiometricAuth
import kotlinx.coroutines.CoroutineScope

/**
 * Builds the Linux desktop backends: libsecret storage, the unsupported
 * biometric fallback (matching the Flutter app's Linux skip) and the
 * in-process 15-minute background loop.
 */
fun createDesktopAppServices(scope: CoroutineScope): AppServices {
    val integrations = JvmSystemIntegrations()
    lateinit var services: AppServices
    services = AppServices(
        secureStorage = CachingSecureStorage(JvmSecretToolSecureStorage()),
        biometrics = BiometricAuthGuard(UnsupportedBiometricAuth()),
        backgroundSync = PeriodicBackgroundSync(
            scope = scope,
            intervalMillis = PeriodicBackgroundSync.DEFAULT_INTERVAL_MILLIS,
            trigger = { services.runBackgroundSync() },
        ),
        integrations = SystemIntegrations(
            urlLauncher = integrations,
            filePicker = integrations,
            fileOpener = integrations,
        ),
        scope = scope,
    )
    return services
}
