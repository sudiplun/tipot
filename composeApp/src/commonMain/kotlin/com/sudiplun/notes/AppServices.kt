package com.sudiplun.notes

import androidx.compose.runtime.staticCompositionLocalOf
import com.sudiplun.notes.core.BackgroundSync
import com.sudiplun.notes.core.BiometricAuthGuard
import com.sudiplun.notes.core.LocationAccess
import com.sudiplun.notes.core.SecureStorage
import com.sudiplun.notes.core.SecureStorageDefaults
import com.sudiplun.notes.core.SystemIntegrations
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Composition root for the platform services built in Phase 3.
 *
 * Each platform entry point constructs the concrete backends and passes the
 * result to [App]; screens read it from [LocalAppServices]. The sync container
 * (master key, database, Supabase client) is not built yet, so
 * [backgroundSyncTask] defaults to a no-op and will be replaced by
 * `syncEngine.triggerSync()`.
 */
class AppServices(
    val secureStorage: SecureStorage,
    val biometrics: BiometricAuthGuard,
    val backgroundSync: BackgroundSync,
    val integrations: SystemIntegrations,
    private val scope: CoroutineScope,
    private val backgroundSyncTask: suspend () -> Unit = {},
) {
    /** The location permission flow from `page_location_pick.dart`. */
    val location: LocationAccess get() = LocationAccess(integrations.location)

    private var started = false

    /** Arms background sync once; repeated calls from recomposition are safe. */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            runCatching { backgroundSync.enable() }.onFailure { started = false }
        }
    }

    /** Entry point used by the platform background trigger. */
    suspend fun runBackgroundSync() = backgroundSyncTask()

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
