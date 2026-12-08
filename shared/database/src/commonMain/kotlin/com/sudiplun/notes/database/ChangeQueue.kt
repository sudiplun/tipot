package com.sudiplun.notes.database

import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.core.SyncState
import com.sudiplun.notes.core.model.Change as CoreChange

/** One row-state plus change-queue update produced by a finished push step. */
data class ChangeAdvance(
    val id: String,
    val table: String,
    val rowId: String,
    /** The change's next type, or `null` when it is finished and must be deleted. */
    val nextType: SyncChangeTask?,
    val nextState: SyncState,
)

data class RowStateUpdate(val table: String, val rowId: String, val state: SyncState)

class ChangeQueue(private val database: NoteSafeDatabase) {
    private val queries
        get() = database.notesQueries

    fun all(): List<CoreChange> = queries.selectAllChanges().executeAsList().map { it.toModel() }

    fun get(id: String): CoreChange? = queries.selectChangeById(id).executeAsOneOrNull()?.toModel()

    fun count(): Long = queries.countChanges().executeAsOne()

    fun byType(type: SyncChangeTask): List<CoreChange> =
        queries.selectChangesByType(type.value.toLong()).executeAsList().map { it.toModel() }

    fun byTypes(types: Collection<SyncChangeTask>): List<CoreChange> {
        if (types.isEmpty()) return emptyList()
        return queries.selectChangesByTypes(types.map { it.value.toLong() }).executeAsList().map {
            it.toModel()
        }
    }

    fun forTable(table: String, limit: Long = Long.MAX_VALUE): List<CoreChange> =
        queries.selectChangesForTable(table, limit).executeAsList().map { it.toModel() }

    fun forTableAndTypes(
        table: String,
        types: Collection<SyncChangeTask>,
        limit: Long = Long.MAX_VALUE,
    ): List<CoreChange> {
        if (types.isEmpty()) return emptyList()
        return queries
            .selectChangesForTableAndTypes(table, types.map { it.value.toLong() }, limit)
            .executeAsList()
            .map { it.toModel() }
    }

    /** [upcert] for a whole batch, in one transaction instead of one per row. */
    fun upcertAll(changes: List<CoreChange>) {
        if (changes.isEmpty()) return
        database.transaction { changes.forEach(::upcert) }
    }

    fun setRowStates(updates: List<RowStateUpdate>) {
        if (updates.isEmpty()) return
        database.transaction {
            for (update in updates) {
                if (update.rowId.isEmpty()) continue
                val value = update.state.value.toLong()
                when (update.table) {
                    "category" -> queries.updateCategoryState(value, update.rowId)
                    "itemgroup" -> queries.updateGroupState(value, update.rowId)
                    "item" -> queries.updateItemState(value, update.rowId)
                }
            }
        }
    }

    /** Applies a push's row states and change types in a single transaction. */
    fun advanceAll(advances: List<ChangeAdvance>) {
        if (advances.isEmpty()) return
        database.transaction {
            for (advance in advances) {
                if (advance.rowId.isNotEmpty()) {
                    val value = advance.nextState.value.toLong()
                    when (advance.table) {
                        "category" -> queries.updateCategoryState(value, advance.rowId)
                        "itemgroup" -> queries.updateGroupState(value, advance.rowId)
                        "item" -> queries.updateItemState(value, advance.rowId)
                    }
                }
                val next = advance.nextType
                if (next == null) {
                    queries.deleteChange(advance.id)
                } else {
                    queries.updateChangeType(next.value.toLong(), advance.id)
                }
            }
        }
    }

    fun upcert(change: CoreChange) {
        if (queries.selectChangeById(change.id).executeAsOneOrNull() == null) {
            queries.insertChange(
                id = change.id,
                name = change.name,
                data_ = change.data,
                type = change.type.toLong(),
                thumbnail = change.thumbnail,
                map = change.map,
            )
        } else {
            queries.updateChange(
                name = change.name,
                data_ = change.data,
                type = change.type.toLong(),
                thumbnail = change.thumbnail,
                map = change.map,
                id = change.id,
            )
        }
    }

    fun updateType(id: String, type: SyncChangeTask) =
        queries.updateChangeType(type.value.toLong(), id)

    fun delete(id: String) = queries.deleteChange(id)

    private fun Change.toModel() =
        CoreChange(
            id = id,
            name = name,
            data = data_,
            type = type.toInt(),
            thumbnail = thumbnail,
            map = map,
        )
}
