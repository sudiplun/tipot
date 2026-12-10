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

        version == 0L && hasNoteTables(driver) -> writeSchemaVersion(driver, current)
        version == 0L -> {
            NoteSafeDatabase.Schema.create(driver).value
            writeSchemaVersion(driver, current)
        }
        version < current -> {
            NoteSafeDatabase.Schema.migrate(driver, version, current).value
            writeSchemaVersion(driver, current)
        }

        else -> writeSchemaVersion(driver, current)
    }
    return OpenedDatabase(driver, NoteSafeDatabase(driver))
}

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
