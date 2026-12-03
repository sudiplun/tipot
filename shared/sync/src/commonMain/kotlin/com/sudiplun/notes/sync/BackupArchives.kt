package com.sudiplun.notes.sync

/**
 * The archive half of `utils/backup_restore.dart`: `archive`'s
 * `ZipFileEncoder`/`ZipDecoder` over the platform's zip support.
 *
 * Implementations return an error message (Dart's `e.toString()`) or null on
 * success, because the settings page shows the failure text.
 */
interface BackupArchives {
    /**
     * Deletes [path] recursively when it exists and recreates it empty; Dart's
     * `emptyDir`.
     */
    suspend fun emptyDir(path: String): String?

    /**
     * Zips [relativeDirs] (relative to [baseDir]) into [zipPath], the way
     * `ZipFileEncoder.addDirectory` keeps each directory's name in the archive.
     */
    suspend fun zip(baseDir: String, relativeDirs: List<String>, zipPath: String): String?

    /**
     * Extracts [zipPath] into [baseDir]. Entries outside [baseDir] are skipped
     * so a crafted archive cannot write through `..`.
     */
    suspend fun unzip(zipPath: String, baseDir: String): String?

    /** Deletes a single file; a missing file is not an error. */
    suspend fun deleteFile(path: String): String?
}
