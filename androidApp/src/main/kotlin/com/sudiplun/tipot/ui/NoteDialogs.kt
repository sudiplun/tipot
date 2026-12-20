package com.sudiplun.tipot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropLandscape
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sudiplun.tipot.core.Category
import com.sudiplun.tipot.core.Group
import com.sudiplun.tipot.core.NoteItem
import kotlinx.coroutines.launch

@Composable
fun ColorRow(selected: String, onSelect: (String) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        colorPalette.take(6).forEach { hex ->
            ColorDot(hex = hex, selected = hex == selected, onClick = { onSelect(hex) })
        }
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        colorPalette.drop(6).forEach { hex ->
            ColorDot(hex = hex, selected = hex == selected, onClick = { onSelect(hex) })
        }
    }
}

@Composable
private fun ColorDot(hex: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier =
            Modifier.padding(4.dp)
                .size(if (selected) 34.dp else 28.dp)
                .background(colorOf(hex), CircleShape)
                .clickable(onClick = onClick)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormScaffold(
    title: String,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit,
    isAdd: Boolean,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title, fontSize = AppDimens.AppBarTitleFontSize.sp) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                        }
                    },
                )
            },
            floatingActionButton = {
                FloatingActionButton(onClick = onSubmit, shape = CircleShape) {
                    Icon(
                        if (isAdd) Icons.AutoMirrored.Filled.ArrowForward else Icons.Filled.Check,
                        contentDescription = null,
                    )
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                content()
            }
        }
    }
}

@Composable
private fun FormTitleField(
    title: String,
    hint: String,
    onTitleChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Text("Title", color = AppColors.SubtitleGrey)
    Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        if (title.isEmpty()) {
            Text(hint, color = AppColors.SubtitleGrey, fontWeight = FontWeight.Normal)
        }
        BasicTextField(
            value = title,
            onValueChange = onTitleChange,
            singleLine = true,
            textStyle =
                MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        )
    }
    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
