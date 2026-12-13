package com.sudiplun.notes

import androidx.compose.runtime.staticCompositionLocalOf
import com.sudiplun.notes.account.AccountController
import com.sudiplun.notes.core.AlwaysOnlineNetworkMonitor
import com.sudiplun.notes.core.BackgroundSync
import com.sudiplun.notes.core.BiometricAuthGuard
import com.sudiplun.notes.core.LocationAccess
import com.sudiplun.notes.core.NetworkMonitor
import com.sudiplun.notes.core.SecureStorage
import com.sudiplun.notes.core.SecureStorageDefaults
import com.sudiplun.notes.core.SystemIntegrations
import com.sudiplun.notes.database.SettingStore
import com.sudiplun.notes.sync.BackupService
import com.sudiplun.notes.sync.SyncContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class AppServices(
    val secureStorage: SecureStorage,
    val biometrics: BiometricAuthGuard,
    val backgroundSync: BackgroundSync,
    val integrations: SystemIntegrations,
    val network: NetworkMonitor = AlwaysOnlineNetworkMonitor,
    val sync: SyncContainer? = null,
    val account: AccountController? = null,
    val appVersion: String = "",
    val isAndroid: Boolean = false,
    val logFile: AppLogFile? = null,
    private val scope: CoroutineScope,
    private val backgroundSyncTask: suspend () -> Unit = {},
) {
    val location: LocationAccess
        get() = LocationAccess(integrations.location)

    val settings: SettingStore?
        get() = sync?.settings

    val backup: BackupService?
        get() = sync?.backup

    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            runCatching { sync?.start() }.onFailure { started = false }
            runCatching { backgroundSync.enable() }.onFailure { started = false }
        }
    }

    suspend fun runBackgroundSync() {
        val container = sync
        if (container != null) container.syncOnce() else backgroundSyncTask()
    }

    suspend fun mediaDir(): String =
        secureStorage.read(SecureStorageDefaults.MEDIA_DIR) ?: "ntsmedia"
}

val LocalAppServices =
    staticCompositionLocalOf<AppServices> {
        error("AppServices was not provided; construct it in the platform entry point.")
    }
