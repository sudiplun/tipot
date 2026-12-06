package com.sudiplun.notes.sync

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class AndroidBackupArchives : BackupArchives {
    override suspend fun emptyDir(path: String): String? =
        runCatching {
                val dir = File(path)
                if (dir.exists()) dir.deleteRecursively()
                dir.mkdirs()
                if (!dir.isDirectory) error("Could not create $path")
            }
            .exceptionOrNull()
            ?.let { it.message ?: it.toString() }

    override suspend fun zip(
        baseDir: String,
        relativeDirs: List<String>,
        zipPath: String,
    ): String? =
        runCatching {
                val base = File(baseDir)
                File(zipPath).parentFile?.mkdirs()
                ZipOutputStream(File(zipPath).outputStream().buffered()).use { out ->
                    for (relative in relativeDirs) {
                        val dir = File(base, relative)
                        if (!dir.isDirectory) continue
                        dir.walkTopDown()
                            .filter { it.isFile }
                            .forEach { file ->
                                val name = file.relativeTo(base).invariantSeparatorsPath
                                out.putNextEntry(ZipEntry(name))
                                file.inputStream().use { it.copyTo(out) }
                                out.closeEntry()
                            }
                    }
                }
            }
            .exceptionOrNull()
            ?.let { it.message ?: it.toString() }

    override suspend fun unzip(zipPath: String, baseDir: String): String? =
        runCatching {
                val base = File(baseDir).canonicalFile
                ZipInputStream(File(zipPath).inputStream().buffered()).use { input ->
                    var entry: ZipEntry? = input.nextEntry
                    while (entry != null) {
                        val target = File(base, entry.name).canonicalFile
                        if (
                            target.path == base.path ||
                                target.path.startsWith(base.path + File.separator)
                        ) {
                            if (entry.isDirectory) {
                                target.mkdirs()
                            } else {
                                target.parentFile?.mkdirs()
                                target.outputStream().buffered().use { input.copyTo(it) }
                            }
                        }
                        input.closeEntry()
                        entry = input.nextEntry
                    }
                }
            }
            .exceptionOrNull()
            ?.let { it.message ?: it.toString() }

    override suspend fun deleteFile(path: String): String? =
        runCatching {
                val file = File(path)
                if (file.exists()) file.delete()
            }
            .exceptionOrNull()
            ?.let { it.message ?: it.toString() }
}
