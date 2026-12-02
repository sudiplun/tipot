package com.sudiplun.notes.database

import com.sudiplun.notes.core.SyncChangeTask
import com.sudiplun.notes.core.model.Change as CoreChange

/**
 * Typed access to the `change` sync queue.
 *
 * Port of the persistence half of `lib/models/model_change.dart`: the Dart
 * model combined row CRUD and the task state machine; here the state machine
 * lives in `shared:core` ([com.sudiplun.notes.core.SyncStateMachine]) and this
 * class only owns SQL.
 *
 * Change ids keep the Dart `"<userId>|<rowId>"` format.
 */
class ChangeQueue(private val database: NoteSafeDatabase) {
    private val queries get() = database.notesQueries

    fun all(): List<CoreChange> =
        queries.selectAllChanges().executeAsList().map { it.toModel() }

    fun get(id: String): CoreChange? =
        queries.selectChangeById(id).executeAsOneOrNull()?.toModel()

    fun count(): Long = queries.countChanges().executeAsOne()

    fun byType(type: SyncChangeTask): List<CoreChange> =
        queries.selectChangesByType(type.value.toLong()).executeAsList().map { it.toModel() }

    fun byTypes(types: Collection<SyncChangeTask>): List<CoreChange> {
        if (types.isEmpty()) return emptyList()
        return queries.selectChangesByTypes(types.map { it.value.toLong() })
            .executeAsList()
            .map { it.toModel() }
    }

    fun forTable(table: String, limit: Long = Long.MAX_VALUE): List<CoreChange> =
        queries.selectChangesForTable(table, limit).executeAsList().map { it.toModel() }

    fun forTableAndTypes(
        table: String,
        types: Collection<SyncChangeTask>,
        limit: Long = Long.MAX_VALUE,
    ): List<CoreChange> {
        if (types.isEmpty()) return emptyList()
        return queries.selectChangesForTableAndTypes(
            table,
            types.map { it.value.toLong() },
            limit,
        ).executeAsList().map { it.toModel() }
    }

    /** Dart `ModelChange.upcert()`: insert when absent, otherwise replace all fields. */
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

    private fun Change.toModel() = CoreChange(
        id = id,
        name = name,
        data = data_,
        type = type.toInt(),
        thumbnail = thumbnail,
        map = map,
    )
}
