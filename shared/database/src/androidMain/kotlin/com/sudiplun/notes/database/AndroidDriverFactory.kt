package com.sudiplun.notes.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

class AndroidDriverFactory(
    private val context: Context,
    private val databaseName: String = "notetoself.db",
) : DatabaseDriverFactory {
    override fun create(): SqlDriver {
        adoptLegacyVersion()
        return AndroidSqliteDriver(NoteSafeDatabase.Schema, context, databaseName)
            .also { it.configureNoteSafeDatabase() }
    }

    private fun adoptLegacyVersion() {
        val file = context.getDatabasePath(databaseName)
        if (!file.isFile) return
        val version = NoteSafeDatabase.Schema.version.toInt()
        SQLiteDatabase.openDatabase(
            file.path,
            null,
            SQLiteDatabase.OPEN_READWRITE,
        ).use { database ->
            if (database.version > version) database.version = version
        }
    }
}
