package com.sudiplun.notes.sync

interface BackupArchives {
    suspend fun emptyDir(path: String): String?

    suspend fun zip(baseDir: String, relativeDirs: List<String>, zipPath: String): String?

    suspend fun unzip(zipPath: String, baseDir: String): String?

    suspend fun deleteFile(path: String): String?
}
