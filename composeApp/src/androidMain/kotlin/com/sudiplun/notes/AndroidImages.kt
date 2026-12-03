package com.sudiplun.notes

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

actual fun decodeImage(bytes: ByteArray): ImageBitmap? =
    runCatching {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()

actual fun decodeImageFile(path: String): ImageBitmap? =
    runCatching { decodeImage(File(path).readBytes()) }.getOrNull()
