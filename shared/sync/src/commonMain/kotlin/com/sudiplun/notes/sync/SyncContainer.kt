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
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.storage.Storage
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.time.Clock

/**
 * The prerequisites of one sync cycle: the signed-in user, the registered
 * device and the user's master key.
 */
class SyncSession(
    val userId: String,
    val deviceId: String,
    val masterKey: ByteArray,
)

fun interface DeviceStatusApi {
    suspend fun status(deviceId: String): Int
}

@Serializable
private data class DeviceStatusRow(val status: Int = 0)

private fun supabaseDeviceStatusApi(client: SupabaseClient): DeviceStatusApi =
    DeviceStatusApi { deviceId ->
        client.from("devices")
            .select { filter { eq("id", deviceId) } }
            .decodeSingleOrNull<DeviceStatusRow>()?.status ?: 0
    }

/** Read at the start of every cycle, so a later sign-in needs no rebuild. */
interface SyncSessionProvider {
    /** Null until the user is signed in, registered and has a master key. */
    suspend fun current(): SyncSession?
}

/**
 * Port of `SyncUtils.getSignedInUserId` + `getMasterKey` +
 * `ModelPreferences.get(AppString.deviceId)`.
 *
 * A signed-out user, an unregistered device (onboarding not finished) or a
 * user without the master key yields null, which skips the cycle like
 * `SyncUtils.canSync`.
 */
@OptIn(ExperimentalEncodingApi::class)
class SupabaseSyncSession(
    private val supabase: SupabaseClient,
    private val secureStorage: SecureStorage,
    private val preferences: SyncPreferences,
) : SyncSessionProvider {

    override suspend fun current(): SyncSession? {
        // A fresh process (background sync) has to restore the persisted
        // session before there is a user to read.
        supabase.auth.awaitInitialization()
        val userId = supabase.auth.currentUserOrNull()?.id ?: return null
        val deviceId = preferences.get(SyncPreferenceKeys.DEVICE_ID)
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val encoded = secureStorage.read(masterKeyKeyFor(userId)) ?: return null
        val masterKey = runCatching { Base64.decode(encoded) }.getOrNull() ?: return null
        return SyncSession(userId, deviceId, masterKey)
    }

    companion object {
        /** Secure-storage key for a user's master key, matching Flutter. */
        fun masterKeyKeyFor(userId: String): String = "${userId}_mk"
    }
}

/**
 * supabase-kt client with the plugins the sync engine talks to.
 *
 * [sessionManager] keeps the auth session encrypted at rest (the account layer
 * passes [com.sudiplun.notes.core.SecureStorage]-backed storage); without it
 * supabase-kt falls back to its platform settings store.
 */
fun createNoteSafeSupabaseClient(
    config: SyncConfig,
    sessionManager: SessionManager? = null,
): SupabaseClient =
    createSupabaseClient(config.supabaseUrl, config.supabaseKey) {
        install(Auth) {
            if (sessionManager != null) this.sessionManager = sessionManager
        }
        install(Postgrest)
        install(Storage)
        install(Realtime)
        install(Functions)
    }

/**
 * The sync container the Phase 2 and Phase 3 work was waiting for: it opens
 * the local database, builds the Supabase client and constructs the whole
 * engine (map, thumbnail, file, Realtime) from the ported services.
 *
 * Everything is gated on [SyncSessionProvider]: without a signed-in user, a
 * registered device and a master key there is no engine and every trigger is a
 * no-op, which is exactly `SyncUtils.canSync` in the Flutter app. The engine
 * is rebuilt when the signed-in user changes, and the master key is read
 * through a lambda, so finishing key setup later needs no rebuild.
 *
 * [mediaPaths] is a provider because the media directory lives in secure
 * storage (`media_dir`, default `ntsmedia`) and is read on the first cycle.
 *
 * The Supabase adapters are construct-only until this runs against a live
 * project; the container itself is exercised with a fake session provider.
 */
