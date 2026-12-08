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
        return AndroidSqliteDriver(NoteSafeDatabase.Schema, context, databaseName).also {
            it.configureNoteSafeDatabase()
        }
    }

    private fun adoptLegacyVersion() {
        val file = context.getDatabasePath(databaseName)
        if (!file.isFile) return
        val version = NoteSafeDatabase.Schema.version.toInt()
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { database
            ->
            // A file with notes tables but no version marker would otherwise be
            // handed to SQLiteOpenHelper as a fresh database, so it would run
            // onCreate and fail (or wipe the file). Mark it as current instead.
            val existing =
                database.version == 0 && hasNoteTables(database)
            if (existing || database.version > version) database.version = version
        }
    }

    private fun hasNoteTables(database: SQLiteDatabase): Boolean =
        database
            .rawQuery(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' " +
                    "AND name IN ('category', 'itemgroup', 'item') LIMIT 1",
                null,
            )
            .use { cursor -> cursor.moveToFirst() }
}
