package com.sudiplun.notes.core

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** `javax.imageio` version of Dart's `getImageThumbnail`. */
actual object ImageThumbnails {
    actual fun create(bytes: ByteArray, maxSize: Int): ByteArray? {
        val source = runCatching {
            ImageIO.read(ByteArrayInputStream(bytes))
        }.getOrNull() ?: return null
        val width = maxSize.coerceAtMost(source.width).coerceAtLeast(1)
        val height = (source.height.toDouble() * width / source.width)
            .toInt()
            .coerceAtLeast(1)
        val scaled = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val graphics = scaled.createGraphics()
        try {
            graphics.setRenderingHint(
                RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR,
            )
            graphics.drawImage(source, 0, 0, width, height, null)
        } finally {
            graphics.dispose()
        }
        val output = ByteArrayOutputStream()
        return if (ImageIO.write(scaled, "png", output)) output.toByteArray() else null
    }
}
