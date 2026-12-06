package com.sudiplun.notes.core.model

import com.sudiplun.notes.core.MapCodec
import kotlinx.serialization.Serializable

@Serializable
data class Profile(
    val id: String,
    val email: String = "",
    val username: String = "",
    val thumbnail: ByteArray? = null,
    val url: String = "",
    val type: Int = 0,
    val updatedAt: Long = MapCodec.nowUtc(),
    val at: Long = MapCodec.nowUtc(),
) {
    fun toMap(): Map<String, Any?> =
        mapOf(
            "id" to id,
            "email" to email,
            "username" to username,
            "thumbnail" to MapCodec.bytesToBase64(thumbnail),
            "url" to url,
            "type" to type,
            "updated_at" to updatedAt,
            "at" to at,
        )

    companion object {
        fun fromMap(m: Map<String, Any?>) =
            Profile(
                id = m["id"] as? String ?: "",
                email = MapCodec.getString(m, "email"),
                username = MapCodec.getString(m, "username"),
                thumbnail = MapCodec.base64ToBytes(m["thumbnail"]),
                url = MapCodec.getString(m, "url"),
                type = MapCodec.getInt(m, "type"),
                updatedAt = MapCodec.getLong(m, "updated_at", MapCodec.nowUtc()),
                at = MapCodec.getLong(m, "at", MapCodec.nowUtc()),
            )
    }
}
