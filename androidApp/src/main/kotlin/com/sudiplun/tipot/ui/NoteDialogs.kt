package com.sudiplun.tipot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sudiplun.tipot.core.Category
import com.sudiplun.tipot.core.Group
import com.sudiplun.tipot.core.NoteItem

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

@Composable
fun CategoryEditorDialog(
    category: Category?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
    onArchive: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    var title by remember(category?.id) { mutableStateOf(category?.title ?: "") }
    var color by remember(category?.id) { mutableStateOf(category?.color ?: "#06b6d4") }
    var confirmDelete by remember { mutableStateOf(false) }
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
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (category == null) "New category" else "Edit category") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text("Color", style = MaterialTheme.typography.labelLarge)
                ColorRow(color, { color = it })
                if (category != null) {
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
                        if (onDelete != null) {
                            TextButton(onClick = { confirmDelete = true }) { Text("Delete") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(title.trim(), color)
                    onDismiss()
                },
                enabled = title.isNotBlank(),
            ) {
                Text("Save")
            }
        },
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
) {
    var title by remember(group?.id) { mutableStateOf(group?.title ?: initialTitle()) }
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
    var pickCategory by remember { mutableStateOf(false) }

    if (pickCategory) {
        val options =
            categories.filter { it.id != dndCategoryId }.map { it.id to it.title } +
                (dndCategoryId to "No category")
        AlertDialog(
            onDismissRequest = { pickCategory = false },
            title = { Text("Select category") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    options.forEach { (id, label) ->
                        Text(
                            text = label + if (id == categoryId) "  ✓" else "",
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        categoryId = id
                                        pickCategory = false
                                    }
                                    .padding(vertical = 10.dp),
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickCategory = false }) { Text("Cancel") } },
        )
    }

    val selectedCategory = categories.firstOrNull { it.id == categoryId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (group == null) "New group" else "Edit group") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text("Color", style = MaterialTheme.typography.labelLarge)
                ColorRow(color, { color = it })
                Spacer(modifier = Modifier.height(8.dp))
                Text("Category", style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { pickCategory = true }) {
                    Text(
                        if (categoryId == dndCategoryId || selectedCategory == null) {
                            "No category"
                        } else {
                            selectedCategory.title
                        }
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Date and time", modifier = Modifier.weight(1f))
                    Switch(checked = showDateTime, onCheckedChange = { showDateTime = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Note border", modifier = Modifier.weight(1f))
                    Switch(checked = noteBorder, onCheckedChange = { noteBorder = it })
                }
                if (group != null && onArchive != null) {
                    TextButton(
                        onClick = {
                            onArchive()
                            onDismiss()
                        }
                    ) {
                        Text("Move to trash", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(title.trim(), color, categoryId, showDateTime, noteBorder)
                    onDismiss()
                },
                enabled = title.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun initialTitle(): String {
    val now = System.currentTimeMillis()
    return dateTitle(now)
}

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
    onDelete: () -> Unit,
    onPickLocation: () -> Unit,
    onEditContact: () -> Unit,
) {
    var text by remember(item.id) { mutableStateOf(item.text) }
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
        onDismissRequest = onDismiss,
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
                } else {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Text") },
                        modifier = Modifier.fillMaxWidth(),
                    )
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
                } else if (!media && !location && !contact) {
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
                        Text("Move to trash")
                    }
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
                    } else if (!location && !contact) {
                        val clean = text.trim()
                        if (clean.isNotEmpty()) onSaveText(clean)
                    }
                    onDismiss()
                },
                enabled = media || location || contact || text.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
