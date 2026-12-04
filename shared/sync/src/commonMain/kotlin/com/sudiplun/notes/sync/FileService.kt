package com.sudiplun.notes.sync

import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.core.SyncState
import com.sudiplun.notes.core.SyncStateMachine
import com.sudiplun.notes.core.model.Change
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.database.ChangeQueue
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

/**
 * One row of the local `files` table.
 *
 * [path] is the *plaintext* file on this device (the source of an upload, or
 * where a download is written). [keyCipher] / [keyNonce] wrap the file's
 * secretstream key with the master key; exactly the `files` columns of the
 * Flutter schema.
 */
data class FileRow(
    val id: String,
    val changeId: String,
    val path: String,
    val size: Long,
    val keyCipher: String,
    val keyNonce: String,
    val parts: Int,
    val partsUploaded: Int,
    val uploadedAt: Long,
    val b2Id: String? = null,
)

/**
 * Local `files` rows plus the small row helpers the file steps need.
 *
 * Implemented over SQLDelight by [SqlDelightFileStore].
 */
interface LocalFileStore {
    suspend fun get(id: String): FileRow?

    /** Rows with `uploaded_at = 0` (`ModelFile.pendingUploads`). */
    suspend fun pendingUploads(): List<FileRow>

    /** Rows with `uploaded_at > 0` (`ModelFile.pendingForPush`). */
    suspend fun completedUploads(): List<FileRow>

    suspend fun insert(row: FileRow)
    suspend fun update(row: FileRow)
    suspend fun delete(id: String)

    /** Used by `fetchFiles`: a note deleted locally must not be written back. */
    suspend fun itemExists(itemId: String): Boolean

    /** Port of `change.deleteWithItem` for an upload whose source is gone. */
    suspend fun deleteItemWithChange(changeId: String)

    /**
     * Writes a row's `state` column without advancing `updated_at`, the way
     * Dart's `updateTypeState` does (`pushToSync: false`).
     */
    suspend fun setRowState(table: String, rowId: String, state: SyncState)
}

/**
 * The `files` table and the `media` bucket of Supabase Storage.
 *
 * Implemented by [SupabaseFileApi]; fakes drive the unit tests.
 */
interface RemoteFileApi {
    /** Storage object `media/$userId/$fileName`; overwrites an existing one. */
    suspend fun upload(userId: String, fileName: String, cipher: ByteArray)

    /** The `files` row keyed by `$userId|$fileName`, or null when absent. */
    suspend fun fetchRow(id: String): FileRow?

    /** Server row created before the bytes are uploaded (`uploaded_at = 0`). */
    suspend fun insertRow(
        id: String,
        userId: String,
        keyCipher: String,
        keyNonce: String,
        parts: Int,
        size: Long,
    )

    /** Marks the upload done only while the server row still says `0`. */
    suspend fun markUploaded(id: String, uploadedAt: Long, partsUploaded: Int)

    /** Re-syncs a completed upload; only when the server row is older. */
    suspend fun syncUploaded(id: String, uploadedAt: Long, partsUploaded: Int)

    suspend fun deleteStorageObject(userId: String, fileName: String)
    suspend fun deleteRow(id: String)

    /** Object body of `media/$userId/$fileName`. */
    suspend fun download(userId: String, fileName: String): ByteArray
}

/**
 * Plaintext file access for the media directory.
 *
 * Kept out of common code because neither `java.io` nor `okio` is shared here;
 * [JvmFileSystem] and [AndroidFileSystem] implement it.
 */
interface LocalFileSystem {
    /** Null when the file is absent (Dart's `PathNotFoundException`). */
    suspend fun read(path: String): ByteArray?

    /** Writes [bytes], creating the parent directory when needed. */
    suspend fun write(path: String, bytes: ByteArray)

    suspend fun exists(path: String): Boolean
    suspend fun delete(path: String)
}

/** The media-file half of the sync cycle, as driven by the orchestrator. */
interface FileSteps {
    suspend fun delete(): Int
    suspend fun push(): Boolean
    suspend fun fetch(): Int
}

