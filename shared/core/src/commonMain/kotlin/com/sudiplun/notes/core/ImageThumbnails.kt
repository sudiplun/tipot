package com.sudiplun.notes.core

/**
 * Dart's `getImageThumbnail`: decode the image and resize it to a width of
 * 200 px, PNG-encoded. The decoding library is platform-specific, so each
 * source set supplies it; null means the bytes are not a readable image.
 */
expect object ImageThumbnails {
    fun create(bytes: ByteArray, maxSize: Int = 200): ByteArray?
}
