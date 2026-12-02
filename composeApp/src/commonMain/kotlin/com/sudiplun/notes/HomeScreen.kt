package com.sudiplun.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.sudiplun.notes.core.model.Category
import com.sudiplun.notes.core.model.Group
import com.sudiplun.notes.core.model.Item
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.addCategoryTitle
import com.sudiplun.notes.resources.addGroupTitle
import com.sudiplun.notes.resources.addNoteHint
import com.sudiplun.notes.resources.addNoteTooltip
import com.sudiplun.notes.resources.cancelButtonLabel
import com.sudiplun.notes.resources.categoryTitleHint
import com.sudiplun.notes.resources.deleteGroupButtonLabel
import com.sudiplun.notes.resources.editNoteTooltip
import com.sudiplun.notes.resources.emptyHomePageMessage
import com.sudiplun.notes.resources.groupTitleHint
import com.sudiplun.notes.resources.noteTypeEmpty
import com.sudiplun.notes.resources.okButtonLabel
import com.sudiplun.notes.resources.signOutButtonLabel
import com.sudiplun.notes.sync.NotesStore
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private sealed interface HomeLevel {
    data object Categories : HomeLevel
    data class Groups(val category: Category) : HomeLevel
    data class Items(val category: Category, val group: Group) : HomeLevel
}

private sealed interface HomeDialog {
    data object Category : HomeDialog
    data object Group : HomeDialog
    data object Item : HomeDialog
}

private fun HomeLevel.parent(): HomeLevel = when (this) {
    HomeLevel.Categories -> this
    is HomeLevel.Groups -> HomeLevel.Categories
    is HomeLevel.Items -> HomeLevel.Groups(category)
}

private fun HomeLevel.title(): String? = when (this) {
    HomeLevel.Categories -> null
    is HomeLevel.Groups -> category.title
    is HomeLevel.Items -> group.title
}

