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
        // [JdbcSqliteDriver.IN_MEMORY] is already a full URL; prefixing it
        // again (`jdbc:sqlite:jdbc:sqlite:`) makes every "in-memory" test
        // share one file database instead of starting clean.
        val url = if (path == JdbcSqliteDriver.IN_MEMORY) path else "jdbc:sqlite:$path"
        val driver = JdbcSqliteDriver(url)
        driver.configureNoteSafeDatabase()
        return driver
    }

    companion object {
        fun defaultPath(): String {
            val home = System.getProperty("user.home") ?: "."
            return "$home/.local/share/notesafe/notetoself.db"
        }
    }
}
