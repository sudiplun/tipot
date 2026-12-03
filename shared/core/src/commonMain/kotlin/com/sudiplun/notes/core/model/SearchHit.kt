package com.sudiplun.notes.core.model

/**
 * Port of `ModelSearchItem`: one search result together with the labels of
 * the group and category it belongs to (`page_search` shows them above the
 * note, and hides the hidden `DND` category).
 */
data class SearchHit(
    val item: Item,
    val group: Group?,
    val category: Category?,
) {
    /** An archived note or one whose group is in the trash: the row is inert. */
    val isTrashed: Boolean
        get() = item.archivedAt > 0 || (group?.archivedAt ?: 0) > 0

    /**
     * `_buildCategoryGroupHeader`: `Category <separator> Group`, with the
     * hidden `DND` category dropped. A missing group or category (a row whose
     * parent has not arrived yet) contributes nothing.
     */
    fun header(separator: String): String = listOfNotNull(
        category?.title?.takeIf { it.isNotEmpty() && it != DND },
        group?.title?.takeIf { it.isNotEmpty() },
    ).joinToString(separator)

    companion object {
        /** `ModelCategory.getDND`'s fixed title, never shown to the user. */
        const val DND = "DND"
    }
}
