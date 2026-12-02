package com.sudiplun.notes.sync

import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JvmMediaPathsTest {
    private val root: File = Files.createTempDirectory("ntsmedia-paths").toFile()

    @AfterTest
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun buildsDocumentsMediaMimeFileNameLayout() = runTest {
        val paths = JvmMediaPaths(root, "ntsmedia")
        val path = paths.filePath("image", "pic.png")

        assertEquals(
            File(File(File(root, "ntsmedia"), "image"), "pic.png").path,
            path,
        )
        assertFalse(paths.exists(path))

        File(path).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        assertTrue(paths.exists(path))
    }

    @Test
    fun remotePathSegmentsCannotEscapeTheMediaDirectory() = runTest {
        val paths = JvmMediaPaths(root, "ntsmedia")
        val path = paths.filePath("../image", "../../evil.png")

        assertTrue(File(path).canonicalPath.startsWith(root.canonicalPath))
        assertEquals("evil.png", File(path).name)
        assertEquals("image", File(path).parentFile.name)
    }
}
