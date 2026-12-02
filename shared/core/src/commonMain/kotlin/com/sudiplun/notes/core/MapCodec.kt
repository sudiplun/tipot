package com.sudiplun.notes.core

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Ports the small helpers in lib/utils/common.dart that every model's
 * fromMap() relies on. A missing key AND a null value both resolve to
 * [defaultValue], exactly like Dart's getValueFromMap.
 */
object MapCodec {
    fun get(map: Map<String, Any?>, key: String, defaultValue: Any? = null): Any? {
        val v = map[key]
        return if (v == null) defaultValue else v
    }

    fun getString(map: Map<String, Any?>, key: String, defaultValue: String = ""): String =
        get(map, key, defaultValue) as? String ?: defaultValue

    fun getInt(map: Map<String, Any?>, key: String, defaultValue: Int = 0): Int {
        val v = get(map, key, defaultValue) ?: return defaultValue
        return (v as? Number)?.toInt() ?: defaultValue
    }

    fun getLong(map: Map<String, Any?>, key: String, defaultValue: Long): Long {
        val v = get(map, key, defaultValue) ?: return defaultValue
        return (v as? Number)?.toLong() ?: defaultValue
    }

    /** Dart's nowUtc: DateTime.now().toUtc().millisecondsSinceEpoch. */
    fun nowUtc(): Long = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()

    @OptIn(ExperimentalEncodingApi::class)
    fun bytesToBase64(bytes: ByteArray?): String? =
        bytes?.let { Base64.Default.encode(it) }

    @OptIn(ExperimentalEncodingApi::class)
    fun base64ToBytes(value: Any?): ByteArray? = when (value) {
        null -> null
        is ByteArray -> value
        is String -> Base64.Default.decode(value)
        else -> null
    }
}
