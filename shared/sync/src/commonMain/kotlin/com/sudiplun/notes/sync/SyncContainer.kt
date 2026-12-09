package com.sudiplun.notes.sync

import com.sudiplun.notes.core.FtsBackend
import com.sudiplun.notes.core.ImageThumbnails
import com.sudiplun.notes.core.MediaData
import com.sudiplun.notes.core.SecureStorage
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.database.ChangeQueue
import com.sudiplun.notes.database.DatabaseDriverFactory
import com.sudiplun.notes.database.FtsManager
import com.sudiplun.notes.database.NoteSafeDatabase
import com.sudiplun.notes.database.SettingStore
import com.sudiplun.notes.database.openNoteSafeDatabase
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

class SyncSession(val userId: String, val deviceId: String, val masterKey: ByteArray)

fun interface DeviceStatusApi {
    /**
     * The server-side status of the device, or `null` when it cannot be determined (the row is
     * missing, not visible yet, or unreadable).
     *
     * Only an explicit [DEVICE_STATUS_REMOVED] value may wipe local data: a missing row is not
     * proof that the user removed the device, and treating it as such deleted every local note on
     * the first sync after an upgrade.
     */
    suspend fun status(deviceId: String): Int?

    companion object {
        const val DEVICE_STATUS_REMOVED = 0
    }
}

@Serializable private data class DeviceStatusRow(val status: Int? = null)

private fun supabaseDeviceStatusApi(client: SupabaseClient): DeviceStatusApi =
    DeviceStatusApi { deviceId ->
        client
            .from("devices")
            .select { filter { eq("id", deviceId) } }
            .decodeSingleOrNull<DeviceStatusRow>()
            ?.status
    }

interface SyncSessionProvider {
    suspend fun current(): SyncSession?
}

@OptIn(ExperimentalEncodingApi::class)
class SupabaseSyncSession(
    private val supabase: SupabaseClient,
    private val secureStorage: SecureStorage,
    private val preferences: SyncPreferences,
) : SyncSessionProvider {
    override suspend fun current(): SyncSession? {
        supabase.auth.awaitInitialization()
        val userId = supabase.auth.currentUserOrNull()?.id ?: return null
        val deviceId =
            preferences.get(SyncPreferenceKeys.DEVICE_ID)?.takeIf { it.isNotEmpty() } ?: return null
        val encoded = secureStorage.read(masterKeyKeyFor(userId)) ?: return null
        val masterKey = runCatching { Base64.decode(encoded) }.getOrNull() ?: return null
        return SyncSession(userId, deviceId, masterKey)
    }

    companion object {
        fun masterKeyKeyFor(userId: String): String = "${userId}_mk"
    }
}

fun createNoteSafeSupabaseClient(
    config: SyncConfig,
    sessionManager: SessionManager? = null,
): SupabaseClient =
    createSupabaseClient(config.supabaseUrl, config.supabaseKey) {
        install(Auth) { if (sessionManager != null) this.sessionManager = sessionManager }
        install(Postgrest)
        install(Storage)
        install(Realtime)
        install(Functions)
    }

