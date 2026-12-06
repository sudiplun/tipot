package com.sudiplun.notes

import com.sudiplun.notes.account.AccountController
import com.sudiplun.notes.auth.JvmDeviceInfo
import com.sudiplun.notes.auth.SecureStorageSessionManager
import com.sudiplun.notes.core.BiometricAuthGuard
import com.sudiplun.notes.core.CachingSecureStorage
import com.sudiplun.notes.core.JvmSecretToolSecureStorage
import com.sudiplun.notes.core.JvmSystemIntegrations
import com.sudiplun.notes.core.PeriodicBackgroundSync
import com.sudiplun.notes.core.SecureStorageDefaults
import com.sudiplun.notes.core.SystemIntegrations
import com.sudiplun.notes.core.UnsupportedBiometricAuth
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

fun createDesktopAppServices(
    scope: CoroutineScope,
    syncConfig: SyncConfig? = null,
    appVersion: String = "",
): AppServices {
    val integrations = JvmSystemIntegrations()
    val secureStorage = CachingSecureStorage(JvmSecretToolSecureStorage())
    val sync =
        syncConfig?.let { config ->
            SyncContainer(
                config = config,
                driverFactory = JvmDriverFactory(),
                secureStorage = secureStorage,
                mediaPaths = {
                    JvmMediaPaths(
                        mediaDir =
                            secureStorage.read(SecureStorageDefaults.MEDIA_DIR)
                                ?: LocalMediaPaths.DEFAULT_MEDIA_DIR
                    )
                },
                fileSystem = JvmFileSystem(),
                archives = JvmBackupArchives(),
                documentsDir = JvmMediaPaths.defaultDocumentsDir().path,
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
                deviceInfo = JvmDeviceInfo(),
                scope = scope,
            )
        }
    sync?.onDeviceRemoved = { account?.signOutNow() }
    lateinit var services: AppServices
    services =
        AppServices(
            secureStorage = secureStorage,
            biometrics = BiometricAuthGuard(UnsupportedBiometricAuth()),
            backgroundSync =
                PeriodicBackgroundSync(
                    scope = scope,
                    intervalMillis = PeriodicBackgroundSync.DEFAULT_INTERVAL_MILLIS,
                    trigger = { services.runBackgroundSync() },
                ),
            integrations =
                SystemIntegrations(
                    urlLauncher = integrations,
                    filePicker = integrations,
                    fileOpener = integrations,
                    microphone = integrations,
                ),
            sync = sync,
            account = account,
            appVersion = appVersion,
            logFile = AppLogFile(System.getProperty("java.io.tmpdir")),
            scope = scope,
        )
    return services
}
