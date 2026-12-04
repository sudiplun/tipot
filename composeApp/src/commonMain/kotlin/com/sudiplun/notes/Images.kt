package com.sudiplun.notes

import androidx.compose.ui.graphics.ImageBitmap

expect fun decodeImage(bytes: ByteArray): ImageBitmap?

expect fun decodeImageFile(path: String): ImageBitmap?