class SyncContainer(
    private val config: SyncConfig,
    private val driverFactory: DatabaseDriverFactory,
    private val secureStorage: SecureStorage,
    private val mediaPaths: suspend () -> LocalMediaPaths,
    private val fileSystem: LocalFileSystem,
    private val scope: CoroutineScope,
    /** The platform zip backend for the settings page's backup/restore. */
    private val archives: BackupArchives? = null,
    /** Flutter's `getApplicationDocumentsDirectory`, for the backup zips. */
    private val documentsDir: String = "",
    private val createClient: (SyncConfig) -> SupabaseClient = ::createNoteSafeSupabaseClient,
    private val deviceStatuses: (SupabaseClient) -> DeviceStatusApi = ::supabaseDeviceStatusApi,
    private val crypto: CryptoService = CryptoService(),
    /** Blocking SQLite work for the store's Flows; platforms pass their IO pool. */
    private val queryDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val sessionFactory: (SupabaseClient, SyncPreferences) -> SyncSessionProvider =
        { client, preferences -> SupabaseSyncSession(client, secureStorage, preferences) },
) {

    private val _status = MutableStateFlow(SyncStatus())
    /** The running engine's status; stays idle when signed out. */
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    /** The open database, for the repository layer that replaces the preview shell. */
    var database: NoteSafeDatabase? = null
        private set

    /** The Supabase client the account layer and the media steps share. */
    var client: SupabaseClient? = null
        private set

    var onDeviceRemoved: (suspend () -> Unit)? = null

    /** Preferences (`preferences` table) shared with the account layer. */
    var preferences: SyncPreferences? = null
        private set

    /** Chosen once from the driver; `PLAIN` when the build has no FTS. */
    var ftsBackend: FtsBackend? = null
        private set

    /** Null until [start] found a session; never touched by the Compose layer. */
    var engine: SyncEngine? = null
        private set

    /** Reads a media file for the audio waveform; null when it is absent. */
    suspend fun readMediaBytes(path: String): ByteArray? = fileSystem.read(path)

    private var fileSteps: FileService? = null

    /** Local note CRUD for the home screens; null until [start] opened the DB. */
    var notes: NotesStore? = null
        private set

    suspend fun downloadMedia(itemId: String): Boolean {
        val store = database ?: return false
        val userId = sessionRef?.userId ?: return false
        val row = store.notesQueries.selectItemById(itemId).executeAsOneOrNull()
            ?: return false
        val data = MediaData.parse(row.data_) ?: return false
        val name = data.name ?: return false
        val path = data.path ?: return false
        return fileSteps?.downloadOnDemand(userId, itemId, name, path) ?: false
    }

    /** Image/document intake for the home screens; null until [start]. */
    var mediaIntake: MediaFileIntake? = null
        private set

    /** The local `setting` table the settings page reads and writes. */
    var settings: SettingStore? = null
        private set

    /** Backup/restore over the open database; null without an [archives]. */
    var backup: BackupService? = null
        private set

    private var boot: Boot? = null
    private var sessionRef: SyncSession? = null
    private var mirrorJob: Job? = null

    private class Boot(
        val database: NoteSafeDatabase,
        val preferences: SyncPreferences,
        val client: SupabaseClient,
        val sessionProvider: SyncSessionProvider,
        val mediaPaths: LocalMediaPaths,
    )

    /** Opens the database and client once; repeated calls are safe. */
    suspend fun start() {
        if (boot == null) {
            // Build the client first: a failing database must not leave a
            // second driver behind on the retried start.
            val client = createClient(config)
            val opened = openNoteSafeDatabase(driverFactory)
            val database = opened.database
            this.database = database
            val fts = FtsManager(opened.driver)
            ftsBackend = fts.ensureBackend()
            val preferences = SqlDelightSyncPreferences(database)
            val paths = mediaPaths()
            this.client = client
            this.preferences = preferences
            boot = Boot(
                database = database,
                preferences = preferences,
                client = client,
                sessionProvider = sessionFactory(client, preferences),
                mediaPaths = paths,
            )
            mediaIntake = MediaFileIntake(paths, fileSystem, ImageThumbnails::create)
            settings = SettingStore(database)
            backup = archives?.let {
                BackupService(
                    database = database,
                    secureStorage = secureStorage,
                    files = fileSystem,
                    archives = it,
                    documentsDir = documentsDir,
                )
            }
            notes = NotesStore(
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
        }
        ensureEngine()
    }

    /** Background entry point: start the container, then run one cycle. */
    suspend fun syncOnce() {
        start()
        engine?.triggerSync()
    }

    /** Public trigger; a no-op while signed out, like the Flutter app. */
    suspend fun triggerSync() {
        start()
        engine?.triggerSync()
    }

    /**
     * Flutter's key-setup step: queue every row created before encryption
     * existed (once, see [NotesStore.pushLocalContent]) and then run a cycle
     * so the first fetch pulls the server content behind it. Returns true
     * when this call did the upload.
     */
    suspend fun pushLocalContentThenSync(): Boolean {
        start()
        val notes = notes ?: return false
        val pushed = notes.pushLocalContent()
        engine?.triggerSync()
        return pushed
    }

    /** Ends the cycle, Realtime and the fallback poll; the database stays open. */
    suspend fun stop() {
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
            // Signed out (or key setup pending): stop the previous engine so
            // Realtime and the fallback poll do not keep running.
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
            // Refresh the key the engine reads without rebuilding it.
            sessionRef = session
            return existing
        }
        existing?.stop()
        mirrorJob?.cancel()

        val built = buildEngine(boot, session)
        sessionRef = session
        engine = built
        mirrorJob = scope.launch {
            built.status.collect { _status.value = it }
        }
        built.start(config)
        return built
    }

    private fun buildEngine(boot: Boot, session: SyncSession): DefaultSyncEngine {
        val database = boot.database
        val changes = ChangeQueue(database)
        val masterKey = { sessionRef?.masterKey }

        val map = MapSyncService(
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
        val thumbnails = ThumbnailService(
            crypto = crypto,
            changes = changes,
            local = SqlDelightThumbnailStore(database),
            remote = SupabaseThumbnailApi(boot.client),
            masterKey = masterKey,
        )
        val files = FileService(
            crypto = crypto,
            changes = changes,
            local = SqlDelightFileStore(database),
            remote = SupabaseFileApi(boot.client),
            files = fileSystem,
            masterKey = masterKey,
        )
        fileSteps = files
        val realtime = RealtimeSyncCoordinator(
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
        val status = runCatching { deviceStatuses(boot.client).status(deviceId) }
            .getOrNull() ?: return false
        if (status != 0) return false
        boot.database.notesQueries.deleteAllCategories()
        onDeviceRemoved?.invoke()
        return true
    }
}
