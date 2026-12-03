package com.sudiplun.notes

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Decodes an image for the note list and the media viewer; [decodeImage] takes
 * the thumbnail or file bytes, [decodeImageFile] reads a local file first.
 * Compose has no common decoder, so each platform supplies one.
 */
expect fun decodeImage(bytes: ByteArray): ImageBitmap?

expect fun decodeImageFile(path: String): ImageBitmap?
