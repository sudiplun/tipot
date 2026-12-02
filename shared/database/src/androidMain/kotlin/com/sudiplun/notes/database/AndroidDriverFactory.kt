package com.sudiplun.notes.database

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

class AndroidDriverFactory(
    private val context: Context,
    private val databaseName: String = "notetoself.db",
) : DatabaseDriverFactory {
    override fun create(): SqlDriver =
        AndroidSqliteDriver(NoteSafeDatabase.Schema, context, databaseName)
            .also { driver ->
                driver.execute(null, "PRAGMA foreign_keys = ON", 0)
            }
}
