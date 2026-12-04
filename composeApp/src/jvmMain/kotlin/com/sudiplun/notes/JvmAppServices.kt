package com.sudiplun.notes

import com.sudiplun.notes.core.BiometricAuthGuard
import com.sudiplun.notes.core.CachingSecureStorage
import com.sudiplun.notes.core.JvmSecretToolSecureStorage
import com.sudiplun.notes.core.JvmSystemIntegrations
import com.sudiplun.notes.core.PeriodicBackgroundSync
import com.sudiplun.notes.core.SecureStorageDefaults
import com.sudiplun.notes.core.SystemIntegrations
import com.sudiplun.notes.core.UnsupportedBiometricAuth
import com.sudiplun.notes.account.AccountController
import com.sudiplun.notes.auth.JvmDeviceInfo
import com.sudiplun.notes.auth.SecureStorageSessionManager
import com.sudiplun.notes.database.JvmDriverFactory
import com.sudiplun.notes.sync.JvmBackupArchives
import com.sudiplun.notes.sync.JvmFileSystem
import com.sudiplun.notes.sync.JvmMediaPaths
import com.sudiplun.notes.sync.LocalMediaPaths
import com.sudiplun.notes.sync.SyncConfig
import com.sudiplun.notes.sync.SyncContainer
import com.sudiplun.notes.sync.createNoteSafeSupabaseClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/**
 * Builds the Linux desktop backends: libsecret storage, the unsupported
 * biometric fallback (matching the Flutter app's Linux skip) and the
 * in-process 15-minute background loop.
 *
 * [syncConfig] comes from the environment or the repo-root `.env`; without it
 * the app runs offline-only and background sync stays a no-op.
 */
fun createDesktopAppServices(
    scope: CoroutineScope,
    syncConfig: SyncConfig? = null,
): AppServices {
    val integrations = JvmSystemIntegrations()
    val secureStorage = CachingSecureStorage(JvmSecretToolSecureStorage())
    val sync = syncConfig?.let { config ->
        SyncContainer(
            config = config,
            driverFactory = JvmDriverFactory(),
            secureStorage = secureStorage,
            // Flutter reads `media_dir` from secure storage on first use.
            mediaPaths = {
                JvmMediaPaths(
                    mediaDir = secureStorage.read(SecureStorageDefaults.MEDIA_DIR)
                        ?: LocalMediaPaths.DEFAULT_MEDIA_DIR,
                )
            },
            fileSystem = JvmFileSystem(),
            archives = JvmBackupArchives(),
            // `getApplicationDocumentsDirectory` on the desktop.
            documentsDir = JvmMediaPaths.defaultDocumentsDir().path,
            scope = scope,
            // SQLite queries for the home Flows run off the UI thread.
            queryDispatcher = Dispatchers.IO,
            // Keep the auth session in secure storage, not in java preferences.
            createClient = {
                createNoteSafeSupabaseClient(it, SecureStorageSessionManager(secureStorage))
            },
        )
    }
    val account = sync?.let {
        AccountController(
            container = it,
            secureStorage = secureStorage,
            deviceInfo = JvmDeviceInfo(),
            scope = scope,
        )
    }
    sync?.onDeviceRemoved = { account?.signOutNow() }
    lateinit var services: AppServices
    services = AppServices(
        secureStorage = secureStorage,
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
            microphone = integrations,
        ),
        sync = sync,
        account = account,
        scope = scope,
    )
    return services
}