/**
 * The home pages replaced by this screen in Flutter: categories, groups and
 * the notes inside a group, with the add dialogs from `page_categories_add`,
 * `page_categories_groups_add` and the note editor's create action.
 *
 * Everything reads [NotesStore], so a note created here is stored locally and
 * queued for the sync engine. Editing, media notes, search, archive and the
 * DND/recent views are the rest of Phase 5 and are not here yet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    notes: NotesStore?,
    onSignOut: (() -> Unit)? = null,
) {
    var level by remember(notes) { mutableStateOf<HomeLevel>(HomeLevel.Categories) }
    var dialog by remember { mutableStateOf<HomeDialog?>(null) }
    var editing by remember { mutableStateOf<Item?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // The lists observe SQLDelight, so a row written by a local edit, a synced
    // fetch or Realtime appears without a manual reload.
    val categoryId = (level as? HomeLevel.Groups)?.category?.id
    val groupId = (level as? HomeLevel.Items)?.group?.id
    val categoriesFlow = remember(notes) {
        notes?.categoriesFlow() ?: flowOf(emptyList())
    }
    val groupsFlow = remember(notes, categoryId) {
        categoryId?.let { notes?.groupsFlow(it) } ?: flowOf(emptyList())
    }
    val itemsFlow = remember(notes, groupId) {
        groupId?.let { notes?.itemsFlow(it) } ?: flowOf(emptyList())
    }
    val categories by categoriesFlow.collectAsState(emptyList())
    val groups by groupsFlow.collectAsState(emptyList())
    val items by itemsFlow.collectAsState(emptyList())

    fun mutate(block: suspend (NotesStore) -> Unit) {
        val store = notes ?: return
        scope.launch {
            runCatching { block(store) }
                .onSuccess {
                    dialog = null
                    editing = null
                    error = null
                }
                .onFailure { error = it.message ?: it.toString() }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(level.title() ?: "Note Safe") },
                navigationIcon = {
                    if (level != HomeLevel.Categories) {
                        TextButton(onClick = { level = level.parent() }) {
                            Text("←", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                },
                actions = {
                    if (onSignOut != null) {
                        TextButton(onClick = onSignOut) {
                            Text(stringResource(Res.string.signOutButtonLabel))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (notes != null) {
                FloatingActionButton(
                    onClick = {
                        dialog = when (level) {
                            HomeLevel.Categories -> HomeDialog.Category
                            is HomeLevel.Groups -> HomeDialog.Group
                            is HomeLevel.Items -> HomeDialog.Item
                        }
                    },
                ) {
                    Text("+", style = MaterialTheme.typography.headlineSmall)
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            error?.let { message ->
                Text(
                    message,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            when (val current = level) {
                HomeLevel.Categories -> CategoryList(categories) { category ->
                    level = HomeLevel.Groups(category)
                }
                is HomeLevel.Groups -> GroupList(groups) { group ->
                    level = HomeLevel.Items(current.category, group)
                }
                is HomeLevel.Items -> NoteList(items) { editing = it }
            }
        }
    }

    when (dialog) {
        HomeDialog.Category -> TextInputDialog(
            title = stringResource(Res.string.addCategoryTitle),
            hint = stringResource(Res.string.categoryTitleHint),
            onDismiss = { dialog = null },
            onConfirm = { title -> mutate { it.createCategory(title) } },
        )
        HomeDialog.Group -> {
            val category = (level as? HomeLevel.Groups)?.category
            if (category != null) {
                TextInputDialog(
                    title = stringResource(Res.string.addGroupTitle),
                    hint = stringResource(Res.string.groupTitleHint),
                    onDismiss = { dialog = null },
                    onConfirm = { title ->
                        mutate { it.createGroup(category.id!!, title) }
                    },
                )
            }
        }
        HomeDialog.Item -> {
            val group = (level as? HomeLevel.Items)?.group
            if (group != null) {
                TextInputDialog(
                    title = stringResource(Res.string.addNoteTooltip),
                    hint = stringResource(Res.string.addNoteHint),
                    onDismiss = { dialog = null },
                    onConfirm = { text -> mutate { it.createItem(group.id!!, text) } },
                )
            }
        }
        null -> {}
    }

    editing?.let { item ->
        NoteEditorDialog(
            item = item,
            onDismiss = { editing = null },
            onSave = { text -> mutate { it.updateItem(item.id!!, text) } },
            onDelete = { mutate { it.deleteItem(item.id!!) } },
        )
    }
}

@Composable
private fun CategoryList(categories: List<Category>, onClick: (Category) -> Unit) {
    if (categories.isEmpty()) {
        EmptyHome()
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(categories, key = { it.id ?: it.title }) { category ->
            Card(
                modifier = Modifier.clickable { onClick(category) },
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Dot(colorOf(category.color))
                    Text(category.title, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun GroupList(groups: List<Group>, onClick: (Group) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(groups, key = { it.id ?: it.title }) { group ->
            Card(
                modifier = Modifier.clickable { onClick(group) },
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Dot(colorOf(group.color))
                    Text(group.title, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun NoteList(items: List<Item>, onClick: (Item) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items, key = { it.id ?: it.text }) { item ->
            Card(
                modifier = Modifier.clickable { onClick(item) },
            ) {
                Text(
                    item.text.ifEmpty { stringResource(Res.string.noteTypeEmpty) },
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

@Composable
private fun EmptyHome() {
    Text(
        stringResource(Res.string.emptyHomePageMessage),
        modifier = Modifier.fillMaxSize().padding(24.dp),
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(14.dp).background(color, CircleShape))
}

@Composable
private fun TextInputDialog(
    title: String,
    hint: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(hint) },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(
                enabled = value.isNotBlank(),
                onClick = { onConfirm(value.trim()) },
            ) {
                Text(stringResource(Res.string.okButtonLabel))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancelButtonLabel))
            }
        },
    )
}

/**
 * The note editor's first slice: rewrite the text or delete the note. Flutter
 * reaches these from the long-press menu; tapping the card opens the same
 * dialog here.
 */
@Composable
private fun NoteEditorDialog(
    item: Item,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var value by remember(item.id) { mutableStateOf(item.text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.editNoteTooltip)) },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                )
                TextButton(onClick = onDelete) {
                    Text(
                        stringResource(Res.string.deleteGroupButtonLabel),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = value.isNotBlank() && value.trim() != item.text,
                onClick = { onSave(value.trim()) },
            ) {
                Text(stringResource(Res.string.okButtonLabel))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancelButtonLabel))
            }
        },
    )
}

/** Parses the Dart `#RRGGBB`/`#AARRGGBB` strings stored on rows. */
private fun colorOf(hex: String): Color {
    val cleaned = hex.removePrefix("#")
    val argb = when (cleaned.length) {
        6 -> runCatching { 0xFF000000L or cleaned.toLong(16) }.getOrNull()
        8 -> runCatching { cleaned.toLong(16) }.getOrNull()
        else -> null
    }
    return argb?.let { Color(it) } ?: Color(0xFF6C5CE7) // Flutter's first palette color
}
