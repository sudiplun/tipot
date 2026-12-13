package com.sudiplun.notes

import androidx.activity.ComponentActivity
import com.sudiplun.notes.account.AccountController
import com.sudiplun.notes.auth.AndroidDeviceInfo
import com.sudiplun.notes.auth.SecureStorageSessionManager
import com.sudiplun.notes.core.AndroidBackgroundSync
import com.sudiplun.notes.core.AndroidBiometricAuth
import com.sudiplun.notes.core.AndroidKeystoreSecureStorage
import com.sudiplun.notes.core.AndroidNetworkMonitor
import com.sudiplun.notes.core.AndroidSystemIntegrations
import com.sudiplun.notes.core.BackgroundSyncTrigger
import com.sudiplun.notes.core.BiometricAuthGuard
import com.sudiplun.notes.core.CachingSecureStorage
import com.sudiplun.notes.core.SecureStorageDefaults
import com.sudiplun.notes.core.SystemIntegrations
import com.sudiplun.notes.database.AndroidDriverFactory
import com.sudiplun.notes.sync.AndroidBackupArchives
import com.sudiplun.notes.sync.AndroidFileSystem
import com.sudiplun.notes.sync.AndroidMediaPaths
import com.sudiplun.notes.sync.LocalMediaPaths
import com.sudiplun.notes.sync.SyncConfig
import com.sudiplun.notes.sync.SyncContainer
import com.sudiplun.notes.sync.createNoteSafeSupabaseClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

object AppServicesHolder {
    @Volatile var current: AppServices? = null
}

fun createAndroidAppServices(
    activity: ComponentActivity,
    scope: CoroutineScope,
    appVersion: String,
    syncConfig: SyncConfig? = null,
): AppServices {
    val integrations = AndroidSystemIntegrations(activity)
    val secureStorage = CachingSecureStorage(AndroidKeystoreSecureStorage(activity))
    val sync =
        syncConfig?.let { config ->
            SyncContainer(
                config = config,
                driverFactory = AndroidDriverFactory(activity),
                secureStorage = secureStorage,
                mediaPaths = {
                    AndroidMediaPaths(
                        activity,
                        mediaDir =
                            secureStorage.read(SecureStorageDefaults.MEDIA_DIR)
                                ?: LocalMediaPaths.DEFAULT_MEDIA_DIR,
                    )
                },
                fileSystem = AndroidFileSystem(),
                archives = AndroidBackupArchives(),
                documentsDir = activity.filesDir.absolutePath,
                scope = scope,
                queryDispatcher = Dispatchers.IO,
                createClient = {
                    createNoteSafeSupabaseClient(it, SecureStorageSessionManager(secureStorage))
                },
            )
        }
    val account =
        sync?.let {
            AccountController(
                container = it,
                secureStorage = secureStorage,
                deviceInfo = AndroidDeviceInfo(),
                scope = scope,
            )
        }
    sync?.onDeviceRemoved = { account?.signOutNow() }
    val services =
        AppServices(
            secureStorage = secureStorage,
            biometrics = BiometricAuthGuard(AndroidBiometricAuth(activity)),
            backgroundSync = AndroidBackgroundSync(activity),
            integrations =
                SystemIntegrations(
                    share = integrations,
                    urlLauncher = integrations,
                    filePicker = integrations,
                    mediaPicker = integrations,
                    contacts = integrations,
                    location = integrations,
                    fileOpener = integrations,
                    microphone = integrations,
                ),
            network = AndroidNetworkMonitor(activity),
            sync = sync,
            account = account,
            appVersion = appVersion,
            isAndroid = true,
            logFile = AppLogFile(activity.cacheDir.absolutePath),
            scope = scope,
        )
    AppServicesHolder.current = services
    BackgroundSyncTrigger.handler = { AppServicesHolder.current?.runBackgroundSync() }
    return services
}
