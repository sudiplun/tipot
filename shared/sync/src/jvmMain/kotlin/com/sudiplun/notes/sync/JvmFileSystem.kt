package com.sudiplun.notes.sync

import java.io.File

/**
 * JVM Desktop `LocalFileSystem`.
 *
 * Files live under `documentsDir/<mediaDir>/<mimeDirectory>/`; only the final
 * path is computed by [JvmMediaPaths]. Writes create the parent directory the
 * way Dart's `checkAndCreateDirectory` does.
 */
class JvmFileSystem : LocalFileSystem {

    override suspend fun read(path: String): ByteArray? {
        val file = File(path)
        if (!file.isFile) return null
        return runCatching { file.readBytes() }.getOrNull()
    }

    override suspend fun write(path: String, bytes: ByteArray) {
        val file = File(path)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
    }

    override suspend fun exists(path: String): Boolean = File(path).isFile

    override suspend fun delete(path: String) {
        File(path).delete()
    }
}
