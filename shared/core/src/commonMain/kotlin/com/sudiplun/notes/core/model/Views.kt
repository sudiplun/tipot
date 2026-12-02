package com.sudiplun.notes.core.model

/**
 * View models without a backing table, ported from
 * model_category_group.dart and model_search_item.dart.
 */
data class CategoryGroup(
    val id: String,
    val type: String, // "category" or "group"
    val category: Category? = null,
    val group: Group? = null,
    val position: Int,
    val title: String,
    val color: String,
    val thumbnail: ByteArray? = null,
)

data class SearchItem(
    val item: Item,
    val group: Group? = null,
    val category: Category? = null,
)