class SyncContainer(
    private val config: SyncConfig,
    private val driverFactory: DatabaseDriverFactory,
    private val secureStorage: SecureStorage,
    private val mediaPaths: suspend () -> LocalMediaPaths,
    private val fileSystem: LocalFileSystem,
    private val scope: CoroutineScope,
    private val archives: BackupArchives? = null,
    private val documentsDir: String = "",
    private val createClient: (SyncConfig) -> SupabaseClient = ::createNoteSafeSupabaseClient,
    private val deviceStatuses: (SupabaseClient) -> DeviceStatusApi = ::supabaseDeviceStatusApi,
    private val crypto: CryptoService = CryptoService(),
    private val queryDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val sessionFactory: (SupabaseClient, SyncPreferences) -> SyncSessionProvider =
        { client, preferences ->
            SupabaseSyncSession(client, secureStorage, preferences)
        },
) {
    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    var database: NoteSafeDatabase? = null
        private set

    var client: SupabaseClient? = null
        private set

    var onDeviceRemoved: (suspend () -> Unit)? = null

    var preferences: SyncPreferences? = null
        private set

    var ftsBackend: FtsBackend? = null
        private set

    var engine: SyncEngine? = null
        private set

    suspend fun readMediaBytes(path: String): ByteArray? = fileSystem.read(path)

    private var fileSteps: FileService? = null

    private val _notesFlow = MutableStateFlow<NotesStore?>(null)
    val notesFlow: StateFlow<NotesStore?> = _notesFlow.asStateFlow()

    var notes: NotesStore? = null
        private set

    suspend fun downloadMedia(itemId: String): Boolean {
        val store = database ?: return false
        val userId = sessionRef?.userId ?: return false
        val row = store.notesQueries.selectItemById(itemId).executeAsOneOrNull() ?: return false
        val data = MediaData.parse(row.data_) ?: return false
        val name = data.name ?: return false
        val path = data.path ?: return false
        return fileSteps?.downloadOnDemand(userId, itemId, name, path) ?: false
    }

    var mediaIntake: MediaFileIntake? = null
        private set

    var settings: SettingStore? = null
        private set

    var backup: BackupService? = null
        private set

    private val startMutex = Mutex()
    private var boot: Boot? = null
    private var sessionRef: SyncSession? = null
    private var mirrorJob: Job? = null
    private var engineStartJob: Job? = null

    private class Boot(
        val database: NoteSafeDatabase,
        val preferences: SyncPreferences,
        val client: SupabaseClient,
        val sessionProvider: SyncSessionProvider,
        val mediaPaths: LocalMediaPaths,
    )

    suspend fun start() =
        startMutex.withLock {
            if (boot == null) {
                // The client and the database are independent, and both are slow on a cold
                // start, so build the client while the database is being opened.
                val clientDeferred = scope.async(queryDispatcher) { createClient(config) }
                val (opened, backend, paths) =
                    withContext(queryDispatcher) {
                        val openedDb = openNoteSafeDatabase(driverFactory)
                        val fts = FtsManager(openedDb.driver)
                        val ftsType = fts.ensureBackend()
                        Triple(openedDb, fts to ftsType, mediaPaths())
                    }
                val client = clientDeferred.await()
                val database = opened.database
                this.database = database
                val (fts, ftsType) = backend
                ftsBackend = ftsType
                val preferences = SqlDelightSyncPreferences(database)
                this.client = client
                this.preferences = preferences
                boot =
                    Boot(
                        database = database,
                        preferences = preferences,
                        client = client,
                        sessionProvider = sessionFactory(client, preferences),
                        mediaPaths = paths,
                    )
                mediaIntake = MediaFileIntake(paths, fileSystem, ImageThumbnails::create)
                settings = SettingStore(database)
                backup =
                    archives?.let {
                        BackupService(
                            database = database,
                            secureStorage = secureStorage,
                            files = fileSystem,
                            archives = it,
                            documentsDir = documentsDir,
                        )
                    }
                val builtNotes =
                    NotesStore(
                        database = database,
                        changes = ChangeQueue(database),
                        enqueuer = ChangeEnqueuer(crypto),
                        preferences = preferences,
                        session = { sessionRef },
                        onChanged = { engine?.scheduleSync() },
                        queryDispatcher = queryDispatcher,
                        fts = fts,
                        ftsBackend = ftsBackend ?: FtsBackend.PLAIN,
                        mediaPaths = paths,
                        files = fileSystem,
                    )
                notes = builtNotes
                _notesFlow.value = builtNotes
            }
            ensureEngine()
        }

    suspend fun syncOnce() {
        start()
        engine?.triggerSync()
    }

    suspend fun triggerSync() {
        start()
        engine?.triggerSync()
    }

    suspend fun pushLocalContentThenSync(): Boolean {
        start()
        val notes = notes ?: return false
        val pushed = notes.pushLocalContent()
        engine?.triggerSync()
        return pushed
    }

    suspend fun stop() {
        engineStartJob?.cancel()
        engineStartJob = null
        engine?.stop()
        engine = null
        sessionRef = null
        mirrorJob?.cancel()
        mirrorJob = null
        _status.value = SyncStatus()
    }

    private suspend fun ensureEngine(): SyncEngine? {
        val boot = boot ?: return null
        val session = boot.sessionProvider.current()

        if (session == null) {
            engineStartJob?.cancel()
            engineStartJob = null
            if (engine != null) {
                engine?.stop()
                engine = null
                sessionRef = null
                mirrorJob?.cancel()
                mirrorJob = null
                _status.value = SyncStatus()
            }
            return null
        }

        val existing = engine
        if (existing != null && sessionRef?.userId == session.userId) {
            sessionRef = session
            return existing
        }
        existing?.stop()
        mirrorJob?.cancel()

        val built = buildEngine(boot, session)
        sessionRef = session
        engine = built
        mirrorJob = scope.launch { built.status.collect { _status.value = it } }
        // Engine.start opens the realtime socket, which can take a second or more on a cold
        // start. Nothing the UI needs depends on it, so keep it off the startup path; the
        // first sync cycle (and any sync trigger) starts the socket itself as well.
        engineStartJob?.cancel()
        engineStartJob = scope.launch { runCatching { built.start(config) } }
        return built
    }

    private fun buildEngine(boot: Boot, session: SyncSession): DefaultSyncEngine {
        val database = boot.database
        val changes = ChangeQueue(database)
        val masterKey = { sessionRef?.masterKey }

        val map =
            MapSyncService(
                crypto = crypto,
                changes = changes,
                remote = SupabaseRemoteSyncApi(boot.client),
                preferences = boot.preferences,
                store = SqlDelightLocalRowStore(database, boot.mediaPaths),
                userId = session.userId,
                deviceId = session.deviceId,
                masterKey = masterKey,
                nowIso = { Clock.System.now().toString() },
            )
        val thumbnails =
            ThumbnailService(
                crypto = crypto,
                changes = changes,
                local = SqlDelightThumbnailStore(database),
                remote = SupabaseThumbnailApi(boot.client),
                masterKey = masterKey,
            )
        val files =
            FileService(
                crypto = crypto,
                changes = changes,
                local = SqlDelightFileStore(database),
                remote = SupabaseFileApi(boot.client),
                files = fileSystem,
                masterKey = masterKey,
            )
        fileSteps = files
        val realtime =
            RealtimeSyncCoordinator(
                listener = SupabaseRealtimeListener(boot.client, scope),
                preferences = boot.preferences,
                scope = scope,
                currentUserId = { sessionRef?.userId },
                onRemoteChange = { engine?.let { scope.launch { it.triggerSync() } } },
            )
        return DefaultSyncEngine(
            steps = map,
            thumbnails = thumbnails,
            files = files,
            realtime = realtime,
            changes = changes,
            preferences = boot.preferences,
            hasMasterKey = { sessionRef?.masterKey != null },
            deviceRemoved = { checkDeviceStatus(boot) },
            scope = scope,
        )
    }

    private suspend fun checkDeviceStatus(boot: Boot): Boolean {
        val deviceId = boot.preferences.get(SyncPreferenceKeys.DEVICE_ID) ?: return false
        // A failed or empty lookup means "unknown", never "removed": wiping
        // the local database on a transient outage (or right after an app
        // upgrade) would destroy notes that are still perfectly valid.
        val status =
            runCatching { deviceStatuses(boot.client).status(deviceId) }.getOrNull() ?: return false
        if (status != DeviceStatusApi.DEVICE_STATUS_REMOVED) return false
        boot.database.transaction {
            boot.database.notesQueries.deleteAllCategories()
            // Changes queued for the removed device must not be uploaded by a
            // later session; the files table cascades from change.
            boot.database.notesQueries.selectAllChanges().executeAsList().forEach {
                boot.database.notesQueries.deleteChange(it.id)
            }
        }
        onDeviceRemoved?.invoke()
        return true
    }
}
