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
            .also { driver ->
                driver.execute(null, "PRAGMA foreign_keys = ON", 0)
            }
    }

    /**
     * A file written by the Flutter app (same `applicationId`, so the same
     * `filesDir`) reports schema version 17 while this module declares
     * version 1. `Notes.sq` is the v17 column set, so the file is adopted by
     * lowering the marker; otherwise SQLiteOpenHelper refuses to open it as a
     * downgrade. A file older than v17 still needs the legacy migration
     * step (PLAN.md, Phase 2).
     */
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
