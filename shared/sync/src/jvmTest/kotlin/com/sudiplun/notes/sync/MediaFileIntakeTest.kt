package com.sudiplun.notes.sync

import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.MediaProbe
import com.sudiplun.notes.core.VideoInfo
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

    private class FakeProbe(
        val video: VideoInfo? = null,
        val audioSeconds: Long? = null,
    ) : MediaProbe {
        override suspend fun video(path: String): VideoInfo? = video

        override suspend fun audioDurationSeconds(path: String): Long? = audioSeconds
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
        val intake = MediaFileIntake(mediaPaths, files, thumbnails = { thumbnail })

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
    fun aVideoIsCopiedWithItsDurationAspectAndFrame() = runTest {
        val files = FakeFiles()
        files.data["/tmp/movie.mp4"] = byteArrayOf(1, 2, 3)
        val frame = byteArrayOf(5, 5)
        val probe = FakeProbe(video = VideoInfo(12, 1.5, frame))
        val intake = MediaFileIntake(mediaPaths, files, probe = probe)

        val media = assertNotNull(intake.prepare("/tmp/movie.mp4"))

        assertEquals(ItemType.VIDEO, media.type)
        assertEquals("video/mp4", media.mime)
        assertEquals(frame.toList(), media.thumbnail?.toList())
        assertEquals(1.5, media.aspect)
        assertEquals(12L, media.durationSeconds)
        assertEquals("00:12", media.duration)
        assertTrue(files.data.containsKey(media.path))
    }

    @Test
    fun anAudioFileKeepsItsDurationWithoutAThumbnail() = runTest {
        val files = FakeFiles()
        files.data["/tmp/song.mp3"] = byteArrayOf(4, 2)
        val intake = MediaFileIntake(
            mediaPaths,
            files,
            probe = FakeProbe(audioSeconds = 65),
        )

        val media = assertNotNull(intake.prepare("/tmp/song.mp3"))

        assertEquals(ItemType.AUDIO, media.type)
        assertEquals("audio/mpeg", media.mime)
        assertNull(media.thumbnail)
        assertEquals(65L, media.durationSeconds)
        assertEquals("01:05", media.duration)
    }

    @Test
    fun aNonImageBecomesADocumentWithoutAThumbnail() = runTest {
        val files = FakeFiles()
        files.data["/tmp/report.pdf"] = byteArrayOf(1, 2)
        val intake = MediaFileIntake(
            mediaPaths,
            files,
            thumbnails = { error("no thumbnail") },
        )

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
    fun aRecordingPathSitsInTheAudioDirectoryUntilDiscarded() = runTest {
        val files = FakeFiles()
        val intake = MediaFileIntake(mediaPaths, files)

        val path = intake.recordingPath("recording_123.wav")
        assertEquals("/docs/audio/recording_123.wav", path)
        files.data[path] = byteArrayOf(9)
        assertTrue(files.exists(path))

        intake.discardRecording(path)
        assertTrue(path !in files.data)
    }

    @Test
    fun anUnreadableSourceIsSkipped() = runTest {
        val intake = MediaFileIntake(mediaPaths, FakeFiles())

        assertNull(intake.prepare("/tmp/missing.png"))
    }
}
