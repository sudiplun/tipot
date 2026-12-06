package com.sudiplun.notes.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver

internal fun SqlDriver.configureNoteSafeDatabase() {
    execute(null, "PRAGMA foreign_keys = ON", 0)
    executeQuery(null, "PRAGMA journal_mode = WAL", { QueryResult.Unit }, 0)
    executeQuery(null, "PRAGMA busy_timeout = 5000", { QueryResult.Unit }, 0)
}
