package com.sudiplun.notes.database

import app.cash.sqldelight.db.SqlDriver

/**
 * Platform entry points construct the driver; shared code only needs this
 * interface so the same repository layer runs on Android and JVM Desktop.
 */
interface DatabaseDriverFactory {
    fun create(): SqlDriver
}
