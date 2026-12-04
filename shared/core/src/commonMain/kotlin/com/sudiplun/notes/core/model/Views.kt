package com.sudiplun.notes.core.model

data class CategoryGroup(
    val id: String,
    val type: String,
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
