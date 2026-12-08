package com.sudiplun.notes.sync

import com.sudiplun.notes.core.SecureStorage
import com.sudiplun.notes.core.SecureStorageDefaults
import com.sudiplun.notes.database.NoteSafeDatabase
import com.sudiplun.notes.database.SettingStore
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class BackupResult(val path: String? = null, val error: String? = null) {
    val isSuccess: Boolean
        get() = path != null && error == null
}

class BackupService(
    private val database: NoteSafeDatabase,
    private val secureStorage: SecureStorage,
    private val files: LocalFileSystem,
    private val archives: BackupArchives,
    val documentsDir: String,
    private val today: () -> String = {
        val date = Clock.System.todayIn(TimeZone.currentSystemDefault())
        val month = date.monthNumber.toString().padStart(2, '0')
        val day = date.dayOfMonth.toString().padStart(2, '0')
        "${date.year}$month$day"
    },
) {
    private val settings = SettingStore(database)

    suspend fun createBackup(): BackupResult {
        val backupDirName = backupDirName()
        val directory = join(documentsDir, backupDirName)
        archives.emptyDir(directory)?.let {
            return BackupResult(error = it)
        }
        dumpTables(directory)?.let {
            return BackupResult(error = it)
        }
        val zipPath = join(documentsDir, "${backupDirName}_${today()}.zip")
        archives
            .zip(
                baseDir = documentsDir,
                relativeDirs = listOf(mediaDirName(), backupDirName),
                zipPath = zipPath,
            )
            ?.let {
                return BackupResult(error = it)
            }
        return BackupResult(path = zipPath)
    }

    suspend fun readBackup(path: String): ByteArray? = files.read(path)

    suspend fun restoreBackup(zipPath: String): String? {
        archives.unzip(zipPath, documentsDir)?.let {
            return it
        }
        val error = restoreTables(join(documentsDir, backupDirName()))
        if (error == null) {
            // Restored rows were inserted directly, so they have no queued
            // change. Clearing the one-shot marker makes the next sync queue
            // them, otherwise restored notes never reach the server.
            SqlDelightSyncPreferences(database)
                .delete(SyncPreferenceKeys.PUSHED_LOCAL_CONTENT_FOR_SYNC)
        }
        return error
    }

    private suspend fun backupDirName(): String =
        secureStorage.read(SecureStorageDefaults.BACKUP_DIR) ?: DEFAULT_BACKUP_DIR

    private suspend fun mediaDirName(): String =
        secureStorage.read(SecureStorageDefaults.MEDIA_DIR) ?: LocalMediaPaths.DEFAULT_MEDIA_DIR

    private suspend fun dumpTables(directory: String): String? {
        val queries = database.notesQueries
        val tables =
            mapOf(
                "category" to
                    queries.selectAllCategories().executeAsList().map { row ->
                        row(
                            "id" to row.id,
                            "profile_id" to row.profile_id,
                            "title" to row.title,
                            "color" to row.color,
                            "position" to row.position,
                            "archived_at" to row.archived_at,
                            "at" to row.at,
                            "state" to row.state,
                            "updated_at" to row.updated_at,
                            "thumbnail" to row.thumbnail,
                        )
                    },
                "itemgroup" to
                    queries.selectAllGroups().executeAsList().map { row ->
                        row(
                            "id" to row.id,
                            "category_id" to row.category_id,
                            "title" to row.title,
                            "pinned" to row.pinned,
                            "position" to row.position,
                            "archived_at" to row.archived_at,
                            "color" to row.color,
                            "at" to row.at,
                            "updated_at" to row.updated_at,
                            "thumbnail" to row.thumbnail,
                            "data" to row.data_,
                            "state" to row.state,
                        )
                    },
                "item" to
                    queries.selectAllItems().executeAsList().map { row ->
                        row(
                            "id" to row.id,
                            "group_id" to row.group_id,
                            "text" to row.text,
                            "starred" to row.starred,
                            "pinned" to row.pinned,
                            "archived_at" to row.archived_at,
                            "type" to row.type,
                            "data" to row.data_,
                            "at" to row.at,
                            "updated_at" to row.updated_at,
                            "thumbnail" to row.thumbnail,
                            "state" to row.state,
                        )
                    },
                "setting" to
                    queries.selectAllSettings().executeAsList().map { row ->
                        row("id" to row.id, "value" to row.value_, "at" to row.at)
                    },
            )

        return runCatching {
                for ((table, rows) in tables) {
                    files.write(
                        join(directory, "$table.txt"),
                        rows.joinToString("\n").encodeToByteArray(),
                    )
                }
            }
            .exceptionOrNull()
            ?.let { it.message ?: it.toString() }
    }

    private suspend fun restoreTables(directory: String): String? =
        runCatching {
                for (table in TABLES) {
                    val bytes = files.read(join(directory, "$table.txt")) ?: continue
                    for (line in bytes.decodeToString().lineSequence()) {
                        if (line.isBlank()) continue
                        val row = Json.parseToJsonElement(line) as JsonObject
                        insertRow(table, row)
                    }
                }
            }
            .exceptionOrNull()
            ?.let { it.message ?: it.toString() }

    private fun insertRow(table: String, row: JsonObject) {
        val queries = database.notesQueries
        when (table) {
            "category" ->
                queries.insertBackupCategory(
                    id = row.require("id"),
                    profile_id = row.text("profile_id"),
                    title = row.text("title") ?: "",
                    color = row.text("color"),
                    position = row.number("position"),
                    archived_at = row.number("archived_at"),
                    at = row.number("at"),
                    state = row.number("state"),
                    updated_at = row.number("updated_at"),
                    thumbnail = row.text("thumbnail"),
                )
            "itemgroup" ->
                queries.insertBackupGroup(
                    id = row.require("id"),
                    category_id = row.text("category_id") ?: "",
                    title = row.text("title") ?: "",
                    pinned = row.number("pinned"),
                    position = row.number("position"),
                    archived_at = row.number("archived_at"),
                    color = row.text("color"),
                    at = row.number("at"),
                    updated_at = row.number("updated_at"),
                    thumbnail = row.text("thumbnail"),
                    data_ = row.text("data"),
                    state = row.number("state"),
                )
            "item" ->
                queries.insertBackupItem(
                    id = row.require("id"),
                    group_id = row.text("group_id") ?: "",
                    text = row.text("text") ?: "",
                    starred = row.number("starred"),
                    pinned = row.number("pinned"),
                    archived_at = row.number("archived_at"),
                    type = row.number("type"),
                    data_ = row.text("data"),
                    at = row.number("at"),
                    updated_at = row.number("updated_at"),
                    thumbnail = row.text("thumbnail"),
                    state = row.number("state"),
                )
            "setting" -> {
                val id = row.require("id")
                settings.put(id, row.text("value") ?: "")
            }
        }
    }

    private fun row(vararg pairs: Pair<String, Any?>): String =
        buildJsonObject {
                for ((name, value) in pairs) {
                    put(
                        name,
                        when (value) {
                            null -> JsonNull
                            is String -> JsonPrimitive(value)
                            is Long -> JsonPrimitive(value)
                            is Int -> JsonPrimitive(value)
                            is Boolean -> JsonPrimitive(value)
                            else -> JsonPrimitive(value.toString())
                        },
                    )
                }
            }
            .toString()

    private fun JsonObject.text(name: String): String? {
        val value = this[name]
        if (value == null || value is JsonNull) return null
        return (value as? JsonPrimitive)?.content
    }

    private fun JsonObject.number(name: String): Long? = text(name)?.toLongOrNull()

    private fun JsonObject.require(name: String): String =
        text(name) ?: error("the backup row has no $name")

    companion object {
        const val DEFAULT_BACKUP_DIR = "ntsbackup"

        private val TABLES = listOf("category", "itemgroup", "item", "setting")
    }
}

internal fun join(base: String, name: String): String =
    if (base.endsWith("/")) base + name else "$base/$name"
