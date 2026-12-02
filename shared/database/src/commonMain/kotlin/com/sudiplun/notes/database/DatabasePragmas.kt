package com.sudiplun.notes.database

import app.cash.sqldelight.db.SqlDriver

/**
 * Pragmas the Flutter `onConfigure` hook set (foreign keys), plus two the port
 * needs: Flutter ran the database on one isolate, while here the sync writer
 * and the UI's Flow queries reach the same file from different threads. WAL
 * lets a reader and a writer share the file, and `busy_timeout` makes the
 * losing side wait for the lock instead of failing with `SQLITE_BUSY`.
 */
internal fun SqlDriver.configureNoteSafeDatabase() {
    execute(null, "PRAGMA foreign_keys = ON", 0)
    execute(null, "PRAGMA journal_mode = WAL", 0)
    execute(null, "PRAGMA busy_timeout = 5000", 0)
}
