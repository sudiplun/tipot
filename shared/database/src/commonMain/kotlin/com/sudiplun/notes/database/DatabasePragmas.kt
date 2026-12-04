package com.sudiplun.notes.database

import app.cash.sqldelight.db.SqlDriver

internal fun SqlDriver.configureNoteSafeDatabase() {
    execute(null, "PRAGMA foreign_keys = ON", 0)
    execute(null, "PRAGMA journal_mode = WAL", 0)
    execute(null, "PRAGMA busy_timeout = 5000", 0)
}
