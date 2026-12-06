package com.sudiplun.notes.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver

class OpenedDatabase(val driver: SqlDriver, val database: NoteSafeDatabase)

fun openNoteSafeDatabase(factory: DatabaseDriverFactory): OpenedDatabase =
    openNoteSafeDatabase(factory.create())

fun openNoteSafeDatabase(driver: SqlDriver): OpenedDatabase {
    val version = schemaVersion(driver)
    if (version == 0L) {
        NoteSafeDatabase.Schema.create(driver).value
        writeSchemaVersion(driver, NoteSafeDatabase.Schema.version)
    } else if (version > NoteSafeDatabase.Schema.version) {
        writeSchemaVersion(driver, NoteSafeDatabase.Schema.version)
    }
    return OpenedDatabase(driver, NoteSafeDatabase(driver))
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
