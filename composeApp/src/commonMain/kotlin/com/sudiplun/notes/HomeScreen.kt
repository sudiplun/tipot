package com.sudiplun.notes

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import com.sudiplun.notes.core.ContactData
import com.sudiplun.notes.core.ContactEntry
import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.LocationAccess
import com.sudiplun.notes.core.LocationData
import com.sudiplun.notes.core.LocationResult
import com.sudiplun.notes.core.MediaData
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
import com.sudiplun.notes.resources.changeTaskTypeTooltip
import com.sudiplun.notes.resources.closeTooltip
import com.sudiplun.notes.resources.contactAttachmentLabel
import com.sudiplun.notes.resources.deleteGroupButtonLabel
import com.sudiplun.notes.resources.editNoteTooltip
import com.sudiplun.notes.resources.emptyHomePageMessage
import com.sudiplun.notes.resources.fileNotAvailableYet
import com.sudiplun.notes.resources.fileSizeFormat
import com.sudiplun.notes.resources.fileSizeUnitBytes
import com.sudiplun.notes.resources.fileSizeUnitGigabytes
import com.sudiplun.notes.resources.fileSizeUnitKilobytes
import com.sudiplun.notes.resources.fileSizeUnitMegabytes
import com.sudiplun.notes.resources.fileSizeZero
import com.sudiplun.notes.resources.filesAttachmentLabel
import com.sudiplun.notes.resources.grantPermissionButtonLabel
import com.sudiplun.notes.resources.groupTitleHint
import com.sudiplun.notes.resources.imagesAttachmentLabel
import com.sudiplun.notes.resources.latitudeLabel
import com.sudiplun.notes.resources.locationAttachmentLabel
import com.sudiplun.notes.resources.locationItemLabel
import com.sudiplun.notes.resources.locationServicesTitle
import com.sudiplun.notes.resources.longitudeLabel
import com.sudiplun.notes.resources.openSettingsButtonLabel
import com.sudiplun.notes.resources.permissionRequiredText
import com.sudiplun.notes.resources.pickContactTitle
import com.sudiplun.notes.resources.pleaseEnableLocationServicesContent
import com.sudiplun.notes.resources.selectLocationTitle
import com.sudiplun.notes.resources.useCurrentLocationTooltip
import com.sudiplun.notes.resources.moveToTrashTooltip
import com.sudiplun.notes.resources.noteTypeAudio
import com.sudiplun.notes.resources.noteTypeEmpty
import com.sudiplun.notes.resources.noteTypeVideo
import com.sudiplun.notes.resources.okButtonLabel
import com.sudiplun.notes.resources.pinUnpinNotesTooltip
import com.sudiplun.notes.resources.recentNotesMenuItemLabel
import com.sudiplun.notes.resources.restoreLabel
import com.sudiplun.notes.resources.searchHint
import com.sudiplun.notes.resources.searchNotesTooltip
import com.sudiplun.notes.resources.signOutButtonLabel
import com.sudiplun.notes.resources.starUnstarNotesTooltip
import com.sudiplun.notes.resources.starredNotesMenuItemLabel
import com.sudiplun.notes.resources.trashMenuItemLabel
import com.sudiplun.notes.sync.NotesStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private sealed interface HomeLevel {
    data object Categories : HomeLevel
    data class Groups(val category: Category) : HomeLevel
    data class Items(
        val category: Category,
        val group: Group,
        /** A DND group on the home list goes back to the home list. */
        val fromHome: Boolean = false,
    ) : HomeLevel
}

private sealed interface HomeDialog {
    data object Category : HomeDialog
    data object Group : HomeDialog
    data object Item : HomeDialog
}

/**
 * Cross-group pages from the home menu: `page_search`, `page_starred`,
 * `page_archived`, and the KMP-only recent list and DND (home-level groups)
 * page.
 */
private enum class HomeCollection { Recent, Search, Starred, Trash, Dnd }

