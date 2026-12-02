package com.sudiplun.notes.sync

import java.io.File

/**
 * JVM Desktop `LocalMediaPaths`.
 *
 * Mirrors Dart's `getFilePath`:
 * `documentsDir/<mediaDir>/<mimeDirectory>/<fileName>`, where [documentsDir]
 * defaults to the user's Documents folder (the value path_provider returns on
 * Linux) and [mediaDir] is the `media_dir` secure-storage value (`ntsmedia`
 * by default).
 */
class JvmMediaPaths(
    private val documentsDir: File = defaultDocumentsDir(),
    private val mediaDir: String = LocalMediaPaths.DEFAULT_MEDIA_DIR,
) : LocalMediaPaths {

    override suspend fun filePath(mimeDirectory: String, fileName: String): String =
        File(File(File(documentsDir, safeSegment(mediaDir)), safeSegment(mimeDirectory)),
            safeSegment(fileName)).path

    override suspend fun exists(path: String): Boolean = File(path).isFile

    companion object {
        fun defaultDocumentsDir(): File {
            val home = System.getProperty("user.home") ?: "."
            val documents = File(home, "Documents")
            return if (documents.isDirectory) documents else File(home)
        }

        /** Keeps remote-supplied names from escaping the media directory. */
        internal fun safeSegment(value: String): String =
            value.substringAfterLast('/').substringAfterLast('\\')
    }
}
