package com.sudiplun.notes.sync

import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.core.SyncStateMachine
import com.sudiplun.notes.core.model.Change
import com.sudiplun.notes.crypto.ChangeCipher
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.database.ChangeQueue
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `thmbs` table columns needed to decrypt a thumbnail object. */
@Serializable
data class ThumbnailKeys(
    @SerialName("cipher_nonce") val cipherNonce: String,
    @SerialName("key_cipher") val keyCipher: String,
    @SerialName("key_nonce") val keyNonce: String,
)

/** Raised when the `thmbs` bucket has no object for a row (HTTP 404). */
class ThumbnailNotFoundException(path: String) :
    Exception("Thumbnail not found: $path")

/** Local thumbnail read/write; writes must not advance `updated_at`. */
interface LocalThumbnailStore {
    suspend fun getThumbnail(table: String, rowId: String): ByteArray?
    suspend fun saveThumbnail(table: String, rowId: String, thumbnail: ByteArray)

    /** False when the row was deleted before its thumbnail arrived. */
    suspend fun rowExists(table: String, rowId: String): Boolean
}

/** The two halves of a thumbnail transfer: storage object + `thmbs` keys row. */
interface RemoteThumbnailApi {
    suspend fun upload(userId: String, rowId: String, cipher: ByteArray)
    suspend fun upsertKeys(changeId: String, keys: ThumbnailKeys)
    suspend fun fetchKeys(changeId: String): ThumbnailKeys?

    /** @throws ThumbnailNotFoundException when the object is gone. */
    suspend fun download(userId: String, rowId: String): ByteArray

    suspend fun delete(userId: String, rowId: String)
    suspend fun deleteKeys(changeId: String)
}

/** The thumbnail half of the sync cycle, as driven by the orchestrator. */
interface ThumbnailSteps {
    suspend fun delete(): Int
    suspend fun push(): Int
    suspend fun fetch(): Int
}

/**
 * Port of `pushThumbnails` / `fetchThumbnails` from utils_sync.dart.
 *
 * Bucket `thmbs`, object `$userId/$rowId`; the object body is the secretbox
 * ciphertext of the raw thumbnail bytes, and the `thmbs` row holds the key
 * material under the change id. A change whose thumbnail is absent (locally or
 * remotely) is advanced instead of being retried forever.
 */
@OptIn(ExperimentalEncodingApi::class)
class ThumbnailService(
    private val crypto: CryptoService,
    private val changes: ChangeQueue,
    private val local: LocalThumbnailStore,
    private val remote: RemoteThumbnailApi,
    private val masterKey: suspend () -> ByteArray?,
    private val onError: (String, Throwable) -> Unit = { _, _ -> },
) : ThumbnailSteps {

    /** Port of `deleteThumbnails`: object, then `thmbs` row, then advance. */
    override suspend fun delete(): Int {
        val queued = changes.byType(SyncChangeTask.DELETE_THUMBNAIL)
        var deleted = 0
        for (change in queued) {
            try {
                if (deleteOne(change)) deleted++
            } catch (t: Throwable) {
                onError("deleteThumbnail|${change.id}", t)
            }
        }
        return deleted
    }

    override suspend fun push(): Int {
        val queued = changes.byTypes(THUMBNAIL_PUSH_TASKS)
        var pushed = 0
        for (change in queued) {
            try {
                if (pushOne(change)) pushed++
            } catch (t: Throwable) {
                onError("pushThumbnail|${change.id}", t)
            }
        }
        return pushed
    }

    override suspend fun fetch(): Int {
        val queued = changes.byTypes(THUMBNAIL_FETCH_TASKS)
        var fetched = 0
        for (change in queued) {
            try {
                if (fetchOne(change)) fetched++
            } catch (t: Throwable) {
                onError("fetchThumbnail|${change.id}", t)
            }
        }
        return fetched
    }

    private suspend fun deleteOne(change: Change): Boolean {
        val (userId, rowId) = splitChangeId(change.id) ?: run {
            advance(change)
            return false
        }
        remote.delete(userId, rowId)
        remote.deleteKeys(change.id)
        advance(change)
        return true
    }

    private suspend fun pushOne(change: Change): Boolean {
        val (userId, rowId) = splitChangeId(change.id) ?: return false
        val thumbnail = local.getThumbnail(change.name, rowId)
        if (thumbnail == null) {
            // Nothing to upload; do not block the file step behind it.
            advance(change)
            return false
        }
        val key = masterKey() ?: return false

        val cipher = crypto.encryptChange(thumbnail, key)
        remote.upload(userId, rowId, Base64.Default.decode(cipher.cipherText))
        remote.upsertKeys(
            change.id,
            ThumbnailKeys(
                cipherNonce = cipher.cipherNonce,
                keyCipher = cipher.keyCipher,
                keyNonce = cipher.keyNonce,
            ),
        )
        advance(change)
        return true
    }

    private suspend fun fetchOne(change: Change): Boolean {
        val (userId, rowId) = splitChangeId(change.id) ?: return false
        if (!local.rowExists(change.name, rowId)) {
            // The row was deleted locally while the change was queued.
            advance(change)
            return false
        }

        val keys = remote.fetchKeys(change.id)
        if (keys == null) {
            // The remote row has no thumbnail (the note may just not have one).
            advance(change)
            return false
        }

        val cipher = try {
            remote.download(userId, rowId)
        } catch (e: ThumbnailNotFoundException) {
            advance(change)
            return false
        }
        val key = masterKey() ?: return false

        val plain = runCatching {
            crypto.decryptChange(
                ChangeCipher(
                    cipherText = Base64.Default.encode(cipher),
                    cipherNonce = keys.cipherNonce,
                    keyCipher = keys.keyCipher,
                    keyNonce = keys.keyNonce,
                ),
                key,
            )
        }.getOrNull() ?: return false

        local.saveThumbnail(change.name, rowId, plain)
        advance(change)
        return true
    }

    /** `ModelChange.upgradeSyncTask`: move one step, deleting terminal steps. */
    private fun advance(change: Change) {
        val current = SyncChangeTask.fromValue(change.type) ?: return
        val next = SyncStateMachine.nextTaskType(current)
        if (next == SyncChangeTask.DELETE) {
            changes.delete(change.id)
        } else {
            changes.updateType(change.id, next)
        }
    }

    private fun splitChangeId(changeId: String): Pair<String, String>? {
        val parts = changeId.split("|", limit = 2)
        return if (parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotEmpty()) {
            parts[0] to parts[1]
        } else {
            null
        }
    }

    companion object {
        private val THUMBNAIL_PUSH_TASKS = listOf(
            SyncChangeTask.PUSH_THUMBNAIL,
            SyncChangeTask.PUSH_THUMBNAIL_FILE,
        )
        private val THUMBNAIL_FETCH_TASKS = listOf(
            SyncChangeTask.FETCH_THUMBNAIL,
            SyncChangeTask.FETCH_THUMBNAIL_FILE,
        )
    }
}
