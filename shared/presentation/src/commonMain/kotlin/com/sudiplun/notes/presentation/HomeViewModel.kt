package com.sudiplun.notes.presentation

import com.sudiplun.notes.core.model.Category
import com.sudiplun.notes.sync.SyncEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * First slice of the MVI layer that replaces the Flutter pages' direct calls to
 * Supabase/StorageSqlite. The UI observes [state] only.
 */
data class HomeUiState(
    val categories: List<Category> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)

interface CategorySource {
    suspend fun loadCategories(): List<Category>
}

class HomeViewModel(
    private val categories: CategorySource,
    private val sync: SyncEngine,
) {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    fun setCategories(items: List<Category>) {
        _state.update { it.copy(categories = items, loading = false, error = null) }
    }

    suspend fun refresh() {
        _state.update { it.copy(loading = true, error = null) }
        runCatching { categories.loadCategories() }
            .onSuccess { setCategories(it) }
            .onFailure { t -> _state.update { it.copy(loading = false, error = t.message) } }
    }

    suspend fun syncNow() = sync.triggerSync()
}
