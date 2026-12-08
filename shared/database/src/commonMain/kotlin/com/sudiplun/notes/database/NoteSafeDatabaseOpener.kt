package com.sudiplun.notes.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver

class OpenedDatabase(val driver: SqlDriver, val database: NoteSafeDatabase)

fun openNoteSafeDatabase(factory: DatabaseDriverFactory): OpenedDatabase =
    openNoteSafeDatabase(factory.create())

fun openNoteSafeDatabase(driver: SqlDriver): OpenedDatabase {
    val current = NoteSafeDatabase.Schema.version
    val version = schemaVersion(driver)
    when {
        version == current -> Unit
        // A file that already holds the notes tables must never be recreated,
        // even when its version marker is missing (a build that did not write
        // it, or a Flutter file). Recreating would fail on the existing tables
        // or, with a destructive schema, drop every note. Adopt it instead.
        version == 0L && hasNoteTables(driver) -> writeSchemaVersion(driver, current)
        version == 0L -> {
            NoteSafeDatabase.Schema.create(driver).value
            writeSchemaVersion(driver, current)
        }
        version < current -> {
            NoteSafeDatabase.Schema.migrate(driver, version, current).value
            writeSchemaVersion(driver, current)
        }
        // A marker from an older app (the Flutter file reports v17 while this
        // module declares v1) already carries these columns; adopt it so the
        // file is not treated as a downgrade.
        else -> writeSchemaVersion(driver, current)
    }
    return OpenedDatabase(driver, NoteSafeDatabase(driver))
}

/** True when [driver] already points at a database carrying the notes tables. */
fun hasNoteTables(driver: SqlDriver): Boolean {
    var present = false
    driver
        .executeQuery(
            identifier = null,
            sql =
                "SELECT 1 FROM sqlite_master WHERE type = 'table' " +
                    "AND name IN ('category', 'itemgroup', 'item') LIMIT 1",
            mapper = { cursor ->
                present = cursor.next().value
                QueryResult.Value(present)
            },
            parameters = 0,
        )
        .value
    return present
}

fun schemaVersion(driver: SqlDriver): Long =
    driver
        .executeQuery(
            identifier = null,
            sql = "PRAGMA user_version",
            mapper = { cursor ->
                val present = cursor.next().value
                QueryResult.Value(if (present) cursor.getLong(0) ?: 0L else 0L)
            },
            parameters = 0,
        )
        .value

internal fun writeSchemaVersion(driver: SqlDriver, version: Long) {
    driver.execute(null, "PRAGMA user_version = $version", 0)
}
