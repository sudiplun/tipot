package com.sudiplun.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sudiplun.notes.core.model.Category
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.addCategoryTitle
import com.sudiplun.notes.resources.categoryTitleHint
import com.sudiplun.notes.resources.changeColorLabel
import com.sudiplun.notes.resources.colorLabel
import com.sudiplun.notes.resources.editCategoryTitle
import com.sudiplun.notes.resources.selectCategoryTitle
import com.sudiplun.notes.resources.titleInputLabel
import com.sudiplun.notes.sync.NotesStore
import com.sudiplun.notes.theme.AppColors
import com.sudiplun.notes.theme.AppDimens
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryAddEditDialog(
    category: Category?,
    onDismiss: () -> Unit,
    onSave: (title: String, color: String) -> Unit,
) {
    val isAdd = category == null
    var title by remember(category?.id) { mutableStateOf(category?.title ?: "") }
    var color by remember(category?.id) { mutableStateOf(category?.color ?: DEFAULT_COLOR) }
    var colorPicker by remember { mutableStateOf(false) }
    var saving by remember(category?.id) { mutableStateOf(false) }

    fun submit() {
        if (saving) return
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return
        saving = true
        onSave(trimmed, color)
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
                            text =
                                stringResource(
                                    if (isAdd) Res.string.addCategoryTitle
                                    else Res.string.editCategoryTitle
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
                FloatingActionButton(onClick = ::submit, shape = CircleShape) {
                    Icon(imageVector = Icons.Filled.Check, contentDescription = null)
                }
            },
        ) { padding ->
            Column(
                modifier =
                    Modifier.fillMaxSize().padding(padding).padding(AppDimens.GroupFormPadding),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = stringResource(Res.string.titleInputLabel),
                    color = AppColors.SubtitleGrey,
                )
                Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    if (title.isEmpty()) {
                        Text(
                            text = stringResource(Res.string.categoryTitleHint),
                            color = AppColors.SubtitleGrey,
                        )
                    }
                    BasicTextField(
                        value = title,
                        onValueChange = { title = it },
                        singleLine = true,
                        textStyle =
                            MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions =
                            KeyboardOptions(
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
                Text(text = stringResource(Res.string.colorLabel), color = AppColors.SubtitleGrey)
                Spacer(modifier = Modifier.height(AppDimens.GroupFormLabelGap))
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { colorPicker = true },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier.size(AppDimens.GroupFormColorDotSize)
                                .background(colorOf(color), CircleShape)
                    )
                    Spacer(modifier = Modifier.width(AppDimens.GroupFormLabelGap))
                    Text(stringResource(Res.string.changeColorLabel))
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryPickerDialog(
    categories: List<Category>,
    selectedId: String,
    notes: NotesStore,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Surface(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(Res.string.selectCategoryTitle),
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
                FloatingActionButton(onClick = { adding = true }, shape = CircleShape) {
                    Icon(imageVector = Icons.Filled.Add, contentDescription = null)
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                error?.let { message ->
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                LazyColumn(Modifier.fillMaxSize()) {
                    items(categories, key = { it.id ?: it.title }) { category ->
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable { category.id?.let(onSelect) }
                                    .padding(
                                        horizontal = AppDimens.ListTileContentEndPadding,
                                        vertical = AppDimens.ListTileMinVerticalPadding,
                                    ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier =
                                    Modifier.size(AppDimens.GroupFormColorDotSize)
                                        .background(colorOf(category.color), CircleShape)
                            )
                            Spacer(modifier = Modifier.width(AppDimens.ListTileHorizontalTitleGap))
                            Text(
                                text = category.title,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            if (category.id == selectedId) {
                                Icon(imageVector = Icons.Filled.Check, contentDescription = null)
                            }
                        }
                    }
                }
            }
        }
    }

    if (adding) {
        CategoryAddEditDialog(
            category = null,
            onDismiss = { adding = false },
            onSave = { title, color ->
                scope.launch {
                    runCatching { notes.createCategory(title, color) }
                        .onSuccess { created ->
                            error = null
                            adding = false
                            created.id?.let(onSelect)
                        }
                        .onFailure { error = it.message ?: it.toString() }
                }
            },
        )
    }
}

private const val DEFAULT_COLOR = "#06b6d4"
