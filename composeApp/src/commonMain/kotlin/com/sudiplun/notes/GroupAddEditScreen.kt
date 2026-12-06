package com.sudiplun.notes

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropLandscape
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sudiplun.notes.core.formatGroupDateTitle
import com.sudiplun.notes.core.model.Group
import com.sudiplun.notes.core.model.GroupData
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.addGroupTitle
import com.sudiplun.notes.resources.categoryLabel
import com.sudiplun.notes.resources.changeColorLabel
import com.sudiplun.notes.resources.colorLabel
import com.sudiplun.notes.resources.dateTimeToggleLabel
import com.sudiplun.notes.resources.deleteGroupButtonLabel
import com.sudiplun.notes.resources.editGroupTitle
import com.sudiplun.notes.resources.groupTitleHint
import com.sudiplun.notes.resources.noteBorderToggleLabel
import com.sudiplun.notes.resources.selectCategoryPlaceholder
import com.sudiplun.notes.resources.titleInputLabel
import com.sudiplun.notes.sync.NotesStore
import com.sudiplun.notes.theme.AppColors
import com.sudiplun.notes.theme.AppDimens
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupAddEditDialog(
    group: Group?,
    initialCategoryId: String,
    initialColor: String,
    notes: NotesStore,
    onDismiss: () -> Unit,
    onSave: (title: String, color: String, categoryId: String, showDateTime: Boolean, noteBorder: Boolean) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val isAdd = group == null
    var title by remember(group?.id) {
        mutableStateOf(group?.title ?: formatGroupDateTitle())
    }
    var color by remember(group?.id) {
        mutableStateOf(group?.color ?: initialColor)
    }
    var categoryId by remember(group?.id, initialCategoryId) {
        mutableStateOf(group?.categoryId ?: initialCategoryId)
    }
    var showDateTime by remember(group?.id) {
        mutableStateOf(if (group != null) GroupData.showDateTime(group.data) else true)
    }
    var noteBorder by remember(group?.id) {
        mutableStateOf(if (group != null) GroupData.noteBorder(group.data) else true)
    }
    var colorPicker by remember { mutableStateOf(false) }
    var categoryMenu by remember { mutableStateOf(false) }
    var saving by remember(group?.id) { mutableStateOf(false) }
    var dndCategoryId by remember(notes) { mutableStateOf("") }
    val categoriesFlow = remember(notes) { notes.categoriesFlow() }
    val categories by categoriesFlow.collectAsState(emptyList())

    LaunchedEffect(notes) {
        dndCategoryId = runCatching { notes.dndCategory().id }.getOrDefault("")
    }

    val selectedCategory = categories.firstOrNull { it.id == categoryId }
    val isDnd = categoryId == dndCategoryId || selectedCategory == null || selectedCategory.title == "DND"

    fun submit() {
        if (saving) return
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        saving = true
        onSave(trimmed, color, categoryId, showDateTime, noteBorder)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(
                                if (isAdd) Res.string.addGroupTitle else Res.string.editGroupTitle,
                            ),
                            fontSize = AppDimens.AppBarTitleFontSize,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                            )
                        }
                    },
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = ::submit,
                    shape = CircleShape,
                ) {
                    Icon(
                        imageVector = if (isAdd) Icons.AutoMirrored.Filled.ArrowForward else Icons.Filled.Check,
                        contentDescription = null,
                    )
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(AppDimens.GroupFormPadding),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = stringResource(Res.string.titleInputLabel),
                    color = AppColors.SubtitleGrey,
                )
                Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    if (title.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.groupTitleHint),
                            color = AppColors.SubtitleGrey,
                            fontWeight = FontWeight.Normal,
                        )
                    }
                    BasicTextField(
                        value = title,
                        onValueChange = { title = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { submit() }),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    )
                }
                HorizontalDivider(
                    thickness = AppDimens.GroupFormUnderlineWidth,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                Spacer(modifier = Modifier.height(AppDimens.GroupFormSectionGap))
                Text(
                    text = stringResource(Res.string.colorLabel),
                    color = AppColors.SubtitleGrey,
                )
                Spacer(modifier = Modifier.height(AppDimens.GroupFormLabelGap))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { colorPicker = true },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(AppDimens.GroupFormColorDotSize)
                            .background(colorOf(color), CircleShape),
                    )
                    Spacer(modifier = Modifier.width(AppDimens.GroupFormLabelGap))
                    Text(stringResource(Res.string.changeColorLabel))
                }

                Spacer(modifier = Modifier.height(AppDimens.GroupFormSectionGap))
                Text(
                    text = stringResource(Res.string.categoryLabel),
                    color = AppColors.SubtitleGrey,
                )
                Spacer(modifier = Modifier.height(AppDimens.GroupFormLabelGap))
                Box {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (isDnd) {
                                stringResource(Res.string.selectCategoryPlaceholder)
                            } else {
                                selectedCategory!!.title
                            },
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { categoryMenu = true },
                        )
                        Spacer(modifier = Modifier.width(AppDimens.GroupFormCategoryGap))
                        if (!isDnd) {
                            IconButton(
                                onClick = {
                                    if (dndCategoryId.isNotEmpty()) {
                                        categoryId = dndCategoryId
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = null,
                                )
                            }
                        }
                    }
                    DropdownMenu(
                        expanded = categoryMenu,
                        onDismissRequest = { categoryMenu = false },
                    ) {
                        if (dndCategoryId.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.selectCategoryPlaceholder)) },
                                onClick = {
                                    categoryId = dndCategoryId
                                    categoryMenu = false
                                },
                            )
                        }
                        categories.forEach { category ->
                            DropdownMenuItem(
                                text = { Text(category.title) },
                                onClick = {
                                    categoryId = category.id
                                    categoryMenu = false
                                },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(AppDimens.GroupFormSectionGap))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.Schedule,
                            contentDescription = null,
                        )
                        Spacer(modifier = Modifier.width(AppDimens.GroupFormRowIconGap))
                        Text(stringResource(Res.string.dateTimeToggleLabel))
                    }
                    Switch(
                        checked = showDateTime,
                        onCheckedChange = { showDateTime = it },
                        modifier = Modifier.scale(AppDimens.GroupFormSwitchScale),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.CropLandscape,
                            contentDescription = null,
                        )
                        Spacer(modifier = Modifier.width(AppDimens.GroupFormRowIconGap))
                        Text(stringResource(Res.string.noteBorderToggleLabel))
                    }
                    Switch(
                        checked = noteBorder,
                        onCheckedChange = { noteBorder = it },
                        modifier = Modifier.scale(AppDimens.GroupFormSwitchScale),
                    )
                }

                if (!isAdd && onDelete != null) {
                    Spacer(modifier = Modifier.height(AppDimens.GroupFormDeleteTopGap))
                    Row(
                        modifier = Modifier.clickable(onClick = onDelete),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Spacer(modifier = Modifier.width(AppDimens.GroupFormRowIconGap))
                        Text(
                            text = stringResource(Res.string.deleteGroupButtonLabel),
                            color = MaterialTheme.colorScheme.error,
                        )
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
}