/**
 * Port of `pushFiles`, `fetchFiles` and `deleteFiles` from utils_sync.dart.
 *
 * File bytes travel through the `media` bucket and the `files` table, one
 * secretstream upload per note. The file's random key is wrapped with the
 * master key (`key_cipher` / `key_nonce`) and the archived size is the
 * *encrypted* size, exactly like Flutter: the 50 MiB upload limit and the
 * 20 MiB auto-download limit both apply to that value.
 *
 * A change whose file is not on the server yet stays queued (`uploaded_at =
 * 0`), while a lost object advances instead of retrying forever - the same
 * behaviour the thumbnail steps keep. Files over 20 MiB are marked
 * [SyncState.DOWNLOADABLE] and downloaded only on demand.
 */
@OptIn(ExperimentalEncodingApi::class)
class FileService(
    private val crypto: CryptoService,
    private val changes: ChangeQueue,
    private val local: LocalFileStore,
    private val remote: RemoteFileApi,
    private val files: LocalFileSystem,
    private val masterKey: suspend () -> ByteArray?,
    private val nowMillis: () -> Long = { com.sudiplun.notes.core.MapCodec.nowUtc() },
    private val onError: (String, Throwable) -> Unit = { _, _ -> },
) : FileSteps {

    /** Port of `deleteFiles`: object, then row, then advance to the next step. */
    override suspend fun delete(): Int {
        val queued = changes.byType(SyncChangeTask.DELETE_THUMBNAIL_FILE)
        var deleted = 0
        for (change in queued) {
            try {
                if (deleteOne(change)) deleted++
            } catch (t: Throwable) {
                onError("deleteFile|${change.id}", t)
            }
        }
        return deleted
    }

    /**
     * Port of `pushFiles`: first re-sync uploads that finished locally but
     * not on the server, then upload pending rows, then encrypt new ones.
     *
     * Dart's `hasPendingUploads` is never raised here either, so the cycle
     * never re-runs for files.
     */
    override suspend fun push(): Boolean {
        for (file in local.completedUploads()) {
            val changeId = file.changeId
            try {
                remote.syncUploaded(file.id, file.uploadedAt, file.partsUploaded)
                local.delete(file.id)
                changes.get(changeId)?.let { advance(it) }
            } catch (t: Throwable) {
                onError("pushFiles|${file.id}", t)
            }
        }

        for (file in local.pendingUploads()) {
            pushFile(file)
        }

        for (change in changes.byType(SyncChangeTask.PUSH_FILE)) {
            try {
                checkPushFile(change)
            } catch (t: Throwable) {
                onError("checkPushFile|${change.id}", t)
            }
        }
        return false
    }

    /** Port of `fetchFiles`: download, decrypt and store on demand. */
    override suspend fun fetch(): Int {
        val queued = changes.byType(SyncChangeTask.FETCH_FILE)
        var fetched = 0
        for (change in queued) {
            try {
                if (fetchOne(change)) fetched++
            } catch (t: Throwable) {
                onError("fetchFile|${change.id}", t)
            }
        }
        return fetched
    }

    suspend fun downloadOnDemand(
        userId: String,
        itemId: String,
        fileName: String,
        filePath: String,
    ): Boolean {
        local.setRowState(NotesStore.TABLE_ITEM, itemId, SyncState.DOWNLOADING)
        val downloaded = runCatching {
            val server = remote.fetchRow("$userId|$fileName") ?: return@runCatching false
            if (server.uploadedAt == 0L) return@runCatching false
            val key = decryptFileKey(server.keyCipher, server.keyNonce)
                ?: return@runCatching false
            val cipher = remote.download(userId, fileName)
            val plain = crypto.decryptFile(cipher, key)
            files.write(filePath, plain)
            true
        }.onFailure {
            onError("downloadOnDemand|$fileName", it)
        }.getOrDefault(false)
        local.setRowState(
            NotesStore.TABLE_ITEM,
            itemId,
            if (downloaded) SyncState.DOWNLOADED else SyncState.DOWNLOADABLE,
        )
        return downloaded
    }

    private suspend fun deleteOne(change: Change): Boolean {
        val (userId, _) = splitChangeId(change.id) ?: run {
            advance(change)
            return false
        }
        val name = change.map?.let { parseMap(it) }?.get("name").text()
        if (name.isNullOrEmpty()) {
            // Nothing to remove from storage; keep the queue moving.
            advance(change)
            return false
        }
        try {
            // The object may be gone already; Dart ignores that failure.
            runCatching { remote.deleteStorageObject(userId, name) }
            remote.deleteRow("$userId|$name")
            advance(change)
            return true
        } catch (t: Throwable) {
            onError("deleteFile|$name", t)
            return false
        }
    }

    /**
     * Port of `checkPushFile`: reuse a local row, otherwise reuse the server
     * row, otherwise encrypt the file and create both rows before uploading.
     */
    private suspend fun checkPushFile(change: Change) {
        val data = change.map?.let { parseMap(it) } ?: return
        val fileIn = data["path"].text()
        if (fileIn.isNullOrEmpty()) {
            onError("checkPushFile|fileIn is null|${change.id}", IllegalStateException("no path"))
            return
        }
        val (userId, _) = splitChangeId(change.id) ?: return
        val nameFromData = data["name"].text()
        // The name in the change data is the one other devices look the file
        // up with; the basename of a renamed local path may differ.
        val fileName = if (nameFromData.isNullOrEmpty()) fileIn.substringAfterLast('/') else nameFromData
        if (fileName.isEmpty()) return
        val fileId = "$userId|$fileName"

        val existing = local.get(fileId)
        if (existing != null) {
            pushFile(existing)
            return
        }

        val server = remote.fetchRow(fileId)
        if (server != null) {
            if (server.uploadedAt == 0L) {
                // Created by another device before its bytes went up.
                val row = server.copy(id = fileId, changeId = change.id, path = fileIn)
                local.insert(row)
                pushFile(row)
            } else {
                advance(change)
            }
            return
        }

        // Absent on the server: encrypt locally, then create the rows.
        if (!files.exists(fileIn)) {
            // PathNotFoundException: the note lost its file, drop both.
            local.deleteItemWithChange(change.id)
            return
        }
        val plain = files.read(fileIn)
        if (plain == null) {
            // Any other failure leaves the change queued for the next cycle.
            onError("checkPushFile|read failed|${change.id}", IllegalStateException("unreadable file"))
            return
        }
        val master = masterKey() ?: run {
            onError("checkPushFile|Master key missing|${change.id}", IllegalStateException("no key"))
            return
        }
        val encrypted = crypto.encryptFile(plain)
        val size = encrypted.cipher.size.toLong()
        if (size > MAX_UPLOAD_BYTES) {
            onError(
                "checkPushFile|file too large for Supabase Storage|$size",
                IllegalStateException("file too large"),
            )
            return
        }
        val wrapped = crypto.encryptBytes(encrypted.key, master)
        val keyCipher = Base64.Default.encode(wrapped.cipher)
        val keyNonce = Base64.Default.encode(wrapped.nonce)

        remote.insertRow(
            id = fileId,
            userId = userId,
            keyCipher = keyCipher,
            keyNonce = keyNonce,
            parts = PARTS,
            size = size,
        )
        val row = FileRow(
            id = fileId,
            changeId = change.id,
            path = fileIn,
            size = size,
            keyCipher = keyCipher,
            keyNonce = keyNonce,
            parts = PARTS,
            partsUploaded = 0,
            uploadedAt = 0,
        )
        local.insert(row)
        pushFile(row)
    }

    /** Port of `pushFile`: upload the encrypted bytes for an existing row. */
    private suspend fun pushFile(file: FileRow) {
        val (userId, fileName) = splitChangeId(file.id) ?: return
        try {
            val server = remote.fetchRow(file.id)
            if (server == null) {
                onError("pushFile|no server entry for $fileName", IllegalStateException("missing row"))
                return
            }
            if (server.uploadedAt > 0) {
                changes.get(file.changeId)?.let { advance(it) }
                return
            }

            val plain = files.read(file.path)
            if (plain == null) {
                onError("pushFile|missing local file $fileName", IllegalStateException("missing file"))
                return
            }
            val key = decryptFileKey(file.keyCipher, file.keyNonce)
            if (key == null) {
                onError("pushFile|key decryption failed $fileName", IllegalStateException("bad key"))
                return
            }
            val encrypted = crypto.encryptFile(plain, key)
            remote.upload(userId, fileName, encrypted.cipher)

            val now = nowMillis()
            remote.markUploaded(file.id, now, PARTS)
            local.update(file.copy(partsUploaded = PARTS, uploadedAt = now))
            changes.get(file.changeId)?.let { advance(it) }
        } catch (t: Throwable) {
            onError("pushFile|$fileName", t)
        }
    }

    private suspend fun fetchOne(change: Change): Boolean {
        val (userId, itemRowId) = splitChangeId(change.id) ?: run {
            advance(change)
            return false
        }
        if (!local.itemExists(itemRowId)) {
            // The note was deleted locally while the change was queued.
            advance(change)
            return false
        }
        val data = change.map?.let { parseMap(it) }
        if (data == null) {
            onError("fetchFiles|no file data|${change.id}", IllegalStateException("no data"))
            advance(change)
            return false
        }
        val fileName = data["name"].text()
        val filePath = data["path"].text()
        if (fileName.isNullOrEmpty() || filePath.isNullOrEmpty()) {
            onError("fetchFiles|no file in the change data|${change.id}", IllegalStateException("no file"))
            advance(change)
            return false
        }
        if (files.exists(filePath)) {
            // A duplicate note may already hold this exact file.
            advance(change)
            return false
        }

        val server = remote.fetchRow("$userId|$fileName")
        if (server == null || server.uploadedAt == 0L) {
            // Not uploaded yet; keep the change queued for the next cycle.
            return false
        }

        val size = data["size"].number() ?: 0L
        if (size > MAX_DOWNLOAD_BYTES) {
            // Large files are downloaded only when the user asks for them.
            markDownloadable(change)
            return false
        }

        val key = decryptFileKey(server.keyCipher, server.keyNonce)
        if (key == null) {
            onError("fetchFiles|key decryption failed|$fileName", IllegalStateException("bad key"))
            return false
        }
        val cipher = remote.download(userId, fileName)
        val plain = crypto.decryptFile(cipher, key)
        files.write(filePath, plain)
        advance(change)
        return true
    }

    /** Dart `updateTypeState(changeId, downloadable)` + advance without state. */
    private suspend fun markDownloadable(change: Change) {
        val (_, rowId) = splitChangeId(change.id) ?: return
        local.setRowState(change.name, rowId, SyncState.DOWNLOADABLE)
        advance(change, updateState = false)
    }

    /**
     * Port of `ModelChange.upgradeSyncTask`: advance one step, refresh the
     * row's `state` and delete terminal steps.
     */
    private suspend fun advance(change: Change, updateState: Boolean = true) {
        val current = SyncChangeTask.fromValue(change.type) ?: return
        val next = SyncStateMachine.nextTaskType(current)
        if (updateState) {
            val (_, rowId) = splitChangeId(change.id) ?: return
            local.setRowState(change.name, rowId, SyncStateMachine.nextSyncState(current))
        }
        if (next == SyncChangeTask.DELETE) {
            changes.delete(change.id)
        } else {
            changes.updateType(change.id, next)
        }
    }

    private suspend fun decryptFileKey(keyCipher: String, keyNonce: String): ByteArray? {
        val master = masterKey() ?: return null
        return runCatching {
            crypto.decryptBytes(
                Base64.Default.decode(keyCipher),
                Base64.Default.decode(keyNonce),
                master,
            )
        }.getOrNull()
    }

    private fun splitChangeId(changeId: String): Pair<String, String>? {
        val parts = changeId.split("|", limit = 2)
        return if (parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotEmpty()) {
            parts[0] to parts[1]
        } else {
            null
        }
    }

    private fun parseMap(value: String): JsonObject? =
        runCatching { Json.parseToJsonElement(value) as? JsonObject }.getOrNull()

    private fun JsonElement?.text(): String? = (this as? JsonPrimitive)?.contentOrNull

    private fun JsonElement?.number(): Long? {
        val primitive = this as? JsonPrimitive ?: return null
        return primitive.longOrNull ?: primitive.intOrNull?.toLong()
    }

    companion object {
        /** Supabase Storage's free-tier upload limit, on the encrypted size. */
        const val MAX_UPLOAD_BYTES = 50L * 1024 * 1024

        /** Files above this size are not fetched automatically. */
        const val MAX_DOWNLOAD_BYTES = 20L * 1024 * 1024

        /** Uploads are never multipart: one `parts` entry per file. */
        const val PARTS = 1
    }
}
