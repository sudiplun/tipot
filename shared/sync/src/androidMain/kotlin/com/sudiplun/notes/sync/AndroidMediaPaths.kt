package com.sudiplun.notes.sync

import android.content.Context
import java.io.File

/**
 * Android `LocalMediaPaths`.
 *
 * Uses the app-private files directory as the documents directory, then joins
 * `mediaDir` (Flutter's secure-storage `media_dir`, `ntsmedia` by default), the
 * MIME directory and the file name — the same layout as Dart's `getFilePath`.
 */
class AndroidMediaPaths(
    context: Context,
    private val mediaDir: String = LocalMediaPaths.DEFAULT_MEDIA_DIR,
) : LocalMediaPaths {
    private val documentsDir: File = context.filesDir

    override suspend fun filePath(mimeDirectory: String, fileName: String): String =
        File(File(File(documentsDir, safeSegment(mediaDir)), safeSegment(mimeDirectory)),
            safeSegment(fileName)).path

    override suspend fun exists(path: String): Boolean = File(path).isFile

    private fun safeSegment(value: String): String =
        value.substringAfterLast('/').substringAfterLast('\\')
}
