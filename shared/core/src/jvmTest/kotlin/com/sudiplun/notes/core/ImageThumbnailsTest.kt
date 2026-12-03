package com.sudiplun.notes.core

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ImageThumbnailsTest {
    private fun png(width: Int, height: Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        graphics.color = Color.BLUE
        graphics.fillRect(0, 0, width, height)
        graphics.dispose()
        val output = ByteArrayOutputStream()
        ImageIO.write(image, "png", output)
        return output.toByteArray()
    }

    @Test
    fun resizesToAWidthOfTwoHundredKeepingTheRatio() {
        val thumbnail = assertNotNull(ImageThumbnails.create(png(400, 200)))

        val decoded = assertNotNull(ImageIO.read(ByteArrayInputStream(thumbnail)))
        assertEquals(200, decoded.width)
        assertEquals(100, decoded.height)
    }

    @Test
    fun aSmallImageKeepsItsSize() {
        val thumbnail = assertNotNull(ImageThumbnails.create(png(50, 25)))

        val decoded = assertNotNull(ImageIO.read(ByteArrayInputStream(thumbnail)))
        assertEquals(50, decoded.width)
        assertEquals(25, decoded.height)
    }

    @Test
    fun unreadableBytesHaveNoThumbnail() {
        assertNull(ImageThumbnails.create(byteArrayOf(1, 2, 3)))
    }
}
