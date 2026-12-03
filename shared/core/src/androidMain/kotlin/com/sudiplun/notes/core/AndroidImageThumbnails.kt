package com.sudiplun.notes.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/** Android version of Dart's `getImageThumbnail`. */
actual object ImageThumbnails {
    actual fun create(bytes: ByteArray, maxSize: Int): ByteArray? {
        val source = runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull() ?: return null
        val thumbnail = source.toPngThumbnail(maxSize)
        source.recycle()
        return thumbnail
    }
}

/**
 * Scales a decoded frame to `maxSize` px wide and PNG-encodes it, like
 * `getImageThumbnail`; the video probe feeds its `MediaMetadataRetriever`
 * frame through this path.
 */
internal fun Bitmap.toPngThumbnail(maxSize: Int): ByteArray? {
    val width = maxSize.coerceAtMost(this.width).coerceAtLeast(1)
    val height = (this.height.toDouble() * width / this.width)
        .toInt()
        .coerceAtLeast(1)
    val scaled = Bitmap.createScaledBitmap(this, width, height, true)
    val output = ByteArrayOutputStream()
    val written = scaled.compress(Bitmap.CompressFormat.PNG, 100, output)
    if (scaled !== this) scaled.recycle()
    return if (written) output.toByteArray() else null
}
