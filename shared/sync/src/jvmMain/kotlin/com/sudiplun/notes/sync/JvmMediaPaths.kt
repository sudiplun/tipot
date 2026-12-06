package com.sudiplun.notes.sync

import java.io.File

class JvmMediaPaths(
    private val documentsDir: File = defaultDocumentsDir(),
    private val mediaDir: String = LocalMediaPaths.DEFAULT_MEDIA_DIR,
) : LocalMediaPaths {
    override suspend fun filePath(mimeDirectory: String, fileName: String): String =
        File(
                File(File(documentsDir, safeSegment(mediaDir)), safeSegment(mimeDirectory)),
                safeSegment(fileName),
            )
            .path

    override suspend fun exists(path: String): Boolean = File(path).isFile

    companion object {
        fun defaultDocumentsDir(): File {
            val home = System.getProperty("user.home") ?: "."
            val documents = File(home, "Documents")
            return if (documents.isDirectory) documents else File(home)
        }

        internal fun safeSegment(value: String): String =
            value.substringAfterLast('/').substringAfterLast('\\')
    }
}
