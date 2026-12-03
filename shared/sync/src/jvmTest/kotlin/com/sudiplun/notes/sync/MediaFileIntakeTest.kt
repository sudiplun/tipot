package com.sudiplun.notes.sync

import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.crypto.Sha256
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaFileIntakeTest {

    private class FakeFiles : LocalFileSystem {
        val data = mutableMapOf<String, ByteArray>()
        var writes = 0

        override suspend fun read(path: String): ByteArray? = data[path]

        override suspend fun write(path: String, bytes: ByteArray) {
            writes++
            data[path] = bytes
        }

        override suspend fun exists(path: String): Boolean = path in data

        override suspend fun delete(path: String) {
            data.remove(path)
        }
    }

    private val mediaPaths = object : LocalMediaPaths {
        override suspend fun filePath(mimeDirectory: String, fileName: String): String =
            "/docs/$mimeDirectory/$fileName"

        override suspend fun exists(path: String): Boolean = false
    }

    @Test
    fun imageIsCopiedUnderItsHashWithAThumbnail() = runTest {
        val files = FakeFiles()
        val bytes = byteArrayOf(1, 2, 3, 4)
        files.data["/tmp/cat.PNG"] = bytes
        val thumbnail = byteArrayOf(7, 7)
        val intake = MediaFileIntake(mediaPaths, files) { thumbnail }

        val media = assertNotNull(intake.prepare("/tmp/cat.PNG"))

        val expected = Sha256.hex(Sha256.hash(bytes)) + ".PNG"
        assertEquals(expected, media.fileName, "the hash plus the original extension")
        assertEquals("/docs/image/$expected", media.path)
        assertEquals("cat.PNG", media.title)
        assertEquals("image/png", media.mime)
        assertEquals(4L, media.size)
        assertEquals(ItemType.IMAGE, media.type)
        assertEquals(thumbnail.toList(), media.thumbnail?.toList())
        assertEquals(bytes.toList(), files.data[media.path]?.toList())
    }

    @Test
    fun aPickedFileAlreadyInTheMediaDirectoryIsNotRewritten() = runTest {
        val files = FakeFiles()
        val bytes = byteArrayOf(1, 2, 3, 4)
        files.data["/tmp/cat.png"] = bytes
        val target = "/docs/image/" + Sha256.hex(Sha256.hash(bytes)) + ".png"
        files.data[target] = byteArrayOf(9)
        val intake = MediaFileIntake(mediaPaths, files)

        val media = assertNotNull(intake.prepare("/tmp/cat.png"))

        assertEquals(target, media.path)
        assertEquals(listOf<Byte>(9), files.data[target]?.toList(), "the existing copy stays")
        assertEquals(0, files.writes)
    }

    @Test
    fun aNonImageBecomesADocumentWithoutAThumbnail() = runTest {
        val files = FakeFiles()
        files.data["/tmp/report.pdf"] = byteArrayOf(1, 2)
        val intake = MediaFileIntake(mediaPaths, files) { error("no thumbnail") }

        val media = assertNotNull(intake.prepare("/tmp/report.pdf"))

        assertEquals(ItemType.DOCUMENT, media.type)
        assertEquals("application/pdf", media.mime)
        assertNull(media.thumbnail)
    }

    @Test
    fun anUnknownExtensionStillBecomesADocument() = runTest {
        val files = FakeFiles()
        files.data["/tmp/data"] = byteArrayOf(1)
        val intake = MediaFileIntake(mediaPaths, files)

        val media = assertNotNull(intake.prepare("/tmp/data"))

        assertEquals(ItemType.DOCUMENT, media.type)
        assertEquals("application/octet-stream", media.mime)
        assertTrue(media.fileName.none { it == '.' })
    }

    @Test
    fun anUnreadableSourceIsSkipped() = runTest {
        val intake = MediaFileIntake(mediaPaths, FakeFiles())

        assertNull(intake.prepare("/tmp/missing.png"))
    }
}
