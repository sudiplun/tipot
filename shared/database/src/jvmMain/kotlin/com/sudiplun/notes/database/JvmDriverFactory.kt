package com.sudiplun.notes.database

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import java.io.File

class JvmDriverFactory(private val path: String = defaultPath()) : DatabaseDriverFactory {
    override fun create(): SqlDriver {
        if (path != JdbcSqliteDriver.IN_MEMORY) {
            File(path.substringBefore('?')).parentFile?.mkdirs()
        }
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
