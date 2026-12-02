package com.sudiplun.notes

import androidx.activity.ComponentActivity
import com.sudiplun.notes.core.AndroidBackgroundSync
import com.sudiplun.notes.core.AndroidBiometricAuth
import com.sudiplun.notes.core.AndroidKeystoreSecureStorage
import com.sudiplun.notes.core.AndroidSystemIntegrations
import com.sudiplun.notes.core.BackgroundSyncTrigger
import com.sudiplun.notes.core.BiometricAuthGuard
import com.sudiplun.notes.core.CachingSecureStorage
import com.sudiplun.notes.core.SystemIntegrations
import kotlinx.coroutines.CoroutineScope

/**
 * Last-created services, so the WorkManager worker can reach the background
 * sync entry point after the activity is gone. A process restart starts with
 * null and the worker succeeds without work, as [BackgroundSyncTrigger]
 * documents.
 */
object AppServicesHolder {
    @Volatile
    var current: AppServices? = null
}

/**
 * Builds the Android backends. Call from `MainActivity.onCreate` after
 * `super.onCreate`, because [AndroidSystemIntegrations] registers its activity
 * result launchers in its constructor.
 */
fun createAndroidAppServices(
    activity: ComponentActivity,
    scope: CoroutineScope,
): AppServices {
    val integrations = AndroidSystemIntegrations(activity)
    val services = AppServices(
        secureStorage = CachingSecureStorage(AndroidKeystoreSecureStorage(activity)),
        biometrics = BiometricAuthGuard(AndroidBiometricAuth(activity)),
        backgroundSync = AndroidBackgroundSync(activity),
        integrations = SystemIntegrations(
            share = integrations,
            urlLauncher = integrations,
            filePicker = integrations,
            mediaPicker = integrations,
            contacts = integrations,
            location = integrations,
            fileOpener = integrations,
        ),
        scope = scope,
    )
    AppServicesHolder.current = services
    BackgroundSyncTrigger.handler = { AppServicesHolder.current?.runBackgroundSync() }
    return services
}