fun CategoryEditorDialog(
    category: Category?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onArchive: (() -> Unit)? = null,
    onTrash: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    var title by remember(category?.id) { mutableStateOf(category?.title ?: "") }
    var color by remember(category?.id) { mutableStateOf(category?.color ?: "#06b6d4") }
    var colorPicker by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun submit() {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        onSave(trimmed, color)
        onDismiss()
    }

    FormScaffold(
        title = if (category == null) "Add category" else "Edit category",
        onDismiss = onDismiss,
        onSubmit = ::submit,
        isAdd = category == null,
    ) {
        FormTitleField(
            title = title,
            hint = "Category title",
            onTitleChange = { title = it },
            onSubmit = ::submit,
        )
        Spacer(modifier = Modifier.height(32.dp))
        Text("Color", color = AppColors.SubtitleGrey)
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().clickable { colorPicker = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(18.dp).background(colorOf(color), CircleShape))
            Spacer(modifier = Modifier.width(12.dp))
            Text("Change color")
        }
        if (category != null) {
            Spacer(modifier = Modifier.height(32.dp))
            Column {
                Row {
                    if (onArchive != null) {
                        TextButton(
                            onClick = {
                                onArchive()
                                onDismiss()
                            }
                        ) {
                            Text(if (category.archived) "Restore" else "Archive")
                        }
                    }
                    if (onTrash != null && !category.archived) {
                        TextButton(
                            onClick = {
                                onTrash()
                                onDismiss()
                            }
                        ) {
                            Text("Move to trash")
                        }
                    }
                }
                if (onDelete != null) {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (colorPicker) {
        ColorPickerDialog(
            initial = color,
            onDismiss = { colorPicker = false },
            onPick = {
                color = it
                colorPicker = false
            },
        )
    }
    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete category?") },
            text = { Text("This deletes all groups and notes in it.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                        onDismiss()
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ColorPickerDialog(initial: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var selected by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Change color") },
        text = { Column { ColorRow(selected, { selected = it }) } },
        confirmButton = { TextButton(onClick = { onPick(selected) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun GroupEditorDialog(
    group: Group?,
    categories: List<Category>,
    dndCategoryId: String,
    initialCategoryId: String,
    initialColor: String,
    onDismiss: () -> Unit,
    onSave: (String, String, String, Boolean, Boolean) -> Unit,
    onArchive: (() -> Unit)? = null,
    onTrash: (() -> Unit)? = null,
    onCreateCategory: suspend (String, String) -> Category? = { _, _ -> null },
) {
    val scope = rememberCoroutineScope()
    var localCategories by remember(categories) { mutableStateOf(categories) }
    var addingCategory by remember { mutableStateOf(false) }
    var title by remember(group?.id) { mutableStateOf(group?.title ?: formatGroupDateTitle()) }
    var color by remember(group?.id) { mutableStateOf(group?.color ?: initialColor) }
    var categoryId by
        remember(group?.id, initialCategoryId) {
            mutableStateOf(group?.categoryId ?: initialCategoryId)
        }
    var showDateTime by
        remember(group?.id) {
            mutableStateOf(if (group != null) groupShowDateTime(group.data) else true)
        }
    var noteBorder by
        remember(group?.id) {
            mutableStateOf(if (group != null) groupNoteBorder(group.data) else true)
        }
    var colorPicker by remember { mutableStateOf(false) }
    var categoryPicker by remember { mutableStateOf(false) }
    val selectedCategory = localCategories.firstOrNull { it.id == categoryId }
    val isDnd =
        categoryId == dndCategoryId || selectedCategory == null || selectedCategory.title == "DND"

    fun submit() {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        onSave(trimmed, color, categoryId, showDateTime, noteBorder)
        onDismiss()
    }

    FormScaffold(
        title = if (group == null) "Add group" else "Edit group",
        onDismiss = onDismiss,
        onSubmit = ::submit,
        isAdd = group == null,
    ) {
        FormTitleField(
            title = title,
            hint = "Group title",
            onTitleChange = { title = it },
            onSubmit = ::submit,
        )
        Spacer(modifier = Modifier.height(32.dp))
        Text("Color", color = AppColors.SubtitleGrey)
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth().clickable { colorPicker = true },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.size(18.dp).background(colorOf(color), CircleShape))
            Spacer(modifier = Modifier.width(12.dp))
            Text("Change color")
        }
        Spacer(modifier = Modifier.height(32.dp))
        Text("Category", color = AppColors.SubtitleGrey)
        Spacer(modifier = Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (isDnd) "No category" else selectedCategory?.title.orEmpty(),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).clickable { categoryPicker = true },
            )
            Spacer(modifier = Modifier.width(10.dp))
            if (!isDnd) {
                IconButton(
                    onClick = { if (dndCategoryId.isNotEmpty()) categoryId = dndCategoryId }
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null)
                }
            }
        }
        Spacer(modifier = Modifier.height(32.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Schedule, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Date and time")
            }
            Switch(
                checked = showDateTime,
                onCheckedChange = { showDateTime = it },
                modifier = Modifier.scale(0.7f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CropLandscape, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Note border")
            }
            Switch(
                checked = noteBorder,
                onCheckedChange = { noteBorder = it },
                modifier = Modifier.scale(0.7f),
            )
        }
        if (group != null) {
            if (onArchive != null) {
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier =
                        Modifier.clickable {
                            onArchive()
                            onDismiss()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Filled.Archive, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Archive")
                }
            }
            if (onTrash != null) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier =
                        Modifier.clickable {
                            onTrash()
                            onDismiss()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Move to trash", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (colorPicker) {
        ColorPickerDialog(
            initial = color,
            onDismiss = { colorPicker = false },
            onPick = {
                color = it
                colorPicker = false
            },
        )
    }
    if (categoryPicker) {
        Dialog(
            onDismissRequest = { categoryPicker = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Text("Select category", fontSize = AppDimens.AppBarTitleFontSize.sp)
                            },
                            navigationIcon = {
                                IconButton(onClick = { categoryPicker = false }) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = null,
                                    )
                                }
                            },
                        )
                    },
                    floatingActionButton = {
                        SmallFloatingActionButton(onClick = { addingCategory = true }) {
                            Icon(Icons.Filled.Add, contentDescription = null)
                        }
                    },
                ) { padding ->
                    LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
                        items(
                            count = localCategories.count { it.id != dndCategoryId },
                            key = { index ->
                                localCategories.filter { it.id != dndCategoryId }[index].id
                            },
                        ) { index ->
                            val category = localCategories.filter { it.id != dndCategoryId }[index]
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .clickable {
                                            categoryId = category.id
                                            categoryPicker = false
                                        }
                                        .padding(horizontal = 24.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier =
                                        Modifier.size(18.dp)
                                            .background(colorOf(category.color), CircleShape)
                                )
                                Spacer(modifier = Modifier.width(20.dp))
                                Text(
                                    category.title,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                if (category.id == categoryId) {
                                    Icon(Icons.Filled.Check, contentDescription = null)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (addingCategory) {
        CategoryEditorDialog(
            category = null,
            onDismiss = { addingCategory = false },
            onSave = { categoryTitle, categoryColor ->
                scope.launch {
                    val created = onCreateCategory(categoryTitle, categoryColor)
                    if (created != null) {
                        localCategories = localCategories + created
                        categoryId = created.id
                        addingCategory = false
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemEditorDialog(
    item: NoteItem,
    groups: List<Group>,
    onDismiss: () -> Unit,
    onSaveText: (String) -> Unit,
    onSaveData: (String) -> Unit,
    onTypeChange: (Int) -> Unit,
    onStar: (Boolean) -> Unit,
    onPin: (Boolean) -> Unit,
    onMove: (String) -> Unit,
    onArchive: () -> Unit,
    onTrash: () -> Unit,
    onDelete: () -> Unit,
    onPickLocation: () -> Unit,
    onEditContact: () -> Unit,
) {
    var text by remember(item.id) { mutableStateOf(item.text) }
    var saved by remember(item.id) { mutableStateOf(item.text.trim()) }
    var mediaTitle by remember(item.id) { mutableStateOf(mediaInfo(item.data)?.title.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pickGroup by remember { mutableStateOf(false) }
    val isTask = item.type == ITEM_TASK || item.type == ITEM_COMPLETED_TASK
    val completed = item.type == ITEM_COMPLETED_TASK
    val media =
        item.type == ITEM_IMAGE ||
            item.type == ITEM_VIDEO ||
            item.type == ITEM_AUDIO ||
            item.type == ITEM_DOCUMENT
    val location = item.type == ITEM_LOCATION
    val contact = item.type == ITEM_CONTACT

    fun close() {
        val clean = text.trim()
        if (!media && !location && !contact && clean.isNotEmpty() && clean != saved) {
            onSaveText(clean)
            saved = clean
        }
        onDismiss()
    }

    if (!media && !location && !contact) {
        Dialog(
            onDismissRequest = ::close,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = ::close) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                            }
                        },
                        title = { Text("Edit note", fontSize = 18.sp) },
                    )
                },
                floatingActionButton = {
                    SmallFloatingActionButton(onClick = ::close) {
                        Icon(Icons.Filled.Check, contentDescription = null)
                    }
                },
            ) { padding ->
                Box(
                    modifier =
                        Modifier.fillMaxSize()
                            .padding(padding)
                            .padding(16.dp)
                            .verticalScroll(rememberScrollState())
                ) {
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth().padding(5.dp),
                        textStyle =
                            MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
        return
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete note?") },
            text = { Text("This note is permanently deleted.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete()
                        onDismiss()
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
        return
    }
    if (pickGroup) {
        AlertDialog(
            onDismissRequest = { pickGroup = false },
            title = { Text("Select group") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    groups
                        .filter { it.id != item.groupId }
                        .forEach { group ->
                            Text(
                                text = group.title,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .clickable {
                                            pickGroup = false
                                            onMove(group.id)
                                            onDismiss()
                                        }
                                        .padding(vertical = 10.dp),
                            )
                        }
                }
            },
            confirmButton = { TextButton(onClick = { pickGroup = false }) { Text("Cancel") } },
        )
    }

    AlertDialog(
        onDismissRequest = ::close,
        title = { Text("Edit note") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                if (media) {
                    OutlinedTextField(
                        value = mediaTitle,
                        onValueChange = { mediaTitle = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else if (location) {
                    val position = locationInfo(item.data)
                    Text(position?.let { "${it.latitude}, ${it.longitude}" } ?: "Location")
                    TextButton(onClick = onPickLocation) { Text("Select location") }
                } else if (contact) {
                    val info = contactInfo(item.data)
                    Text(info?.name?.ifBlank { "Contact" } ?: "Contact")
                    TextButton(onClick = onEditContact) { Text("Edit contact") }
                }
                Row {
                    TextButton(
                        onClick = {
                            onStar(!item.starred)
                            onDismiss()
                        }
                    ) {
                        Text(if (item.starred) "Unstar" else "Star")
                    }
                    TextButton(
                        onClick = {
                            onPin(!item.pinned)
                            onDismiss()
                        }
                    ) {
                        Text(if (item.pinned) "Unpin" else "Pin")
                    }
                }
                if (isTask) {
                    Row {
                        TextButton(
                            onClick = {
                                onTypeChange(if (completed) ITEM_TASK else ITEM_COMPLETED_TASK)
                                onDismiss()
                            }
                        ) {
                            Text(if (completed) "Reopen" else "Complete")
                        }
                        TextButton(
                            onClick = {
                                onTypeChange(ITEM_TEXT)
                                onDismiss()
                            }
                        ) {
                            Text("Change to note")
                        }
                    }
                } else if (!location && !contact) {
                    TextButton(
                        onClick = {
                            onTypeChange(ITEM_TASK)
                            onDismiss()
                        }
                    ) {
                        Text("Change to task")
                    }
                }
                if (groups.isNotEmpty()) {
                    TextButton(onClick = { pickGroup = true }) { Text("Move to group") }
                }
                Row {
                    TextButton(
                        onClick = {
                            onArchive()
                            onDismiss()
                        }
                    ) {
                        Text("Archive")
                    }
                    TextButton(
                        onClick = {
                            onTrash()
                            onDismiss()
                        }
                    ) {
                        Text("Move to trash")
                    }
                }
                Row {
                    TextButton(onClick = { confirmDelete = true }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (media) {
                        onSaveData(mediaWithTitle(item.data, mediaTitle.trim()))
                        onDismiss()
                    } else {
                        close()
                    }
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = ::close) { Text("Cancel") } },
    )
}
