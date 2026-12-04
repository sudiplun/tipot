package com.sudiplun.notes

import androidx.activity.ComponentActivity
import com.sudiplun.notes.core.AndroidBackgroundSync
import com.sudiplun.notes.core.AndroidBiometricAuth
import com.sudiplun.notes.core.AndroidKeystoreSecureStorage
import com.sudiplun.notes.core.AndroidSystemIntegrations
import com.sudiplun.notes.core.BackgroundSyncTrigger
import com.sudiplun.notes.core.BiometricAuthGuard
import com.sudiplun.notes.core.CachingSecureStorage
import com.sudiplun.notes.core.SecureStorageDefaults
import com.sudiplun.notes.core.SystemIntegrations
import com.sudiplun.notes.account.AccountController
import com.sudiplun.notes.auth.AndroidDeviceInfo
import com.sudiplun.notes.auth.SecureStorageSessionManager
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
 *
 * [syncConfig] comes from the build's Supabase keys; without it the app runs
 * offline-only and background sync stays a no-op.
 */
fun createAndroidAppServices(
    activity: ComponentActivity,
    scope: CoroutineScope,
    syncConfig: SyncConfig? = null,
): AppServices {
    val integrations = AndroidSystemIntegrations(activity)
    val secureStorage = CachingSecureStorage(AndroidKeystoreSecureStorage(activity))
    val sync = syncConfig?.let { config ->
        SyncContainer(
            config = config,
            driverFactory = AndroidDriverFactory(activity),
            secureStorage = secureStorage,
            // Flutter reads `media_dir` from secure storage on first use.
            mediaPaths = {
                AndroidMediaPaths(
                    activity,
                    mediaDir = secureStorage.read(SecureStorageDefaults.MEDIA_DIR)
                        ?: LocalMediaPaths.DEFAULT_MEDIA_DIR,
                )
            },
            fileSystem = AndroidFileSystem(),
            archives = AndroidBackupArchives(),
            // Flutter's `getApplicationDocumentsDirectory` is filesDir here.
            documentsDir = activity.filesDir.absolutePath,
            scope = scope,
            // SQLite queries for the home Flows run off the main thread.
            queryDispatcher = Dispatchers.IO,
            // Keep the auth session in secure storage, not in plain settings.
            createClient = {
                createNoteSafeSupabaseClient(it, SecureStorageSessionManager(secureStorage))
            },
        )
    }
    val account = sync?.let {
        AccountController(
            container = it,
            secureStorage = secureStorage,
            deviceInfo = AndroidDeviceInfo(),
            scope = scope,
        )
    }
    sync?.onDeviceRemoved = { account?.signOutNow() }
    val services = AppServices(
        secureStorage = secureStorage,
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
            microphone = integrations,
        ),
        sync = sync,
        account = account,
        scope = scope,
    )
    AppServicesHolder.current = services
    BackgroundSyncTrigger.handler = { AppServicesHolder.current?.runBackgroundSync() }
    return services
}
