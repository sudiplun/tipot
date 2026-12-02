package com.sudiplun.notes.sync

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.storage.storage
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Row shape of the `thmbs` table. */
@Serializable
private data class ThumbnailKeysRow(
    val id: String,
    @SerialName("cipher_nonce") val cipherNonce: String,
    @SerialName("key_cipher") val keyCipher: String,
    @SerialName("key_nonce") val keyNonce: String,
)

/**
 * `RemoteThumbnailApi` over Supabase Storage bucket `thmbs` and table `thmbs`,
 * matching `pushThumbnail` / `fetchThumbnails` in the Flutter app.
 */
class SupabaseThumbnailApi(private val supabase: SupabaseClient) : RemoteThumbnailApi {

    private val bucket get() = supabase.storage.from(BUCKET)

    override suspend fun upload(userId: String, rowId: String, cipher: ByteArray) {
        bucket.upload("$userId/$rowId", cipher) { upsert = true }
    }

    override suspend fun upsertKeys(changeId: String, keys: ThumbnailKeys) {
        supabase.from(TABLE).upsert(
            ThumbnailKeysRow(
                id = changeId,
                cipherNonce = keys.cipherNonce,
                keyCipher = keys.keyCipher,
                keyNonce = keys.keyNonce,
            ),
        ) { onConflict = "id" }
    }

    override suspend fun fetchKeys(changeId: String): ThumbnailKeys? {
        val row = supabase.from(TABLE)
            .select {
                filter { eq("id", changeId) }
            }
            .decodeSingleOrNull<ThumbnailKeysRow>() ?: return null
        return ThumbnailKeys(
            cipherNonce = row.cipherNonce,
            keyCipher = row.keyCipher,
            keyNonce = row.keyNonce,
        )
    }

    override suspend fun download(userId: String, rowId: String): ByteArray {
        val path = "$userId/$rowId"
        return try {
            bucket.downloadAuthenticated(path)
        } catch (e: RestException) {
            if (e.statusCode == 404) throw ThumbnailNotFoundException(path)
            throw e
        }
    }

    override suspend fun delete(userId: String, rowId: String) {
        bucket.delete("$userId/$rowId")
    }

    override suspend fun deleteKeys(changeId: String) {
        supabase.from(TABLE).delete { filter { eq("id", changeId) } }
    }

    private companion object {
        const val BUCKET = "thmbs"
        const val TABLE = "thmbs"
    }
}
