package com.sudiplun.notes

import androidx.compose.runtime.staticCompositionLocalOf
import com.sudiplun.notes.core.BackgroundSync
import com.sudiplun.notes.core.BiometricAuthGuard
import com.sudiplun.notes.core.LocationAccess
import com.sudiplun.notes.core.SecureStorage
import com.sudiplun.notes.core.SecureStorageDefaults
import com.sudiplun.notes.core.SystemIntegrations
import com.sudiplun.notes.account.AccountController
import com.sudiplun.notes.database.SettingStore
import com.sudiplun.notes.sync.BackupService
import com.sudiplun.notes.sync.SyncContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Composition root for the platform services built in Phase 3.
 *
 * Each platform entry point constructs the concrete backends and passes the
 * result to [App]; screens read it from [LocalAppServices].
 *
 * [sync] is the sync container (database, Supabase client, engine) and
 * [account] the sign-in / device-registration / key-setup flow that fills its
 * session. Both are null until the build supplies the Supabase url and key;
 * the app then runs offline-only and [runBackgroundSync] uses
 * [backgroundSyncTask].
 */
class AppServices(
    val secureStorage: SecureStorage,
    val biometrics: BiometricAuthGuard,
    val backgroundSync: BackgroundSync,
    val integrations: SystemIntegrations,
    val sync: SyncContainer? = null,
    val account: AccountController? = null,
    private val scope: CoroutineScope,
    private val backgroundSyncTask: suspend () -> Unit = {},
) {
    /** The location permission flow from `page_location_pick.dart`. */
    val location: LocationAccess get() = LocationAccess(integrations.location)

    /** The local `setting` table (`ModelSetting`) for the settings page. */
    val settings: SettingStore? get() = sync?.settings

    /** Zip backup/restore (`utils/backup_restore.dart`), when configured. */
    val backup: BackupService? get() = sync?.backup

    private var started = false

    /** Arms background sync once; repeated calls from recomposition are safe. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            // A failed start is retried by the next call, mirroring the
            // background-sync re-arm below instead of crashing the shell.
            runCatching { sync?.start() }.onFailure { started = false }
            runCatching { backgroundSync.enable() }.onFailure { started = false }
        }
    }

    /**
     * Entry point used by the platform background trigger: one sync cycle
     * through the container, or the injected task when sync is not configured.
     */
    suspend fun runBackgroundSync() {
        val container = sync
        if (container != null) container.syncOnce() else backgroundSyncTask()
    }

    /**
     * The user's media directory, defaulting to `ntsmedia` like the Flutter
     * client. The sync container must pass this to the platform media paths.
     */
    suspend fun mediaDir(): String =
        secureStorage.read(SecureStorageDefaults.MEDIA_DIR) ?: "ntsmedia"
}

val LocalAppServices = staticCompositionLocalOf<AppServices> {
    error("AppServices was not provided; construct it in the platform entry point.")
}
