package com.sudiplun.notes.database

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File

/**
 * JVM Desktop driver. [path] may be a file path or [JdbcSqliteDriver.IN_MEMORY]
 * (the latter is used by tests).
 */
class JvmDriverFactory(private val path: String = defaultPath()) : DatabaseDriverFactory {
    override fun create(): SqlDriver {
        if (path != JdbcSqliteDriver.IN_MEMORY) {
            File(path.substringBefore('?')).parentFile?.mkdirs()
        }
        val driver = JdbcSqliteDriver("jdbc:sqlite:$path")
        // Match the Flutter onConfigure hook.
        driver.execute(null, "PRAGMA foreign_keys = ON", 0)
        return driver
    }

    companion object {
        fun defaultPath(): String {
            val home = System.getProperty("user.home") ?: "."
            return "$home/.local/share/notesafe/notetoself.db"
        }
    }
}
