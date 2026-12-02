package com.sudiplun.notes.sync

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Row shape of the `files` table. */
@Serializable
private data class FileRowPayload(
    val id: String,
    @SerialName("change_id") val changeId: String? = null,
    val path: String? = null,
    val size: Long = 0,
    val parts: Int = 1,
    @SerialName("parts_uploaded") val partsUploaded: Int = 0,
    @SerialName("key_cipher") val keyCipher: String,
    @SerialName("key_nonce") val keyNonce: String,
    @SerialName("uploaded_at") val uploadedAt: Long = 0,
    @SerialName("b2_id") val b2Id: String? = null,
) {
    fun toRow() = FileRow(
        id = id,
        changeId = changeId ?: "",
        path = path ?: "",
        size = size,
        keyCipher = keyCipher,
        keyNonce = keyNonce,
        parts = parts,
        partsUploaded = partsUploaded,
        uploadedAt = uploadedAt,
        b2Id = b2Id,
    )
}

/** Server row created before the bytes are uploaded (`uploaded_at = 0`). */
@Serializable
private data class FileInsertPayload(
    val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("key_cipher") val keyCipher: String,
    @SerialName("key_nonce") val keyNonce: String,
    val parts: Int,
    val size: Long,
)

/**
 * `RemoteFileApi` over Supabase Storage bucket `media` and table `files`,
 * matching `pushFiles` / `fetchFiles` / `deleteFiles` in the Flutter app.
 *
 * Uploads land under `$userId/$fileName` and overwrite an existing object,
 * like `uploadBinary(..., upsert: true)`. The row is only marked uploaded
 * while `uploaded_at = 0`, so two devices uploading the same note cannot
 * reset an upload that already finished.
 */
class SupabaseFileApi(private val supabase: SupabaseClient) : RemoteFileApi {

    private val bucket get() = supabase.storage.from(BUCKET)

    override suspend fun upload(userId: String, fileName: String, cipher: ByteArray) {
        bucket.upload("$userId/$fileName", cipher) { upsert = true }
    }

    override suspend fun fetchRow(id: String): FileRow? =
        supabase.from(TABLE)
            .select { filter { eq("id", id) } }
            .decodeSingleOrNull<FileRowPayload>()
            ?.toRow()

    override suspend fun insertRow(
        id: String,
        userId: String,
        keyCipher: String,
        keyNonce: String,
        parts: Int,
        size: Long,
    ) {
        supabase.from(TABLE).insert(
            FileInsertPayload(
                id = id,
                userId = userId,
                keyCipher = keyCipher,
                keyNonce = keyNonce,
                parts = parts,
                size = size,
            ),
        )
    }

    override suspend fun markUploaded(id: String, uploadedAt: Long, partsUploaded: Int) {
        supabase.from(TABLE).update({
            set("uploaded_at", uploadedAt)
            set("parts_uploaded", partsUploaded)
        }) {
            filter {
                eq("id", id)
                eq("uploaded_at", 0)
            }
        }
    }

    override suspend fun syncUploaded(id: String, uploadedAt: Long, partsUploaded: Int) {
        supabase.from(TABLE).update({
            set("uploaded_at", uploadedAt)
            set("parts_uploaded", partsUploaded)
        }) {
            filter {
                eq("id", id)
                lt("uploaded_at", uploadedAt)
            }
        }
    }

    override suspend fun deleteStorageObject(userId: String, fileName: String) {
        bucket.delete("$userId/$fileName")
    }

    override suspend fun deleteRow(id: String) {
        supabase.from(TABLE).delete { filter { eq("id", id) } }
    }

    override suspend fun download(userId: String, fileName: String): ByteArray =
        bucket.downloadAuthenticated("$userId/$fileName")

    private companion object {
        const val BUCKET = "media"
        const val TABLE = "files"
    }
}
