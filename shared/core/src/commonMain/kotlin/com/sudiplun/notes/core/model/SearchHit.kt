package com.sudiplun.notes.core.model

data class SearchHit(val item: Item, val group: Group?, val category: Category?) {
    val isTrashed: Boolean
        get() = item.archivedAt > 0 || (group?.archivedAt ?: 0) > 0

    fun header(separator: String): String =
        listOfNotNull(
                category?.title?.takeIf { it.isNotEmpty() && it != DND },
                group?.title?.takeIf { it.isNotEmpty() },
            )
            .joinToString(separator)

    companion object {
        const val DND = "DND"
    }
}
