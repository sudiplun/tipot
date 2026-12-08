package com.sudiplun.notes.database

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.sudiplun.notes.core.FtsBackend

class FtsManager(private val driver: SqlDriver) {
    fun ensureBackend(): FtsBackend {
        // Probe the full definition, not just the module: SQLite builds that
        // ship fts5 without the trigram tokenizer (older Android system
        // SQLite) would otherwise throw while the database is being opened.
        if (supports("fts5", "x, tokenize=trigram") && runCatching { createFts5() }.isSuccess) {
            return FtsBackend.FTS5
        }
        if (supports("fts4", "x, tokenize=unicode61") && runCatching { createFts4() }.isSuccess) {
            return FtsBackend.FTS4
        }
        // Search must never stop the notes from opening.
        runCatching { dropAll() }
        return FtsBackend.PLAIN
    }

    fun search(
        backend: FtsBackend,
        matchExpression: String,
        limit: Long,
        offset: Long,
    ): List<String> {
        val table =
            when (backend) {
                FtsBackend.FTS5 -> "item_fts5"
                FtsBackend.FTS4 -> "item_fts"
                FtsBackend.PLAIN -> return emptyList()
            }
        val sql =
            """
            SELECT item.id FROM item
            JOIN $table ON item.id = $table.id
            WHERE $table MATCH ?
            ORDER BY item.at DESC LIMIT ? OFFSET ?
            """
                .trimIndent()
        val out = mutableListOf<String>()
        driver.executeQuery(
            identifier = null,
            sql = sql,
            mapper = { cursor ->
                while (cursor.next().value) out += cursor.getString(0) ?: ""
                QueryResult.Value(out)
            },
            parameters = 3,
        ) {
            bindString(0, matchExpression)
            bindLong(1, limit)
            bindLong(2, offset)
        }
        return out
    }

    fun matchExpression(backend: FtsBackend, tokens: List<String>): String =
        when (backend) {
            FtsBackend.FTS5 -> tokens.joinToString(" ")
            FtsBackend.FTS4 -> tokens.joinToString(" ") { "$it*" }
            FtsBackend.PLAIN -> "%${tokens.joinToString(" ")}%"
        }

    private fun supports(module: String, definition: String = "x"): Boolean {
        val probe = "temp.__${module}_probe"
        return try {
            driver.execute(null, "CREATE VIRTUAL TABLE $probe USING $module($definition)", 0)
            driver.execute(null, "DROP TABLE IF EXISTS $probe", 0)
            true
        } catch (t: Throwable) {
            false
        }
    }

    private fun dropAll() {
        dropTriggers()
        for (t in listOf("item_fts5", "item_fts", "item_fts_plain")) {
            try {
                driver.execute(null, "DROP TABLE IF EXISTS $t", 0)
            } catch (_: Throwable) {}
        }
    }

    private fun dropTriggers() {
        for (t in listOf("item_ai", "item_au", "item_ad", "item_bd", "item_bu")) {
            driver.execute(null, "DROP TRIGGER IF EXISTS $t", 0)
        }
    }

    private fun createFts5() {
        if (tableExists("item_fts5") && triggersExist()) return
        dropAll()
        driver.execute(
            null,
            """CREATE VIRTUAL TABLE item_fts5 USING fts5(
                 content="item", id UNINDEXED, text, tokenize=trigram
               )""",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO item_fts5(rowid, id, text) SELECT rowid, id, text FROM item WHERE text IS NOT NULL",
            0,
        )
        driver.execute(null, "INSERT INTO item_fts5(item_fts5) VALUES('optimize')", 0)
        driver.execute(
            null,
            """
            CREATE TRIGGER item_ai AFTER INSERT ON item BEGIN
              INSERT INTO item_fts5(rowid, id, text) VALUES (new.rowid, new.id, new.text);
            END
            """
                .trimIndent(),
            0,
        )
        driver.execute(
            null,
            """
            CREATE TRIGGER item_bd BEFORE DELETE ON item BEGIN
              INSERT INTO item_fts5(item_fts5, rowid, id, text) VALUES ('delete', old.rowid, old.id, old.text);
            END
            """
                .trimIndent(),
            0,
        )
        driver.execute(
            null,
            """
            CREATE TRIGGER item_bu BEFORE UPDATE ON item WHEN old.text IS NOT new.text BEGIN
              INSERT INTO item_fts5(item_fts5, rowid, id, text) VALUES ('delete', old.rowid, old.id, old.text);
            END
            """
                .trimIndent(),
            0,
        )
        driver.execute(
            null,
            """
            CREATE TRIGGER item_au AFTER UPDATE ON item WHEN old.text IS NOT new.text BEGIN
              INSERT INTO item_fts5(rowid, id, text) VALUES (new.rowid, new.id, new.text);
            END
            """
                .trimIndent(),
            0,
        )
    }

    private fun createFts4() {
        if (tableExists("item_fts") && triggersExist()) return
        dropAll()
        driver.execute(
            null,
            """CREATE VIRTUAL TABLE item_fts USING fts4(
                 content="item", id, text, tokenize=unicode61
               )""",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO item_fts(docid, id, text) SELECT rowid, id, text FROM item WHERE text IS NOT NULL",
            0,
        )
        driver.execute(null, "INSERT INTO item_fts(item_fts) VALUES('optimize')", 0)
        driver.execute(
            null,
            """
            CREATE TRIGGER item_ai AFTER INSERT ON item BEGIN
              INSERT INTO item_fts(docid, id, text) VALUES (new.rowid, new.id, new.text);
            END
            """
                .trimIndent(),
            0,
        )
        driver.execute(
            null,
            """
            CREATE TRIGGER item_bd BEFORE DELETE ON item BEGIN
              DELETE FROM item_fts WHERE docid = old.rowid;
            END
            """
                .trimIndent(),
            0,
        )
        driver.execute(
            null,
            """
            CREATE TRIGGER item_bu BEFORE UPDATE ON item WHEN old.text IS NOT new.text BEGIN
              DELETE FROM item_fts WHERE docid = old.rowid;
            END
            """
                .trimIndent(),
            0,
        )
        driver.execute(
            null,
            """
            CREATE TRIGGER item_au AFTER UPDATE ON item WHEN old.text IS NOT new.text BEGIN
              INSERT INTO item_fts(docid, id, text) VALUES (new.rowid, new.id, new.text);
            END
            """
                .trimIndent(),
            0,
        )
    }

    private fun tableExists(name: String): Boolean {
        var found = false
        driver.executeQuery(
            null,
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
            { cursor ->
                found = cursor.next().value
                QueryResult.Value(found)
            },
            1,
        ) {
            bindString(0, name)
        }
        return found
    }

    private fun triggersExist(): Boolean {
        var count = 0L
        driver.executeQuery(
            null,
            "SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name IN ('item_ai','item_bd','item_bu','item_au')",
            { cursor ->
                if (cursor.next().value) count = cursor.getLong(0) ?: 0
                QueryResult.Value(count)
            },
            0,
        )
        return count == 4L
    }
}