/** Flutter stores its hidden home-level category under this literal title. */
private const val DND_TITLE = "DND"

private fun HomeLevel.parent(): HomeLevel = when (this) {
    HomeLevel.Categories -> this
    is HomeLevel.Groups -> HomeLevel.Categories
    is HomeLevel.Items -> if (fromHome) HomeLevel.Categories else HomeLevel.Groups(category)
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
    services: AppServices,
    onSignOut: (() -> Unit)? = null,
) {
    val notes = services.sync?.notes
    var level by remember(notes) { mutableStateOf<HomeLevel>(HomeLevel.Categories) }
    var collection by remember { mutableStateOf<HomeCollection?>(null) }
    var dialog by remember { mutableStateOf<HomeDialog?>(null) }
    var editing by remember { mutableStateOf<Item?>(null) }
    var viewing by remember { mutableStateOf<Item?>(null) }
    var locationDialog by remember { mutableStateOf(false) }
    var contactDialog by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // The lists observe SQLDelight, so a row written by a local edit, a synced
    // fetch or Realtime appears without a manual reload.
    val categoryId = (level as? HomeLevel.Groups)?.category?.id
    val groupId = (level as? HomeLevel.Items)?.group?.id
    val homeFlow = remember(notes) {
        notes?.homeEntriesFlow() ?: flowOf(emptyList())
    }
    val groupsFlow = remember(notes, categoryId) {
        categoryId?.let { notes?.groupsFlow(it) } ?: flowOf(emptyList())
    }
    val itemsFlow = remember(notes, groupId) {
        groupId?.let { notes?.itemsFlow(it) } ?: flowOf(emptyList())
    }
    val starredFlow = remember(notes) {
        notes?.starredItemsFlow() ?: flowOf(emptyList())
    }
    val archivedFlow = remember(notes) {
        notes?.archivedItemsFlow() ?: flowOf(emptyList())
    }
    val recentFlow = remember(notes) {
        notes?.recentItemsFlow() ?: flowOf(emptyList())
    }
    val dndGroupsFlow = remember(notes) {
        notes?.dndGroupsFlow() ?: flowOf(emptyList())
    }
    val homeEntries by homeFlow.collectAsState(emptyList())
    val groups by groupsFlow.collectAsState(emptyList())
    val items by itemsFlow.collectAsState(emptyList())
    val starred by starredFlow.collectAsState(emptyList())
    val archived by archivedFlow.collectAsState(emptyList())
    val recent by recentFlow.collectAsState(emptyList())
    val dndGroups by dndGroupsFlow.collectAsState(emptyList())
    val fileNotAvailable = stringResource(Res.string.fileNotAvailableYet)

    /** Runs a store action, leaving the open editor where it is. */
    fun act(block: suspend (NotesStore) -> Unit) {
        val store = notes ?: return
        scope.launch {
            runCatching { block(store) }
                .onSuccess { error = null }
                .onFailure { error = it.message ?: it.toString() }
        }
    }

    /** Opens an image in the viewer and a document through the OS handler. */
    fun openMedia(item: Item) {
        when (item.type) {
            ItemType.IMAGE -> viewing = item
            ItemType.LOCATION -> {
                val position = LocationData.parse(item.data)
                if (position == null) {
                    error = fileNotAvailable
                } else {
                    // Flutter's `openLocationInMap`: Google Maps, then Apple
                    // Maps, then the browser.
                    scope.launch {
                        services.integrations.openLocation(
                            position.latitude,
                            position.longitude,
                        )
                    }
                }
            }
            // Flutter's `addToContacts` is still a TODO, so the editor is the
            // only way to reach the contact actions here.
            ItemType.CONTACT -> editing = item
            // Flutter's `viewImageVideo`: the viewer plays video and audio.
            ItemType.VIDEO, ItemType.AUDIO -> viewing = item
            ItemType.DOCUMENT -> {
                val path = MediaData.parse(item.data)?.path
                if (path == null) {
                    error = fileNotAvailable
                } else {
                    scope.launch {
                        val opened = runCatching {
                            services.integrations.fileOpener.open(path)
                        }.getOrDefault(false)
                        if (!opened) error = fileNotAvailable
                    }
                }
            }
            else -> editing = item
        }
    }

    /**
     * `PageItems.processFiles`: each picked file is copied into the media
     * directory (named by its hash) and becomes an image or document note.
     */
    fun attach(pick: suspend () -> List<String>) {
        val intake = services.sync?.mediaIntake ?: return
        val store = notes ?: return
        val group = (level as? HomeLevel.Items)?.group ?: return
        scope.launch {
            runCatching {
                pick().mapNotNull { intake.prepare(it) }
                    .forEach { store.createMediaItem(group.id!!, it) }
            }
                .onSuccess { error = null }
                .onFailure { error = it.message ?: it.toString() }
        }
    }

    /** Runs a store action and closes the dialog or editor on success. */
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
                title = {
                    Text(
                        when (collection) {
                            HomeCollection.Recent ->
                                stringResource(Res.string.recentNotesMenuItemLabel)
                            HomeCollection.Search ->
                                stringResource(Res.string.searchNotesTooltip)
                            HomeCollection.Starred ->
                                stringResource(Res.string.starredNotesMenuItemLabel)
                            HomeCollection.Trash ->
                                stringResource(Res.string.trashMenuItemLabel)
                            HomeCollection.Dnd -> DND_TITLE
                            null -> level.title() ?: "Note Safe"
                        },
                    )
                },
                navigationIcon = {
                    if (collection != null) {
                        TextButton(onClick = { collection = null }) {
                            Text("←", style = MaterialTheme.typography.titleLarge)
                        }
                    } else if (level != HomeLevel.Categories) {
                        TextButton(onClick = { level = level.parent() }) {
                            Text("←", style = MaterialTheme.typography.titleLarge)
                        }
                    }
                },
                actions = {
                    if (notes != null) {
                        Box {
                            TextButton(onClick = { menuOpen = true }) {
                                Text("⋮", style = MaterialTheme.typography.titleLarge)
                            }
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(stringResource(Res.string.recentNotesMenuItemLabel))
                                    },
                                    onClick = {
                                        collection = HomeCollection.Recent
                                        menuOpen = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.searchNotesTooltip)) },
                                    onClick = {
                                        collection = HomeCollection.Search
                                        menuOpen = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(stringResource(Res.string.starredNotesMenuItemLabel))
                                    },
                                    onClick = {
                                        collection = HomeCollection.Starred
                                        menuOpen = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.trashMenuItemLabel)) },
                                    onClick = {
                                        collection = HomeCollection.Trash
                                        menuOpen = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(DND_TITLE) },
                                    onClick = {
                                        collection = HomeCollection.Dnd
                                        menuOpen = false
                                    },
                                )
                            }
                        }
                    }
                    if (onSignOut != null) {
                        TextButton(onClick = onSignOut) {
                            Text(stringResource(Res.string.signOutButtonLabel))
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (notes != null && collection == null) {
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
            when (collection) {
                HomeCollection.Recent -> CollectionList(
                    items = recent,
                    onClick = { editing = it },
                )
                HomeCollection.Search -> SearchPage(
                    notes = notes,
                    onClick = { editing = it },
                )
                HomeCollection.Dnd -> GroupList(dndGroups) { group ->
                    // Open the group's notes; back returns to the DND page.
                    act {
                        val category = it.dndCategory()
                        level = HomeLevel.Items(category, group)
                        collection = null
                    }
                }
                HomeCollection.Starred -> CollectionList(
                    items = starred,
                    onClick = { editing = it },
                )
                HomeCollection.Trash -> CollectionList(
                    items = archived,
                    onClick = { editing = it },
                    onRestore = { item -> act { it.restoreItem(item.id!!) } },
                    onDelete = { item -> act { it.deleteItem(item.id!!) } },
                )
                null -> when (val current = level) {
                    HomeLevel.Categories -> HomeList(
                        entries = homeEntries,
                        onCategory = { category -> level = HomeLevel.Groups(category) },
                        onGroup = { group ->
                            act {
                                level = HomeLevel.Items(it.dndCategory(), group, fromHome = true)
                            }
                        },
                    )
                    is HomeLevel.Groups -> GroupList(groups) { group ->
                        level = HomeLevel.Items(current.category, group)
                    }
                    is HomeLevel.Items -> Column(Modifier.fillMaxSize()) {
                        if (notes != null) {
                            // Flutter's attachment menu: images and files.
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(
                                    onClick = {
                                        attach {
                                            services.integrations.filePicker
                                                .pickFiles(IMAGE_EXTENSIONS)
                                                .map { it.path }
                                        }
                                    },
                                ) {
                                    Text(stringResource(Res.string.imagesAttachmentLabel))
                                }
                                TextButton(
                                    onClick = {
                                        attach {
                                            services.integrations.filePicker
                                                .pickFiles()
                                                .map { it.path }
                                        }
                                    },
                                ) {
                                    Text(stringResource(Res.string.filesAttachmentLabel))
                                }
                                TextButton(onClick = { locationDialog = true }) {
                                    Text(stringResource(Res.string.locationAttachmentLabel))
                                }
                                TextButton(onClick = { contactDialog = true }) {
                                    Text(stringResource(Res.string.contactAttachmentLabel))
                                }
                            }
                        }
                        NoteList(
                            items = items,
                            onClick = { editing = it },
                            onToggleCompleted = { item, completed ->
                                act { it.setItemCompleted(item.id!!, completed) }
                            },
                            onOpenMedia = ::openMedia,
                        )
                    }
                }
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
            onTypeChange = { type -> act { it.setItemType(item.id!!, type) } },
            onStarChange = { starred -> act { it.setItemStarred(item.id!!, starred) } },
            onPinChange = { pinned -> act { it.setItemPinned(item.id!!, pinned) } },
            onArchive = { mutate { it.archiveItem(item.id!!) } },
        )
    }

    viewing?.let { item ->
        MediaViewer(item = item, onDismiss = { viewing = null })
    }

    val activeGroup = (level as? HomeLevel.Items)?.group
    if (locationDialog && activeGroup != null) {
        LocationPickerDialog(
            location = services.location,
            onDismiss = { locationDialog = false },
            onPick = { latitude, longitude ->
                locationDialog = false
                mutate { it.createLocationItem(activeGroup.id!!, latitude, longitude) }
            },
        )
    }
    if (contactDialog && activeGroup != null) {
        ContactPickerDialog(
            services = services,
            onDismiss = { contactDialog = false },
            onPick = { contact ->
                mutate { it.createContactItem(activeGroup.id!!, contact) }
            },
        )
    }
}

