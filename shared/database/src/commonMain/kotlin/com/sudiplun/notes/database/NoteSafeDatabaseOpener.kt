package com.sudiplun.notes.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver

/** The open driver together with the typed database over it. */
class OpenedDatabase(val driver: SqlDriver, val database: NoteSafeDatabase)

/**
 * Opens the database file and installs the schema on a fresh install.
 *
 * Android's driver creates the schema itself, so the version marker is already
 * written when this runs; the JVM driver does not, which is why both entry
 * points go through here.
 *
 * A file left behind by the Flutter app reports schema version 17 while this
 * module declares version 1. `Notes.sq` is a verbatim copy of the v17 columns,
 * so the existing file is reused rather than recreated; the version marker is
 * normalised by the legacy migration step (PLAN.md, Phase 2).
 */
fun openNoteSafeDatabase(factory: DatabaseDriverFactory): OpenedDatabase =
    openNoteSafeDatabase(factory.create())

/** [driver] is left open; callers own it for the process lifetime. */
fun openNoteSafeDatabase(driver: SqlDriver): OpenedDatabase {
    val version = schemaVersion(driver)
    if (version == 0L) {
        NoteSafeDatabase.Schema.create(driver).value
        writeSchemaVersion(driver, NoteSafeDatabase.Schema.version)
    } else if (version > NoteSafeDatabase.Schema.version) {
        // The Flutter file (v17) matches these columns; adopt it by
        // normalising the marker so later migrations apply from here.
        writeSchemaVersion(driver, NoteSafeDatabase.Schema.version)
    }
    return OpenedDatabase(driver, NoteSafeDatabase(driver))
}

/** SQLite's `PRAGMA user_version`, which is 0 for a brand-new file. */
fun schemaVersion(driver: SqlDriver): Long = driver.executeQuery(
    identifier = null,
    sql = "PRAGMA user_version",
    mapper = { cursor ->
        val present = cursor.next().value
        QueryResult.Value(if (present) cursor.getLong(0) ?: 0L else 0L)
    },
    parameters = 0,
).value

internal fun writeSchemaVersion(driver: SqlDriver, version: Long) {
    driver.execute(null, "PRAGMA user_version = $version", 0)
}
