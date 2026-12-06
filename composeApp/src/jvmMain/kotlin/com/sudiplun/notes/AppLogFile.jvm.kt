package com.sudiplun.notes

import java.io.File

actual class AppLogFile actual constructor(private val dir: String) {
    private val file: File
        get() = File(dir, "app_logs.txt")

    actual fun appendLine(line: String) {
        runCatching {
            val target = file
            target.parentFile?.mkdirs()
            if (target.exists() && target.length() > 1024L * 1024L) {
                val old = File(dir, "app_logs.txt.old")
                if (old.exists()) old.delete()
                target.renameTo(old)
            }
            target.appendText("$line\n")
        }
    }

    actual fun readLines(): List<String> =
        runCatching {
                val target = file
                if (!target.exists()) emptyList() else target.readLines()
            }
            .getOrDefault(emptyList())

    actual fun clear() {
        runCatching {
            val target = file
            if (target.exists()) target.writeText("")
        }
    }
}