/** Flutter's image filter for `FilePicker.pickFiles` on the attachment menu. */
private val IMAGE_EXTENSIONS = listOf(
    "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif",
)

/**
 * Flutter's `ModelCategoryGroup.all` list: categories and DND home-level
 * groups in one position-ordered list, so an unfiled group sits wherever its
 * `position` says instead of hiding behind a menu entry.
 */
@Composable
private fun HomeList(
    entries: List<NotesStore.HomeEntry>,
    onCategory: (Category) -> Unit,
    onGroup: (Group) -> Unit,
) {
    if (entries.isEmpty()) {
        EmptyHome()
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(entries, key = { it.id.ifEmpty { it.title } }) { entry ->
            Card(
                modifier = Modifier.clickable {
                    when (entry) {
                        is NotesStore.HomeEntry.CategoryEntry -> onCategory(entry.category)
                        is NotesStore.HomeEntry.GroupEntry -> onGroup(entry.group)
                    }
                },
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Dot(colorOf(entry.color))
                    Text(entry.title, style = MaterialTheme.typography.titleMedium)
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
private fun NoteList(
    items: List<Item>,
    onClick: (Item) -> Unit,
    onToggleCompleted: (Item, Boolean) -> Unit,
    onOpenMedia: (Item) -> Unit = {},
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items, key = { it.id ?: it.text }) { item ->
            val task = item.type == ItemType.TASK || item.type == ItemType.COMPLETED_TASK
            val completed = item.type == ItemType.COMPLETED_TASK
            val image = item.type == ItemType.IMAGE
            val video = item.type == ItemType.VIDEO
            val audio = item.type == ItemType.AUDIO
            val document = item.type == ItemType.DOCUMENT
            val location = item.type == ItemType.LOCATION
            val contact = item.type == ItemType.CONTACT
            // The thumbnail is a PNG stored inline on the row; decoding it
            // once per note keeps the list cheap to scroll.
            val thumbnail = remember(item.id, item.thumbnail) {
                item.thumbnail?.let { decodeImage(it) }
            }
            val info = remember(item.data) {
                if (image || video || audio || document) {
                    MediaData.parse(item.data)
                } else {
                    null
                }
            }
            val contactInfo = remember(item.data) {
                if (contact) ContactData.parse(item.data) else null
            }
            val title = info?.title ?: item.text
            Card(
                modifier = Modifier.clickable {
                    when {
                        image || video || audio || document || location ->
                            onOpenMedia(item)
                        else -> onClick(item)
                    }
                },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (task) {
                        // Flutter toggles a task on tap; here the checkbox does
                        // that and the card opens the editor for the rest.
                        Checkbox(
                            checked = completed,
                            onCheckedChange = { onToggleCompleted(item, it) },
                        )
                    }
                    if ((image || contact) && thumbnail != null) {
                        Image(
                            bitmap = thumbnail,
                            contentDescription = title,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    if (video && thumbnail != null) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(
                                bitmap = thumbnail,
                                contentDescription = stringResource(
                                    Res.string.noteTypeVideo,
                                ),
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop,
                            )
                            Text("\u25B6", color = Color.White, fontSize = 18.sp)
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        when {
                            image && thumbnail != null -> Unit
                            image -> Text(
                                stringResource(Res.string.fileNotAvailableYet),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            location -> Text(
                                stringResource(Res.string.locationItemLabel),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            video -> {
                                Text(
                                    stringResource(Res.string.noteTypeVideo),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    readableFileSize(info?.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                info?.duration?.let { duration ->
                                    Text(
                                        duration,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            audio -> {
                                Text(
                                    stringResource(Res.string.noteTypeAudio),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                Text(
                                    readableFileSize(info?.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                info?.duration?.let { duration ->
                                    Text(
                                        duration,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            contact -> {
                                Text(
                                    contactInfo?.name?.ifEmpty { item.text }
                                        ?: item.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                contactInfo?.phones?.forEach { phone ->
                                    Text(
                                        phone,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            document -> {
                                Text(
                                    info?.title ?: item.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    textDecoration = if (completed) {
                                        TextDecoration.LineThrough
                                    } else {
                                        null
                                    },
                                )
                                Text(
                                    readableFileSize(info?.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            else -> Text(
                                item.text.ifEmpty {
                                    stringResource(Res.string.noteTypeEmpty)
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                textDecoration = if (completed) {
                                    TextDecoration.LineThrough
                                } else {
                                    null
                                },
                            )
                        }
                        if (item.starred == 1 || item.pinned == 1) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (item.pinned == 1) {
                                    Text(
                                        "\uD83D\uDCCC",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 11.sp,
                                    )
                                }
                                if (item.starred == 1) {
                                    Text(
                                        "\u2605",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * `page_search`: a debounced full-text query over note text, newest first.
 * Flutter fetches ten rows at a time while the list scrolls and shows each
 * result's group and category; this screen shows the first page of matches
 * and opens the editor on tap, without paging or place labels yet.
 */
@Composable
private fun SearchPage(
    notes: NotesStore?,
    onClick: (Item) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<Item>()) }
    var error by remember { mutableStateOf<String?>(null) }

    // Flutter waits 400 ms after the last keystroke, ignores one-character
    // queries and keeps the old list while the new query runs; clearing here
    // is the simpler equivalent.
    LaunchedEffect(notes, query) {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            results = emptyList()
            error = null
            return@LaunchedEffect
        }
        delay(400)
        runCatching { notes?.search(trimmed) ?: emptyList() }
            .onSuccess {
                results = it
                error = null
            }
            .onFailure {
                results = emptyList()
                error = it.message ?: it.toString()
            }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(Res.string.searchHint)) },
        )
        error?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error)
        }
        CollectionList(items = results, onClick = onClick)
    }
}

/**
 * The cross-group note lists: `page_starred`, and `page_archived`'s Notes tab
 * with its restore and permanent-delete actions.
 */
@Composable
private fun CollectionList(
    items: List<Item>,
    onClick: (Item) -> Unit,
    onRestore: ((Item) -> Unit)? = null,
    onDelete: ((Item) -> Unit)? = null,
) {
    if (items.isEmpty()) {
        EmptyHome()
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(items, key = { it.id ?: it.text }) { item ->
            Card(
                modifier = Modifier.clickable { onClick(item) },
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        item.text.ifEmpty { stringResource(Res.string.noteTypeEmpty) },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (onRestore != null || onDelete != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            onRestore?.let { restore ->
                                TextButton(onClick = { restore(item) }) {
                                    Text(stringResource(Res.string.restoreLabel))
                                }
                            }
                            onDelete?.let { delete ->
                                TextButton(onClick = { delete(item) }) {
                                    Text(
                                        stringResource(Res.string.deleteGroupButtonLabel),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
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
 * The note editor: rewrite the text plus the Flutter item actions that live on
 * the long-press menu — turn a note into a checklist task (and back), tick a
 * task off, star it, pin it, move it to the trash or delete it. Each action is
 * applied immediately, like `ModelItem.update([...])`, so the dialog stays put
 * for the next one.
 *
 * Unlike Flutter (which saves from its OK button), the text is saved after a
 * short pause in typing and again when the dialog closes, so closing it with
 * a pending edit never loses the last keystrokes. Blank text is not saved,
 * matching Dart's `saveItem` guard.
 */
@Composable
private fun NoteEditorDialog(
    item: Item,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
    onTypeChange: (ItemType) -> Unit,
    onStarChange: (Boolean) -> Unit,
    onPinChange: (Boolean) -> Unit,
    onArchive: () -> Unit,
) {
    var current by remember(item.id) { mutableStateOf(item) }
    var value by remember(item.id) { mutableStateOf(item.text) }
    var saved by remember(item.id) { mutableStateOf(item.text.trim()) }
    val task = current.type == ItemType.TASK || current.type == ItemType.COMPLETED_TASK
    val completed = current.type == ItemType.COMPLETED_TASK

    fun setType(type: ItemType) {
        current = current.copy(type = type)
        onTypeChange(type)
    }

    // Typing restarts the timer, so one change is queued per pause rather
    // than one per keystroke.
    LaunchedEffect(value) {
        val trimmed = value.trim()
        if (trimmed.isEmpty() || trimmed == saved) return@LaunchedEffect
        delay(700)
        onSave(trimmed)
        saved = trimmed
    }

    fun close() {
        val trimmed = value.trim()
        if (trimmed.isNotEmpty() && trimmed != saved) onSave(trimmed)
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = ::close,
        title = { Text(stringResource(Res.string.editNoteTooltip)) },
        text = {
            Column {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (task) {
                        Checkbox(
                            checked = completed,
                            onCheckedChange = { checked ->
                                setType(
                                    if (checked) ItemType.COMPLETED_TASK else ItemType.TASK,
                                )
                            },
                        )
                    }
                    TextButton(onClick = { setType(if (task) ItemType.TEXT else ItemType.TASK) }) {
                        Text(stringResource(Res.string.changeTaskTypeTooltip))
                    }
                    TextButton(
                        onClick = {
                            val starred = current.starred == 0
                            current = current.copy(starred = if (starred) 1 else 0)
                            onStarChange(starred)
                        },
                    ) {
                        Text(stringResource(Res.string.starUnstarNotesTooltip))
                    }
                    TextButton(
                        onClick = {
                            val pinned = current.pinned == 0
                            current = current.copy(pinned = if (pinned) 1 else 0)
                            onPinChange(pinned)
                        },
                    ) {
                        Text(stringResource(Res.string.pinUnpinNotesTooltip))
                    }
                    TextButton(onClick = onArchive) {
                        Text(stringResource(Res.string.moveToTrashTooltip))
                    }
                    TextButton(onClick = onDelete) {
                        Text(
                            stringResource(Res.string.deleteGroupButtonLabel),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        // The text is already saved, so OK becomes a plain close button and
        // Cancel (which would only discard the last pause) is gone.
        confirmButton = {
            TextButton(onClick = ::close) {
                Text(stringResource(Res.string.closeTooltip))
            }
        },
    )
}

/**
 * The KMP replacement for Flutter's map picker (`page_location_pick`): two
 * coordinate fields plus "use current location". Flutter places the point on a
 * Google map; without a map dependency the fields are the picker, validated
 * with the map's latitude/longitude ranges.
 */
@Composable
private fun LocationPickerDialog(
    location: LocationAccess,
    onDismiss: () -> Unit,
    onPick: (Double, Double) -> Unit,
) {
    var latitudeText by remember { mutableStateOf("") }
    var longitudeText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val serviceDisabled = stringResource(Res.string.pleaseEnableLocationServicesContent)
    val permissionRequired = stringResource(Res.string.permissionRequiredText)
    val latitude = latitudeText.toDoubleOrNull()
    val longitude = longitudeText.toDoubleOrNull()
    val valid = latitude != null && longitude != null &&
        latitude in -90.0..90.0 && longitude in -180.0..180.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.selectLocationTitle)) },
        text = {
            Column {
                OutlinedTextField(
                    value = latitudeText,
                    onValueChange = { latitudeText = it },
                    label = { Text(stringResource(Res.string.latitudeLabel)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    value = longitudeText,
                    onValueChange = { longitudeText = it },
                    label = { Text(stringResource(Res.string.longitudeLabel)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                TextButton(
                    onClick = {
                        scope.launch {
                            when (val result = location.current()) {
                                is LocationResult.Position -> {
                                    latitudeText = result.position.latitude.toString()
                                    longitudeText = result.position.longitude.toString()
                                    error = null
                                }
                                LocationResult.ServiceDisabled -> error = serviceDisabled
                                is LocationResult.PermissionDenied -> error = permissionRequired
                                LocationResult.Unavailable -> error = null
                            }
                        }
                    },
                ) {
                    Text(stringResource(Res.string.useCurrentLocationTooltip))
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = { onPick(latitude!!, longitude!!) },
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
 * `page_contact_pick`: request the read/write permission, list the device
 * contacts, and hand the picked one back. Flutter shows a spinner while the
 * contacts load and a settings shortcut when the permission was denied.
 */
@Composable
private fun ContactPickerDialog(
    services: AppServices,
    onDismiss: () -> Unit,
    onPick: (ContactEntry) -> Unit,
) {
    var contacts by remember { mutableStateOf<List<ContactEntry>?>(null) }
    var denied by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(services) {
        val directory = services.integrations.contacts
        if (directory.requestReadWrite()) {
            contacts = directory.all()
        } else {
            denied = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.pickContactTitle)) },
        text = {
            when {
                denied -> Column {
                    Text(stringResource(Res.string.permissionRequiredText))
                    TextButton(
                        onClick = {
                            scope.launch {
                                services.integrations.contacts.openSettings()
                            }
                        },
                    ) {
                        Text(stringResource(Res.string.grantPermissionButtonLabel))
                    }
                }
                contacts == null -> CircularProgressIndicator()
                else -> LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(contacts.orEmpty(), key = { it.id }) { contact ->
                        val name = contact.displayName?.ifEmpty { null }
                            ?: stringResource(Res.string.noteTypeEmpty)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onPick(contact)
                                    onDismiss()
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val thumbnail = remember(contact.id, contact.photoThumbnail) {
                                contact.photoThumbnail?.let { decodeImage(it) }
                            }
                            if (thumbnail != null) {
                                Image(
                                    bitmap = thumbnail,
                                    contentDescription = name,
                                    modifier = Modifier.size(40.dp).clip(CircleShape),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.bodyLarge)
                                contact.phones.forEach { phone ->
                                    Text(
                                        phone,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.cancelButtonLabel))
            }
        },
    )
}

/**
 * `page_media_viewer`: an image fills the screen (the local file, or the
 * inline thumbnail when the file has not downloaded yet); a video or audio
 * note plays through [PlatformMediaPlayer]. Flutter's pager and zooming are
 * still not here.
 */
@Composable
private fun MediaViewer(item: Item, onDismiss: () -> Unit) {
    val info = remember(item.data) { MediaData.parse(item.data) }
    val path = info?.path
    val image = remember(item.type, path, item.thumbnail) {
        if (item.type != ItemType.IMAGE) {
            null
        } else {
            path?.let { decodeImageFile(it) }
                ?: item.thumbnail?.let { decodeImage(it) }
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            when (item.type) {
                ItemType.VIDEO, ItemType.AUDIO -> {
                    if (path == null) {
                        Text(
                            stringResource(Res.string.fileNotAvailableYet),
                            color = Color.White,
                        )
                    } else {
                        PlatformMediaPlayer(
                            path = path,
                            video = item.type == ItemType.VIDEO,
                            modifier = if (item.type == ItemType.VIDEO) {
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio((info?.aspect ?: 16.0 / 9).toFloat())
                            } else {
                                Modifier.fillMaxWidth().height(200.dp)
                            },
                        )
                    }
                }
                else -> {
                    if (image == null) {
                        Text(
                            stringResource(Res.string.fileNotAvailableYet),
                            color = Color.White,
                        )
                    } else {
                        Image(
                            bitmap = image,
                            contentDescription = item.text,
                            modifier = Modifier.fillMaxWidth(),
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) {
                Text(
                    stringResource(Res.string.closeTooltip),
                    color = Color.White,
                )
            }
        }
    }
}

/**
 * Dart's `readableFileSizeFromBytes`: bytes below 1024 stay whole, larger
 * sizes are divided down and rounded to two decimals.
 */
@Composable
private fun readableFileSize(bytes: Long?): String {
    if (bytes == null || bytes <= 0L) return stringResource(Res.string.fileSizeZero)
    val units = listOf(
        stringResource(Res.string.fileSizeUnitBytes),
        stringResource(Res.string.fileSizeUnitKilobytes),
        stringResource(Res.string.fileSizeUnitMegabytes),
        stringResource(Res.string.fileSizeUnitGigabytes),
    )
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < units.lastIndex) {
        value /= 1024.0
        unit++
    }
    val rounded = if (unit == 0) {
        value.toLong().toString()
    } else {
        (kotlin.math.round(value * 100) / 100).toString()
    }
    return stringResource(Res.string.fileSizeFormat, rounded, units[unit])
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
