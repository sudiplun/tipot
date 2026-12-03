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
        val width = maxSize.coerceAtMost(source.width).coerceAtLeast(1)
        val height = (source.height.toDouble() * width / source.width)
            .toInt()
            .coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(source, width, height, true)
        val output = ByteArrayOutputStream()
        val written = scaled.compress(Bitmap.CompressFormat.PNG, 100, output)
        if (scaled !== source) source.recycle()
        scaled.recycle()
        return if (written) output.toByteArray() else null
    }
}
