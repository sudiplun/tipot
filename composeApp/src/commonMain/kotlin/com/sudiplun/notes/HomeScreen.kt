@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.sudiplun.notes

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import com.sudiplun.notes.core.ContactData
import com.sudiplun.notes.core.ContactEntry
import com.sudiplun.notes.core.ContactInfo
import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.LocationAccess
import com.sudiplun.notes.core.LocationData
import com.sudiplun.notes.core.GeoPosition
import com.sudiplun.notes.core.LocationResult
import com.sudiplun.notes.core.MediaData
import com.sudiplun.notes.core.SyncState
import com.sudiplun.notes.core.WaveformSamples
import com.sudiplun.notes.core.formatFullDate
import com.sudiplun.notes.core.model.Category
import com.sudiplun.notes.core.model.DateSection
import com.sudiplun.notes.core.model.DateSections
import com.sudiplun.notes.core.model.Group
import com.sudiplun.notes.core.model.GroupData
import com.sudiplun.notes.core.model.Item
import com.sudiplun.notes.core.model.SearchHit
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.addCategoryTitle
import com.sudiplun.notes.resources.addGroupTitle
import com.sudiplun.notes.resources.addNoteHint
import com.sudiplun.notes.resources.addNoteTooltip
import com.sudiplun.notes.resources.cancelButtonLabel
import com.sudiplun.notes.resources.categoriesTabLabel
import com.sudiplun.notes.resources.categoryLabel
import com.sudiplun.notes.resources.categoryGroupSeparator
import com.sudiplun.notes.resources.categoryTitleHint
import com.sudiplun.notes.resources.changeTaskTypeTooltip
import com.sudiplun.notes.resources.dateTimeToggleLabel
import com.sudiplun.notes.resources.closeTooltip
import com.sudiplun.notes.resources.colorLabel
import com.sudiplun.notes.resources.contactAddressesLabel
import com.sudiplun.notes.resources.contactAttachmentLabel
import com.sudiplun.notes.resources.contactEmailsLabel
import com.sudiplun.notes.resources.contactFirstNameLabel
import com.sudiplun.notes.resources.contactLastNameLabel
import com.sudiplun.notes.resources.contactNameLabel
import com.sudiplun.notes.resources.contactPhonesLabel
import com.sudiplun.notes.resources.deleteGroupButtonLabel
import com.sudiplun.notes.resources.editGroupMenuItemLabel
import com.sudiplun.notes.resources.editGroupTitle
import com.sudiplun.notes.resources.editNoteTooltip
import com.sudiplun.notes.resources.emptyHomePageMessage
import com.sudiplun.notes.resources.fileNotAvailableYet
import com.sudiplun.notes.resources.fileSizeFormat
import com.sudiplun.notes.resources.fileSizeUnitBytes
import com.sudiplun.notes.resources.fileSizeUnitGigabytes
import com.sudiplun.notes.resources.fileSizeUnitKilobytes
import com.sudiplun.notes.resources.fileSizeUnitMegabytes
import com.sudiplun.notes.resources.fileSizeZero
import com.sudiplun.notes.resources.downloadTooltip
import com.sudiplun.notes.resources.filesAttachmentLabel
import com.sudiplun.notes.resources.goToDateLabel
import com.sudiplun.notes.resources.grantPermissionButtonLabel
import com.sudiplun.notes.resources.groupTitleHint
import com.sudiplun.notes.resources.groupsTabLabel
import com.sudiplun.notes.resources.imagesAttachmentLabel
import com.sudiplun.notes.resources.latitudeLabel
import com.sudiplun.notes.resources.locationAttachmentLabel
import com.sudiplun.notes.resources.locationItemLabel
import com.sudiplun.notes.resources.locationServicesTitle
import com.sudiplun.notes.resources.longitudeLabel
import com.sudiplun.notes.resources.mondayLabel
import com.sudiplun.notes.resources.openSettingsButtonLabel
import com.sudiplun.notes.resources.permissionRequiredText
import com.sudiplun.notes.resources.saturdayLabel
import com.sudiplun.notes.resources.sundayLabel
import com.sudiplun.notes.resources.pickContactTitle
import com.sudiplun.notes.resources.pleaseEnableLocationServicesContent
import com.sudiplun.notes.resources.selectGroupTitle
import com.sudiplun.notes.resources.selectLocationTitle
import com.sudiplun.notes.resources.thursdayLabel
import com.sudiplun.notes.resources.wednesdayLabel
import com.sudiplun.notes.resources.fridayLabel
import com.sudiplun.notes.resources.yesterdayLabel
import com.sudiplun.notes.resources.todayLabel
import com.sudiplun.notes.resources.tuesdayLabel
import com.sudiplun.notes.resources.useCurrentLocationTooltip
import com.sudiplun.notes.resources.moveToTrashTooltip
import com.sudiplun.notes.resources.noteBorderToggleLabel
import com.sudiplun.notes.resources.microphonePermissionRequired
import com.sudiplun.notes.resources.noteTypeAudio
import com.sudiplun.notes.resources.noteTypeEmpty
import com.sudiplun.notes.resources.noteTypeVideo
import com.sudiplun.notes.resources.notesTabLabel
import com.sudiplun.notes.resources.okButtonLabel
import com.sudiplun.notes.resources.pinUnpinNotesTooltip
import com.sudiplun.notes.resources.recentNotesMenuItemLabel
import com.sudiplun.notes.resources.reorderMenuItemLabel
import com.sudiplun.notes.resources.reorderingTitle
import com.sudiplun.notes.resources.restoreLabel
import com.sudiplun.notes.resources.settingsTitle
import com.sudiplun.notes.resources.searchHint
import com.sudiplun.notes.resources.searchNotesTooltip
import com.sudiplun.notes.resources.selectCategoryPlaceholder
import com.sudiplun.notes.resources.signOutButtonLabel
import com.sudiplun.notes.resources.starUnstarNotesTooltip
import com.sudiplun.notes.resources.starredNotesMenuItemLabel
import com.sudiplun.notes.resources.titleInputLabel
import com.sudiplun.notes.resources.trashMenuItemLabel
import com.sudiplun.notes.sync.NotesStore
import com.sudiplun.notes.sync.SyncContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Clock
import kotlinx.datetime.DayOfWeek
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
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

    /** `createNoteGroup` from the DND page: a group in the hidden category. */
    data object DndGroup : HomeDialog
}

/**
 * Cross-group pages from the home menu: `page_search`, `page_starred`,
 * `page_archived`, and the KMP-only recent list and DND (home-level groups)
 * page.
 */
private enum class HomeCollection { Recent, Search, Starred, Trash, Dnd }

/** A home-list row waiting for its "move to trash" action. */
private sealed interface ArchiveTarget {
    val title: String

    data class CategoryTarget(val category: Category) : ArchiveTarget {
        override val title: String get() = category.title
    }

    data class GroupTarget(val group: Group) : ArchiveTarget {
        override val title: String get() = group.title
    }
}

/** The trash's tabs, in Flutter's order: notes, groups, categories. */
private const val TRASH_NOTES = 0
private const val TRASH_GROUPS = 1
private const val TRASH_CATEGORIES = 2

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
    settings: AppSettings? = null,
) {
    val notes = services.sync?.notes
    var level by remember(notes) { mutableStateOf<HomeLevel>(HomeLevel.Categories) }
    // `page_settings` from the menu; the shell applies what it changes.
    var settingsOpen by remember { mutableStateOf(false) }
    var autoOpenedGroup by remember { mutableStateOf(false) }
    var collection by remember { mutableStateOf<HomeCollection?>(null) }
    var dialog by remember { mutableStateOf<HomeDialog?>(null) }
    var editing by remember { mutableStateOf<Item?>(null) }
    var viewing by remember { mutableStateOf<Item?>(null) }
    // A location note whose coordinate is being picked again.
    var editingLocation by remember { mutableStateOf<Item?>(null) }
    var recordingDialog by remember { mutableStateOf(false) }
    var locationDialog by remember { mutableStateOf(false) }
    var contactDialog by remember { mutableStateOf(false) }
    var goToDatePicker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    // `page_archived`: a tab per trash type and the rows selected in it.
    // Switching tabs drops the selection, like Flutter's per-tab pages.
    var trashTab by remember { mutableStateOf(TRASH_NOTES) }
    var trashSelection by remember(trashTab) { mutableStateOf(emptySet<String>()) }
    var archiveTarget by remember { mutableStateOf<ArchiveTarget?>(null) }
    // `page_group_add_edit`: the group whose edit page is open.
    var editingGroup by remember { mutableStateOf<Group?>(null) }

    // Flutter's `autoopengroup` setting: open that group once at startup,
    // after the settings row and the local rows have loaded.
    LaunchedEffect(settings?.autoOpenGroupId, notes) {
        val groupId = settings?.autoOpenGroupId.orEmpty()
        if (autoOpenedGroup || groupId.isEmpty()) return@LaunchedEffect
        val store = notes ?: return@LaunchedEffect
        autoOpenedGroup = true
        val group = runCatching {
            store.activeGroups().firstOrNull { it.id == groupId }
        }.getOrNull() ?: return@LaunchedEffect
        val category = store.categories()
            .firstOrNull { it.id == group.categoryId } ?: return@LaunchedEffect
        level = HomeLevel.Items(category, group)
    }
    // Flutter's reorder mode: the FAB becomes a check, rows move by drag and
    // the new order is persisted when the drag ends.
    var reordering by remember(notes, level, collection) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val itemsListState = rememberLazyListState()
    val collectionListState = rememberLazyListState()
    val datePickerState = rememberDatePickerState()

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
    val activeGroupsFlow = remember(notes) {
        notes?.activeGroupsFlow() ?: flowOf(emptyList())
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
    val archivedGroupsFlow = remember(notes) {
        notes?.archivedGroupsFlow() ?: flowOf(emptyList())
    }
    val archivedCategoriesFlow = remember(notes) {
        notes?.archivedCategoriesFlow() ?: flowOf(emptyList())
    }
    val recentFlow = remember(notes) {
        notes?.recentItemsFlow() ?: flowOf(emptyList())
    }
    val dndGroupsFlow = remember(notes) {
        notes?.dndGroupsFlow() ?: flowOf(emptyList())
    }
    val homeEntries by homeFlow.collectAsState(emptyList())
    val groups by groupsFlow.collectAsState(emptyList())
    val activeGroups by activeGroupsFlow.collectAsState(emptyList())
    val items by itemsFlow.collectAsState(emptyList())
    val starred by starredFlow.collectAsState(emptyList())
    val archived by archivedFlow.collectAsState(emptyList())
    val archivedGroups by archivedGroupsFlow.collectAsState(emptyList())
    val archivedCategories by archivedCategoriesFlow.collectAsState(emptyList())
    val recent by recentFlow.collectAsState(emptyList())
    val dndGroups by dndGroupsFlow.collectAsState(emptyList())
    val fileNotAvailable = stringResource(Res.string.fileNotAvailableYet)
    val microphonePermissionRequired =
        stringResource(Res.string.microphonePermissionRequired)

    // Flutter's Date/Time group setting (`date_time`) gates the date rows.
    var dateTimeOverride by remember(groupId) { mutableStateOf<Boolean?>(null) }
    val showDateTime = dateTimeOverride ?: (level as? HomeLevel.Items)
        ?.group?.let { GroupData.showDateTime(it.data) } ?: true
    val itemSections = remember(items, showDateTime) {
        if (showDateTime) DateSections.sections(items) else emptyList()
    }
    // `page_items.loadGroupSettings`: the `note_border` group setting draws
    // each note on its rounded card and defaults to on.
    val showNoteBorder = (level as? HomeLevel.Items)?.group
        ?.let { GroupData.noteBorder(it.data) } ?: true
    val collectionSections = remember(collection, recent, starred) {
        when (collection) {
            HomeCollection.Recent -> DateSections.sections(recent)
            HomeCollection.Starred -> DateSections.sections(starred)
            else -> emptyList()
        }
    }
    LaunchedEffect(groupId) { itemsListState.scrollToItem(0) }
    LaunchedEffect(collection) { collectionListState.scrollToItem(0) }

    /** Runs a store action, leaving the open editor where it is. */
    fun act(block: suspend (NotesStore) -> Unit) {
        val store = notes ?: return
        scope.launch {
            runCatching { block(store) }
                .onSuccess { error = null }
                .onFailure { error = it.message ?: it.toString() }
        }
    }

    /** Toggles the open group's Date/Time setting (`date_time`). */
    fun toggleDateTime() {
        val group = (level as? HomeLevel.Items)?.group ?: return
        val target = !showDateTime
        dateTimeOverride = target
        val store = notes ?: return
        scope.launch {
            runCatching { store.setGroupDateTime(group.id!!, target) }
                .onSuccess { error = null }
                .onFailure {
                    dateTimeOverride = null
                    error = it.message ?: it.toString()
                }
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

    /**
     * `PageItems._startRecording`: ask for the microphone permission first,
     * then open the recorder. Flutter records only inside a group's notes,
     * and so does this dialog.
     */
    fun startRecording() {
        if (services.sync?.mediaIntake == null) return
        scope.launch {
            if (!services.integrations.microphone.requestAccess()) {
                error = microphonePermissionRequired
                return@launch
            }
            error = null
            recordingDialog = true
        }
    }

    /** Turns the finished recording into a media note, then removes the temp file. */
    fun saveRecording(path: String) {
        val intake = services.sync?.mediaIntake
        val store = notes
        val group = (level as? HomeLevel.Items)?.group
        if (intake == null || store == null || group == null) return
        scope.launch {
            runCatching {
                val prepared = intake.prepare(path)
                    ?: error(fileNotAvailable)
                store.createMediaItem(group.id!!, prepared)
            }
                .onSuccess { error = null }
                .onFailure { error = it.message ?: it.toString() }
            intake.discardRecording(path)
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

    /**
     * `page_archived`'s restore: Flutter loops the selection on the active
     * tab and calls `update(["archived_at"])`; the flow then re-emits.
     */
    fun restoreTrashSelection() {
        val store = notes ?: return
        val ids = trashSelection.toList()
        if (ids.isEmpty()) return
        scope.launch {
            runCatching {
                ids.forEach { id ->
                    when (trashTab) {
                        TRASH_GROUPS -> store.restoreGroup(id)
                        TRASH_CATEGORIES -> store.restoreCategory(id)
                        else -> store.restoreItem(id)
                    }
                }
            }
                .onSuccess {
                    trashSelection = emptySet()
                    error = null
                }
                .onFailure { error = it.message ?: it.toString() }
        }
    }

    /** `page_archived`'s permanent delete: the row cascades to its content. */
    fun deleteTrashSelection() {
        val store = notes ?: return
        val ids = trashSelection.toList()
        if (ids.isEmpty()) return
        scope.launch {
            runCatching {
                ids.forEach { id ->
                    when (trashTab) {
                        TRASH_GROUPS -> store.deleteGroupCascade(id)
                        TRASH_CATEGORIES -> store.deleteCategoryCascade(id)
                        else -> store.deleteItem(id)
                    }
                }
            }
                .onSuccess {
                    trashSelection = emptySet()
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
                            null -> if (reordering) {
                                stringResource(Res.string.reorderingTitle)
                            } else {
                                level.title() ?: "Note Safe"
                            }
                        },
                    )
                },
                navigationIcon = {
                    if (reordering) {
                        // Flutter's PopScope: back leaves reorder mode first.
                        TextButton(onClick = { reordering = false }) {
                            Text("←", style = MaterialTheme.typography.titleLarge)
                        }
                    } else if (collection != null) {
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
                    if (collection == HomeCollection.Trash && trashSelection.isNotEmpty()) {
                        TextButton(onClick = { restoreTrashSelection() }) {
                            Text(stringResource(Res.string.restoreLabel))
                        }
                        TextButton(onClick = { deleteTrashSelection() }) {
                            Text(
                                stringResource(Res.string.deleteGroupButtonLabel),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                    if (notes != null) {
                        Box {
                            TextButton(onClick = { menuOpen = true }) {
                                Text("⋮", style = MaterialTheme.typography.titleLarge)
                            }
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                            ) {
                                if (collection == null &&
                                    (level is HomeLevel.Categories ||
                                        level is HomeLevel.Groups)
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(stringResource(Res.string.reorderMenuItemLabel))
                                        },
                                        onClick = {
                                            reordering = true
                                            menuOpen = false
                                        },
                                    )
                                }
                                if (level is HomeLevel.Items ||
                                    collection == HomeCollection.Recent ||
                                    collection == HomeCollection.Starred
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(stringResource(Res.string.goToDateLabel))
                                        },
                                        onClick = {
                                            goToDatePicker = true
                                            menuOpen = false
                                        },
                                    )
                                }
                                if (level is HomeLevel.Items) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(stringResource(Res.string.editGroupMenuItemLabel))
                                        },
                                        onClick = {
                                            editingGroup = (level as? HomeLevel.Items)?.group
                                            menuOpen = false
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(stringResource(Res.string.dateTimeToggleLabel))
                                        },
                                        trailingIcon = {
                                            if (showDateTime) Text("\u2713")
                                        },
                                        onClick = {
                                            toggleDateTime()
                                            menuOpen = false
                                        },
                                    )
                                }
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
                                if (settings != null) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(stringResource(Res.string.settingsTitle))
                                        },
                                        onClick = {
                                            settingsOpen = true
                                            menuOpen = false
                                        },
                                    )
                                }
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
            if (notes != null &&
                (collection == null || collection == HomeCollection.Dnd)
            ) {
                FloatingActionButton(
                    onClick = {
                        if (collection == HomeCollection.Dnd) {
                            // Flutter's FAB on the home list creates a
                            // home-level (DND) group.
                            dialog = HomeDialog.DndGroup
                        } else if (reordering) {
                            // Flutter's check FAB ends reorder mode.
                            reordering = false
                        } else {
                            dialog = when (level) {
                                HomeLevel.Categories -> HomeDialog.Category
                                is HomeLevel.Groups -> HomeDialog.Group
                                is HomeLevel.Items -> HomeDialog.Item
                            }
                        }
                    },
                ) {
                    Text(
                        if (reordering) "\u2713" else "+",
                        style = MaterialTheme.typography.headlineSmall,
                    )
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
                    sections = collectionSections,
                    listState = collectionListState,
                    onClick = { editing = it },
                )
                HomeCollection.Search -> SearchPage(
                    notes = notes,
                    onClick = { editing = it },
                )
                HomeCollection.Dnd -> GroupList(
                    groups = dndGroups,
                    onClick = { group ->
                        // Open the group's notes; back returns to the DND page.
                        act {
                            val category = it.dndCategory()
                            level = HomeLevel.Items(category, group)
                            collection = null
                        }
                    },
                    onLongClick = { group -> editingGroup = group },
                )
                HomeCollection.Starred -> CollectionList(
                    items = starred,
                    sections = collectionSections,
                    listState = collectionListState,
                    onClick = { editing = it },
                )
                HomeCollection.Trash -> Column(Modifier.fillMaxSize()) {
                    TabRow(selectedTabIndex = trashTab) {
                        Tab(
                            selected = trashTab == TRASH_NOTES,
                            onClick = { trashTab = TRASH_NOTES },
                            text = { Text(stringResource(Res.string.notesTabLabel)) },
                        )
                        Tab(
                            selected = trashTab == TRASH_GROUPS,
                            onClick = { trashTab = TRASH_GROUPS },
                            text = { Text(stringResource(Res.string.groupsTabLabel)) },
                        )
                        Tab(
                            selected = trashTab == TRASH_CATEGORIES,
                            onClick = { trashTab = TRASH_CATEGORIES },
                            text = { Text(stringResource(Res.string.categoriesTabLabel)) },
                        )
                    }
                    TrashList(
                        tab = trashTab,
                        notes = archived,
                        groups = archivedGroups,
                        categories = archivedCategories,
                        selection = trashSelection,
                        listState = collectionListState,
                        onToggle = { id ->
                            trashSelection = if (id in trashSelection) {
                                trashSelection - id
                            } else {
                                trashSelection + id
                            }
                        },
                    )
                }
                null -> when (val current = level) {
                    HomeLevel.Categories -> HomeList(
                        entries = homeEntries,
                        onCategory = { category -> level = HomeLevel.Groups(category) },
                        onGroup = { group ->
                            act {
                                level = HomeLevel.Items(it.dndCategory(), group, fromHome = true)
                            }
                        },
                        onLongClick = { entry ->
                            when (entry) {
                                is NotesStore.HomeEntry.CategoryEntry ->
                                    archiveTarget =
                                        ArchiveTarget.CategoryTarget(entry.category)
                                is NotesStore.HomeEntry.GroupEntry ->
                                    editingGroup = entry.group
                            }
                        },
                        reordering = reordering,
                        onReorderFinished = { ordered ->
                            act { it.saveHomeOrder(ordered) }
                        },
                    )
                    is HomeLevel.Groups -> GroupList(
                        groups = groups,
                        onClick = { group ->
                            level = HomeLevel.Items(current.category, group)
                        },
                        onLongClick = { group -> editingGroup = group },
                        reordering = reordering,
                        onReorderFinished = { ordered ->
                            act { it.saveGroupOrder(ordered.mapNotNull { group -> group.id }) }
                        },
                    )
                    is HomeLevel.Items -> Column(Modifier.fillMaxSize()) {
                        if (notes != null) {
                            // Flutter's attachment menu: images and files.
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(onClick = { startRecording() }) {
                                    Text(stringResource(Res.string.noteTypeAudio))
                                }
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
                            sections = itemSections,
                            showDateTime = showDateTime,
                            noteBorder = showNoteBorder,
                            listState = itemsListState,
                            onClick = { editing = it },
                            onToggleCompleted = { item, completed ->
                                act { it.setItemCompleted(item.id!!, completed) }
                            },
                            onOpenMedia = ::openMedia,
                            onDownload = { item ->
                                val sync = services.sync
                                if (sync != null) {
                                    scope.launch {
                                        runCatching { sync.downloadMedia(item.id!!) }
                                            .onSuccess { if (!it) error = fileNotAvailable }
                                            .onFailure { error = it.message ?: it.toString() }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (recordingDialog) {
        services.sync?.mediaIntake?.let { intake ->
            AudioRecordingDialog(
                intake = intake,
                onDismiss = { recordingDialog = false },
                onSaved = { path ->
                    recordingDialog = false
                    saveRecording(path)
                },
            )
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
                GroupCreationDialog(
                    onDismiss = { dialog = null },
                    onConfirm = { title, showDateTime ->
                        mutate { it.createGroup(category.id!!, title, showDateTime) }
                    },
                )
            }
        }
        HomeDialog.DndGroup -> GroupCreationDialog(
            onDismiss = { dialog = null },
            onConfirm = { title, showDateTime ->
                // Flutter creates the group and then opens its notes page.
                dialog = null
                val store = notes
                if (store != null) {
                    scope.launch {
                        runCatching {
                            val category = store.dndCategory()
                            category to store.createGroup(category.id!!, title, showDateTime)
                        }
                            .onSuccess { (category, group) ->
                                error = null
                                collection = null
                                level = HomeLevel.Items(category, group)
                            }
                            .onFailure { error = it.message ?: it.toString() }
                    }
                }
            },
        )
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

    if (goToDatePicker) {
        DatePickerDialog(
            onDismissRequest = { goToDatePicker = false },
            confirmButton = {
                TextButton(
                    enabled = datePickerState.selectedDateMillis != null,
                    onClick = {
                        val millis = datePickerState.selectedDateMillis
                        if (millis != null) {
                            val timeZone = TimeZone.currentSystemDefault()
                            val date = Instant.fromEpochMilliseconds(millis)
                                .toLocalDateTime(timeZone).date
                            val sections =
                                if (collection == null) itemSections else collectionSections
                            val listState =
                                if (collection == null) itemsListState else collectionListState
                            scope.launch {
                                listState.animateScrollToItem(
                                    DateSections.rowIndex(sections, date),
                                )
                            }
                        }
                        goToDatePicker = false
                    },
                ) {
                    Text(stringResource(Res.string.okButtonLabel))
                }
            },
            dismissButton = {
                TextButton(onClick = { goToDatePicker = false }) {
                    Text(stringResource(Res.string.cancelButtonLabel))
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    editing?.let { item ->
        NoteEditorDialog(
            item = item,
            groups = activeGroups,
            onDismiss = { editing = null },
            onSave = { text -> mutate { it.updateItem(item.id!!, text) } },
            onMove = { groupId ->
                mutate { it.moveItem(item.id!!, groupId) }
                editing = null
            },
            onDelete = { mutate { it.deleteItem(item.id!!) } },
            onTypeChange = { type -> act { it.setItemType(item.id!!, type) } },
            onStarChange = { starred -> act { it.setItemStarred(item.id!!, starred) } },
            onPinChange = { pinned -> act { it.setItemPinned(item.id!!, pinned) } },
            onArchive = { mutate { it.archiveItem(item.id!!) } },
            onDataChange = { data -> act { it.updateItemData(item.id!!, data) } },
            onContactChange = { data, text ->
                act { it.updateContactItem(item.id!!, data, text) }
            },
            onPickLocation = {
                editingLocation = item
                editing = null
            },
        )
    }

    editingLocation?.let { item ->
        LocationPickerDialog(
            location = services.location,
            initial = LocationData.parse(item.data),
            onDismiss = { editingLocation = null },
            onPick = { latitude, longitude ->
                editingLocation = null
                act {
                    it.updateItemData(
                        item.id!!,
                        LocationData.encode(latitude, longitude),
                    )
                }
            },
        )
    }

    viewing?.let { item ->
        MediaViewer(
            item = item,
            notes = notes,
            sync = services.sync,
            onDismiss = { viewing = null },
        )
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

    // Flutter's home-list long press offers "move to trash" for a category
    // (`page_home.archiveCategoryGroup`) and a group
    // (`page_category_groups.archiveGroup`).
    archiveTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { archiveTarget = null },
            text = { Text(target.title) },
            confirmButton = {
                TextButton(
                    onClick = {
                        archiveTarget = null
                        val store = notes
                        if (store != null) {
                            scope.launch {
                                runCatching {
                                    when (target) {
                                        is ArchiveTarget.CategoryTarget ->
                                            store.archiveCategory(target.category.id!!)
                                        is ArchiveTarget.GroupTarget ->
                                            store.archiveGroup(target.group.id!!)
                                    }
                                }
                                    .onSuccess { error = null }
                                    .onFailure { error = it.message ?: it.toString() }
                            }
                        }
                    },
                ) {
                    Text(stringResource(Res.string.moveToTrashTooltip))
                }
            },
            dismissButton = {
                TextButton(onClick = { archiveTarget = null }) {
                    Text(stringResource(Res.string.cancelButtonLabel))
                }
            },
        )
    }

    if (settingsOpen && settings != null) {
        SettingsScreen(
            services = services,
            settings = settings,
            darkMode = settings.darkMode ?: isSystemInDarkTheme(),
            onDismiss = { settingsOpen = false },
        )
    }

    // Flutter's `page_group_add_edit`: rename, recolor, move, the two
    // settings and delete (which moves the group to the trash).
    editingGroup?.let { group ->
        val store = notes
        if (store != null) {
            GroupEditDialog(
                group = group,
                notes = store,
                onDismiss = { editingGroup = null },
                onSave = { title, color, categoryId, data ->
                    editingGroup = null
                    mutate {
                        it.updateGroup(
                            groupId = group.id!!,
                            title = title,
                            categoryId = categoryId,
                            color = color,
                            data = data,
                        )
                    }
                },
                onDelete = {
                    editingGroup = null
                    mutate { it.archiveGroup(group.id!!) }
                },
            )
        }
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
    onLongClick: (NotesStore.HomeEntry) -> Unit = {},
    reordering: Boolean = false,
    onReorderFinished: (List<NotesStore.HomeEntry>) -> Unit = {},
) {
    if (entries.isEmpty()) {
        EmptyHome()
        return
    }
    if (reordering) {
        ReorderableList(
            items = entries,
            key = { it.id.ifEmpty { it.title } },
            onReorderFinished = onReorderFinished,
        ) { entry ->
            Card { HomeEntryRow(entry) }
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(entries, key = { it.id.ifEmpty { it.title } }) { entry ->
            Card(
                modifier = Modifier.combinedClickable(
                    onClick = {
                        when (entry) {
                            is NotesStore.HomeEntry.CategoryEntry -> onCategory(entry.category)
                            is NotesStore.HomeEntry.GroupEntry -> onGroup(entry.group)
                        }
                    },
                    onLongClick = { onLongClick(entry) },
                ),
            ) {
                HomeEntryRow(entry)
            }
        }
    }
}

@Composable
private fun HomeEntryRow(entry: NotesStore.HomeEntry) {
    Row(
        modifier = Modifier.padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(colorOf(entry.color))
        Text(entry.title, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun GroupList(
    groups: List<Group>,
    onClick: (Group) -> Unit,
    onLongClick: ((Group) -> Unit)? = null,
    reordering: Boolean = false,
    onReorderFinished: (List<Group>) -> Unit = {},
) {
    if (reordering) {
        ReorderableList(
            items = groups,
            key = { it.id ?: it.title },
            onReorderFinished = onReorderFinished,
        ) { group ->
            Card { GroupRow(group) }
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(groups, key = { it.id ?: it.title }) { group ->
            Card(
                modifier = Modifier.combinedClickable(
                    onClick = { onClick(group) },
                    onLongClick = { onLongClick?.invoke(group) },
                ),
            ) {
                GroupRow(group)
            }
        }
    }
}

@Composable
private fun GroupRow(group: Group) {
    Row(
        modifier = Modifier.padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Dot(colorOf(group.color))
        Text(group.title, style = MaterialTheme.typography.titleMedium)
    }
}

/**
 * Flutter's `ReorderableListView` in reorder mode: every row carries a handle
 * that swaps it with its neighbour as it passes it, and the new order is
 * persisted once the drag ends. The working order lives here so a store write
 * does not fight the drag; the caller saves it through [onReorderFinished].
 */
@Composable
private fun <T> ReorderableList(
    items: List<T>,
    key: (T) -> String,
    onReorderFinished: (List<T>) -> Unit,
    itemContent: @Composable (T) -> Unit,
) {
    val local = remember(items) { items.toMutableStateList() }
    val listState = rememberLazyListState()
    var dragging by remember { mutableStateOf<Int?>(null) }
    var offset by remember { mutableStateOf(0f) }

    /** Moves the dragged row across its neighbours as the pointer travels. */
    fun dragStep(delta: Float) {
        val index = dragging ?: return
        offset += delta
        val height = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == index }?.size ?: return
        if (height <= 0) return
        var current = index
        while (offset > height / 2f && current < local.lastIndex) {
            local.add(current + 1, local.removeAt(current))
            current++
            offset -= height
        }
        while (offset < -height / 2f && current > 0) {
            local.add(current - 1, local.removeAt(current))
            current--
            offset += height
        }
        dragging = current
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(local, key = { _, item -> key(item) }) { index, item ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.weight(1f)) { itemContent(item) }
                val itemKey = key(item)
                Text(
                    "\u2261",
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .pointerInput(itemKey) {
                            detectDragGestures(
                                onDragStart = {
                                    val at = local.indexOfFirst { key(it) == itemKey }
                                    if (at >= 0) {
                                        dragging = at
                                        offset = 0f
                                    }
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragStep(amount.y)
                                },
                                onDragEnd = {
                                    if (dragging != null) {
                                        onReorderFinished(local.toList())
                                    }
                                    dragging = null
                                    offset = 0f
                                },
                                onDragCancel = {
                                    dragging = null
                                    offset = 0f
                                },
                            )
                        },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The centered date row Flutter renders between days of notes. */
@Composable
private fun DateHeader(date: LocalDate) {
    val timeZone = TimeZone.currentSystemDefault()
    val today = Clock.System.now().toLocalDateTime(timeZone).date
    // kotlinx-datetime 0.8 returns Long epoch days.
    val daysAgo = today.toEpochDays() - date.toEpochDays()
    val label = when {
        daysAgo <= 0L -> stringResource(Res.string.todayLabel)
        daysAgo == 1L -> stringResource(Res.string.yesterdayLabel)
        daysAgo < 7L -> when (date.dayOfWeek) {
            DayOfWeek.MONDAY -> stringResource(Res.string.mondayLabel)
            DayOfWeek.TUESDAY -> stringResource(Res.string.tuesdayLabel)
            DayOfWeek.WEDNESDAY -> stringResource(Res.string.wednesdayLabel)
            DayOfWeek.THURSDAY -> stringResource(Res.string.thursdayLabel)
            DayOfWeek.FRIDAY -> stringResource(Res.string.fridayLabel)
            DayOfWeek.SATURDAY -> stringResource(Res.string.saturdayLabel)
            DayOfWeek.SUNDAY -> stringResource(Res.string.sundayLabel)
        }
        else -> formatFullDate(date.year, date.monthNumber, date.dayOfMonth)
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            label,
            modifier = Modifier
                .background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(18.dp),
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NoteList(
    items: List<Item>,
    sections: List<DateSection>,
    showDateTime: Boolean,
    listState: LazyListState,
    onClick: (Item) -> Unit,
    onToggleCompleted: (Item, Boolean) -> Unit,
    onOpenMedia: (Item) -> Unit = {},
    onDownload: (Item) -> Unit = {},
    noteBorder: Boolean = true,
) {
    val rows: List<Any> = remember(items, sections, showDateTime) {
        if (showDateTime) sections.flatMap { section ->
            listOf(section.date) + section.notes
        } else {
            items
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            rows,
            key = { row ->
                if (row is LocalDate) "date-$row"
                else (row as Item).id ?: (row as Item).text
            },
        ) { row ->
            if (row is LocalDate) {
                DateHeader(row)
            } else {
            val item = row as Item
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
            val downloadable = item.state == SyncState.DOWNLOADABLE.value
            Card(
                modifier = Modifier.combinedClickable(
                    onClick = {
                        when {
                            downloadable -> onDownload(item)
                            image || video || audio || document || location ->
                                onOpenMedia(item)
                            else -> onClick(item)
                        }
                    },
                    // A long press opens the editor, which carries the
                    // media, location and contact payload forms.
                    onLongClick = { onClick(item) },
                ),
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
                    // `page_items`: with the `note_border` setting on, the
                    // note sits on its own rounded surface; off, only the
                    // text remains.
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .background(
                                if (noteBorder) {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                } else {
                                    Color.Transparent
                                },
                                RoundedCornerShape(20.dp),
                            )
                            .padding(8.dp),
                    ) {
                    Column(Modifier.fillMaxWidth()) {
                        if (downloadable) {
                            Text(
                                stringResource(Res.string.downloadTooltip),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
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
                                contactInfo?.emails?.forEach { email ->
                                    Text(
                                        email,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                contactInfo?.addresses?.forEach { address ->
                                    Text(
                                        address,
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
    var searchedQuery by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(emptyList<SearchHit>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val separator = stringResource(Res.string.categoryGroupSeparator)

    // Flutter waits 400 ms after the last keystroke, ignores queries shorter
    // than two characters and replaces the list with the first page.
    LaunchedEffect(notes, query) {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            hits = emptyList()
            hasMore = false
            error = null
            searchedQuery = ""
            return@LaunchedEffect
        }
        delay(400)
        loading = true
        runCatching { notes?.searchHits(trimmed) ?: emptyList() }
            .onSuccess { page ->
                hits = page
                // `_hasMore`: a short page is the last one.
                hasMore = page.size == NotesStore.SEARCH_PAGE_SIZE
                searchedQuery = trimmed
                error = null
            }
            .onFailure {
                hits = emptyList()
                hasMore = false
                error = it.message ?: it.toString()
            }
        loading = false
    }

    // `_searchAfterScroll`: the next page loads when the end of the list is
    // close, so scrolling keeps filling the page ten rows at a time.
    val lastVisible by remember {
        derivedStateOf { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
    }
    LaunchedEffect(lastVisible, hasMore, loading, searchedQuery, hits.size) {
        if (!hasMore || loading || hits.isEmpty()) return@LaunchedEffect
        if (lastVisible < hits.lastIndex - 2) return@LaunchedEffect
        val store = notes ?: return@LaunchedEffect
        loading = true
        runCatching {
            store.searchHits(searchedQuery, NotesStore.SEARCH_PAGE_SIZE, hits.size)
        }
            .onSuccess { page ->
                hits = hits + page
                hasMore = page.size == NotesStore.SEARCH_PAGE_SIZE
            }
            .onFailure { error = it.message ?: it.toString() }
        loading = false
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
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(hits, key = { hit -> hit.item.id ?: hit.item.text }) { hit ->
                SearchResultRow(
                    hit = hit,
                    separator = separator,
                    onClick = { onClick(hit.item) },
                )
            }
            if (loading && hits.isNotEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
        }
    }
}

/**
 * `page_search`'s row: the `Category > Group` header (the hidden `DND`
 * category is dropped), the note text and a trash mark when the note or its
 * group is archived. Tapping an archived row does nothing, like Flutter.
 */
@Composable
private fun SearchResultRow(
    hit: SearchHit,
    separator: String,
    onClick: () -> Unit,
) {
    Card(Modifier.clickable(enabled = !hit.isTrashed, onClick = onClick)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    hit.header(separator),
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hit.isTrashed) {
                    Text(
                        "\uD83D\uDDD1",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.inversePrimary,
                    )
                }
            }
            Text(
                hit.item.text,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The cross-group note lists (`page_starred`). The trash's restore and
 * permanent delete act on a selection from the page's top bar instead.
 */
@Composable
private fun CollectionList(
    items: List<Item>,
    sections: List<DateSection>,
    listState: LazyListState,
    onClick: (Item) -> Unit,
) {
    if (items.isEmpty()) {
        EmptyHome()
        return
    }
    val rows: List<Any> = remember(sections) {
        sections.flatMap { section -> listOf(section.date) + section.notes }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            rows,
            key = { row ->
                if (row is LocalDate) "date-$row"
                else (row as Item).id ?: (row as Item).text
            },
        ) { row ->
            if (row is LocalDate) {
                DateHeader(row)
            } else {
            val item = row as Item
            Card(
                modifier = Modifier.clickable { onClick(item) },
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        item.text.ifEmpty { stringResource(Res.string.noteTypeEmpty) },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            }
        }
    }
}

/**
 * `page_archived`: the trash's three tabs. Flutter selects rows with a tap
 * and restores or permanently deletes the selection from the page's top bar;
 * here the same selection drives those actions.
 */
@Composable
private fun TrashList(
    tab: Int,
    notes: List<Item>,
    groups: List<Group>,
    categories: List<Category>,
    selection: Set<String>,
    listState: LazyListState,
    onToggle: (String) -> Unit,
) {
    val rows: List<TrashRow> = remember(tab, notes, groups, categories) {
        when (tab) {
            TRASH_GROUPS -> groups.map {
                TrashRow(it.id ?: it.title, it.title, colorOf(it.color))
            }
            TRASH_CATEGORIES -> categories.map {
                TrashRow(it.id ?: it.title, it.title, colorOf(it.color))
            }
            else -> notes.map { TrashRow(it.id ?: it.text, it.text, null) }
        }
    }
    if (rows.isEmpty()) {
        EmptyHome()
        return
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(rows, key = { it.id }) { row ->
            Card(
                modifier = Modifier.combinedClickable(
                    onClick = { onToggle(row.id) },
                    onLongClick = { onToggle(row.id) },
                ),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Checkbox(
                        checked = row.id in selection,
                        onCheckedChange = { onToggle(row.id) },
                    )
                    row.color?.let { Dot(it) }
                    Text(
                        row.title.ifEmpty {
                            stringResource(Res.string.noteTypeEmpty)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}

/** One row of the trash, with the color a group or category shows. */
private data class TrashRow(
    val id: String,
    val title: String,
    val color: Color?,
)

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

/**
 * `page_group_add_edit` for an existing group. Flutter's colour picker is a
 * full spectrum dialog; the app palette ([NotesStore.COLORS]) is offered
 * directly here. "No category" moves the group back to the hidden `DND`
 * category, like the page's X button, and Delete moves the group to the
 * trash (`archiveGroup`).
 */
@Composable
private fun GroupEditDialog(
    group: Group,
    notes: NotesStore,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String?) -> Unit,
    onDelete: () -> Unit,
) {
    var title by remember(group.id) { mutableStateOf(group.title) }
    var color by remember(group.id) { mutableStateOf(group.color) }
    var categoryId by remember(group.id) { mutableStateOf(group.categoryId) }
    var showDateTime by remember(group.id) {
        mutableStateOf(GroupData.showDateTime(group.data))
    }
    var noteBorder by remember(group.id) {
        mutableStateOf(GroupData.noteBorder(group.data))
    }
    var categoryMenu by remember { mutableStateOf(false) }
    var dndCategoryId by remember(notes) { mutableStateOf("") }
    val categoriesFlow = remember(notes) { notes.categoriesFlow() }
    val categories by categoriesFlow.collectAsState(emptyList())
    // `ModelCategory.getDND` recreates the hidden row when it is gone.
    LaunchedEffect(notes) {
        dndCategoryId = runCatching { notes.dndCategory().id ?: "" }
            .getOrDefault("")
    }
    val categoryTitle = categories.firstOrNull { it.id == categoryId }?.title

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(Res.string.closeTooltip))
                    }
                    Text(
                        stringResource(Res.string.editGroupTitle),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    TextButton(
                        onClick = {
                            val text = title.trim()
                            if (text.isNotEmpty()) {
                                onSave(
                                    text,
                                    color,
                                    categoryId,
                                    GroupData.setSettings(
                                        group.data,
                                        showDateTime,
                                        noteBorder,
                                    ),
                                )
                            }
                        },
                    ) {
                        Text(stringResource(Res.string.okButtonLabel))
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(Res.string.titleInputLabel)) },
                        placeholder = { Text(stringResource(Res.string.groupTitleHint)) },
                        singleLine = true,
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        stringResource(Res.string.colorLabel),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        NotesStore.COLORS.forEach { hex ->
                            val selected = hex.equals(color, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(colorOf(hex))
                                    .then(
                                        if (selected) {
                                            Modifier.border(
                                                2.dp,
                                                MaterialTheme.colorScheme.onSurface,
                                                CircleShape,
                                            )
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .clickable { color = hex },
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        stringResource(Res.string.categoryLabel),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Box {
                        TextButton(onClick = { categoryMenu = true }) {
                            Text(
                                categoryTitle
                                    ?: stringResource(Res.string.selectCategoryPlaceholder),
                            )
                        }
                        DropdownMenu(
                            expanded = categoryMenu,
                            onDismissRequest = { categoryMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(stringResource(Res.string.selectCategoryPlaceholder))
                                },
                                onClick = {
                                    categoryId = dndCategoryId
                                    categoryMenu = false
                                },
                            )
                            categories.forEach { category ->
                                DropdownMenuItem(
                                    text = { Text(category.title) },
                                    onClick = {
                                        categoryId = category.id ?: ""
                                        categoryMenu = false
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(Res.string.dateTimeToggleLabel))
                        Switch(
                            checked = showDateTime,
                            onCheckedChange = { showDateTime = it },
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(Res.string.noteBorderToggleLabel))
                        Switch(
                            checked = noteBorder,
                            onCheckedChange = { noteBorder = it },
                        )
                    }
                }
                TextButton(onClick = onDelete) {
                    Text(
                        stringResource(Res.string.deleteGroupButtonLabel),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

/** Flutter's group add page: a title plus the Date/Time switch. */
@Composable
private fun GroupCreationDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, Boolean) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var showDateTime by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.addGroupTitle)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(Res.string.groupTitleHint)) },
                    singleLine = true,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(Res.string.dateTimeToggleLabel))
                    Switch(
                        checked = showDateTime,
                        onCheckedChange = { showDateTime = it },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank(),
                onClick = { onConfirm(title.trim(), showDateTime) },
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
    groups: List<Group>,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onMove: (String) -> Unit,
    onDelete: () -> Unit,
    onTypeChange: (ItemType) -> Unit,
    onStarChange: (Boolean) -> Unit,
    onPinChange: (Boolean) -> Unit,
    onArchive: () -> Unit,
    onDataChange: (String) -> Unit,
    onContactChange: (String, String) -> Unit,
    onPickLocation: () -> Unit,
) {
    var current by remember(item.id) { mutableStateOf(item) }
    var value by remember(item.id) { mutableStateOf(item.text) }
    var saved by remember(item.id) { mutableStateOf(item.text.trim()) }
    var payload by remember(item.id) { mutableStateOf(item.data) }
    var showGroups by remember(item.id) { mutableStateOf(false) }
    val task = current.type == ItemType.TASK || current.type == ItemType.COMPLETED_TASK
    val completed = current.type == ItemType.COMPLETED_TASK
    val location = current.type == ItemType.LOCATION
    val contact = current.type == ItemType.CONTACT
    val media = current.type == ItemType.IMAGE || current.type == ItemType.VIDEO ||
        current.type == ItemType.AUDIO || current.type == ItemType.DOCUMENT
    val mediaInfo = remember(item.id) {
        if (media) MediaData.parse(payload) else null
    }
    var mediaTitle by remember(item.id) {
        mutableStateOf(mediaInfo?.title.orEmpty())
    }
    var savedMediaTitle by remember(item.id) {
        mutableStateOf(mediaInfo?.title.orEmpty())
    }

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

    // The media title saves on the same pause, so a rename is one change.
    LaunchedEffect(mediaTitle) {
        val trimmed = mediaTitle.trim()
        if (!media || trimmed == savedMediaTitle) return@LaunchedEffect
        delay(700)
        MediaData.withTitle(payload, trimmed)?.let { rewritten ->
            payload = rewritten
            onDataChange(rewritten)
        }
        savedMediaTitle = trimmed
    }

    fun close() {
        val trimmed = value.trim()
        if (trimmed.isNotEmpty() && trimmed != saved) onSave(trimmed)
        val title = mediaTitle.trim()
        if (media && title != savedMediaTitle) {
            MediaData.withTitle(payload, title)?.let { rewritten ->
                payload = rewritten
                onDataChange(rewritten)
            }
        }
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = ::close,
        title = { Text(stringResource(Res.string.editNoteTooltip)) },
        text = {
            Column {
                // A typed note carries its content in `data`, so its free
                // text (the `DND|#..` marker) is not editable here.
                if (!media && !location && !contact) {
                    OutlinedTextField(
                        value = value,
                        onValueChange = { value = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                    )
                }
                if (media) {
                    OutlinedTextField(
                        value = mediaTitle,
                        onValueChange = { mediaTitle = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(stringResource(Res.string.titleInputLabel)) },
                    )
                }
                if (location) {
                    val position = remember(item.id) { LocationData.parse(payload) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            position?.let { "${it.latitude}, ${it.longitude}" }
                                ?: stringResource(Res.string.locationItemLabel),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = onPickLocation) {
                            Text(stringResource(Res.string.selectLocationTitle))
                        }
                    }
                }
                if (contact) {
                    ContactPayloadFields(
                        data = payload,
                        onSave = { data, text ->
                            payload = data
                            onContactChange(data, text)
                        },
                    )
                }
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
                    Box {
                        TextButton(onClick = { showGroups = true }) {
                            Text(stringResource(Res.string.selectGroupTitle))
                        }
                        DropdownMenu(
                            expanded = showGroups,
                            onDismissRequest = { showGroups = false },
                        ) {
                            groups
                                .filter { group -> group.id != current.groupId }
                                .forEach { group ->
                                    DropdownMenuItem(
                                        text = { Text(group.title) },
                                        onClick = {
                                            showGroups = false
                                            onMove(group.id!!)
                                        },
                                    )
                                }
                        }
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
 * The contact payload form: name, first/last name and the phone, email and
 * address lists (one entry per line), saved back into `data` and the
 * `DND|#contact|..` note text in one edit.
 */
@Composable
private fun ContactPayloadFields(
    data: String?,
    onSave: (String, String) -> Unit,
) {
    val info = remember(data) { ContactData.parse(data) }
    var expanded by remember(data) { mutableStateOf(false) }
    var name by remember(data) { mutableStateOf(info?.name.orEmpty()) }
    var firstName by remember(data) { mutableStateOf(info?.firstName.orEmpty()) }
    var lastName by remember(data) { mutableStateOf(info?.lastName.orEmpty()) }
    var phones by remember(data) { mutableStateOf(info?.phones.orEmpty().joinToString("\n")) }
    var emails by remember(data) { mutableStateOf(info?.emails.orEmpty().joinToString("\n")) }
    var addresses by remember(data) {
        mutableStateOf(info?.addresses.orEmpty().joinToString("\n"))
    }
    val canSave = name.isNotBlank() || phones.isNotBlank() ||
        emails.isNotBlank() || addresses.isNotBlank()

    fun lines(text: String): List<String> =
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    TextButton(onClick = { expanded = !expanded }) {
        Text(stringResource(Res.string.contactAttachmentLabel))
    }
    if (expanded) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 320.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(Res.string.contactNameLabel)) },
            )
            OutlinedTextField(
                value = firstName,
                onValueChange = { firstName = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(Res.string.contactFirstNameLabel)) },
            )
            OutlinedTextField(
                value = lastName,
                onValueChange = { lastName = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(Res.string.contactLastNameLabel)) },
            )
            OutlinedTextField(
                value = phones,
                onValueChange = { phones = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                label = { Text(stringResource(Res.string.contactPhonesLabel)) },
            )
            OutlinedTextField(
                value = emails,
                onValueChange = { emails = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                label = { Text(stringResource(Res.string.contactEmailsLabel)) },
            )
            OutlinedTextField(
                value = addresses,
                onValueChange = { addresses = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                label = { Text(stringResource(Res.string.contactAddressesLabel)) },
            )
            TextButton(
                enabled = canSave,
                onClick = {
                    val edited = ContactInfo(
                        name = name.trim(),
                        firstName = firstName.trim(),
                        lastName = lastName.trim(),
                        phones = lines(phones),
                        emails = lines(emails),
                        addresses = lines(addresses),
                    )
                    onSave(ContactData.encode(edited), ContactData.encodeText(edited))
                    expanded = false
                },
            ) {
                Text(stringResource(Res.string.okButtonLabel))
            }
        }
    }
}

private const val DEFAULT_MAP_LATITUDE = 20.5937
private const val DEFAULT_MAP_LONGITUDE = 78.9629

/**
 * The KMP replacement for Flutter's map picker (`page_location_pick`): a
 * MapLibre map on Android and the same marker-and-fix flow; the desktop build
 * keeps the two coordinate fields because MapLibre needs Java 25 there.
 */
@Composable
private fun LocationPickerDialog(
    location: LocationAccess,
    onDismiss: () -> Unit,
    onPick: (Double, Double) -> Unit,
    initial: GeoPosition? = null,
) {
    // Flutter's initial camera: India at zoom 5; an existing location note
    // starts on its own coordinate instead.
    var selected by remember(initial) {
        mutableStateOf(initial ?: GeoPosition(DEFAULT_MAP_LATITUDE, DEFAULT_MAP_LONGITUDE))
    }
    // A current/last-known fix moves the camera, unlike a map tap.
    var focus by remember(initial) { mutableStateOf(initial) }
    var latitudeText by remember(initial) {
        mutableStateOf(initial?.latitude?.toString() ?: "")
    }
    var longitudeText by remember(initial) {
        mutableStateOf(initial?.longitude?.toString() ?: "")
    }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val serviceDisabled = stringResource(Res.string.pleaseEnableLocationServicesContent)
    val permissionRequired = stringResource(Res.string.permissionRequiredText)
    val useCurrentLocation = stringResource(Res.string.useCurrentLocationTooltip)
    val latitude = latitudeText.toDoubleOrNull()
    val longitude = longitudeText.toDoubleOrNull()
    val valid = latitude != null && longitude != null &&
        latitude in -90.0..90.0 && longitude in -180.0..180.0

    // `_getLastLocation`: quiet on open, no permission prompt. Flutter skips
    // it on Linux, so the desktop coordinate form does too.
    LaunchedEffect(location, initial) {
        if (!platformHasMapPicker || initial != null) return@LaunchedEffect
        location.lastKnownIfPermitted()?.let {
            selected = it
            focus = it
        }
    }

    fun useCurrentLocation() {
        scope.launch {
            when (val result = location.current()) {
                is LocationResult.Position -> {
                    selected = result.position
                    focus = result.position
                    latitudeText = result.position.latitude.toString()
                    longitudeText = result.position.longitude.toString()
                    error = null
                }
                LocationResult.ServiceDisabled -> error = serviceDisabled
                is LocationResult.PermissionDenied -> error = permissionRequired
                LocationResult.Unavailable -> error = null
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(Res.string.cancelButtonLabel))
                    }
                    Text(
                        stringResource(Res.string.selectLocationTitle),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp),
                    )
                    TextButton(
                        enabled = platformHasMapPicker || valid,
                        onClick = {
                            if (platformHasMapPicker) {
                                onPick(selected.latitude, selected.longitude)
                            } else {
                                onPick(latitude!!, longitude!!)
                            }
                        },
                    ) {
                        Text(stringResource(Res.string.okButtonLabel))
                    }
                }
                if (platformHasMapPicker) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        LocationMap(
                            selected = selected,
                            focus = focus,
                            onSelect = { selected = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                        FloatingActionButton(
                            onClick = ::useCurrentLocation,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(16.dp),
                        ) {
                            Text("◎", fontSize = 22.sp)
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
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
                        TextButton(onClick = ::useCurrentLocation) {
                            Text(useCurrentLocation)
                        }
                    }
                }
                error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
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
 * `page_media_viewer`: a vertical pager over the group's live media notes,
 * oldest first so swiping down moves to the next newer note (Flutter's
 * `PageView` with a `getNextMediaItemInGroup` lookahead), and pinch-to-zoom
 * on images (`InteractiveViewer(maxScale: 3.5)` in Dart). A video or audio
 * note plays through [PlatformMediaPlayer], and the inline thumbnail stands
 * in while a file has not downloaded yet.
 */
@Composable
private fun MediaViewer(
    item: Item,
    notes: NotesStore?,
    sync: SyncContainer?,
    onDismiss: () -> Unit,
) {
    var media by remember(item.id) { mutableStateOf<List<Item>?>(null) }
    LaunchedEffect(item.id, notes) {
        // Flutter loads the neighbouring media after the page opens; the
        // fallback keeps a note that is alone (or not yet synced) viewable.
        val loaded = runCatching { notes?.mediaItems(item.groupId) }
            .getOrNull()
            .orEmpty()
        media = if (loaded.isEmpty()) listOf(item) else loaded
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val list = media
            if (list == null) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White,
                )
            } else {
                val start = list.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                val pagerState = rememberPagerState(initialPage = start) {
                    list.size
                }
                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    // Only the visible page may own a player or decoder.
                    beyondViewportPageCount = 0,
                ) { page ->
                    MediaPage(list[page], notes, sync)
                }
                Text(
                    "${pagerState.currentPage + 1} / ${list.size}",
                    modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
                    color = Color.White,
                )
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
 * The waveform of an audio note, or null for a non-WAV file (the page then
 * keeps the platform player). Reading the file is an I/O call, so it runs
 * after the page is composed.
 */
@Composable
private fun rememberAudioSamples(path: String?, sync: SyncContainer?): FloatArray? {
    var samples by remember(path) { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(path, sync) {
        samples = path
            ?.let { sync?.readMediaBytes(it) }
            ?.let { WaveformSamples.fromWav(it) }
    }
    return samples
}

/** One page of the viewer: `renderMedia` for the note at [item]. */
@Composable
private fun MediaPage(item: Item, notes: NotesStore?, sync: SyncContainer?) {
    val info = remember(item.data) { MediaData.parse(item.data) }
    val path = info?.path
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (item.type) {
            ItemType.VIDEO -> {
                if (path == null) {
                    Text(
                        stringResource(Res.string.fileNotAvailableYet),
                        color = Color.White,
                    )
                } else {
                    PlatformMediaPlayer(
                        path = path,
                        video = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio((info?.aspect ?: 16.0 / 9).toFloat()),
                    )
                }
            }
            ItemType.AUDIO -> {
                // A recorded PCM WAV gets the waveform page; other formats
                // keep the platform player (ExoPlayer on Android).
                val samples = rememberAudioSamples(path, sync)
                if (path == null) {
                    Text(
                        stringResource(Res.string.fileNotAvailableYet),
                        color = Color.White,
                    )
                } else if (samples != null) {
                    AudioNotePlayer(
                        path = path,
                        samples = samples,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    PlatformMediaPlayer(
                        path = path,
                        video = false,
                        modifier = Modifier.fillMaxWidth().height(200.dp),
                    )
                }
            }
            else -> {
                val image = remember(item.id, item.thumbnail, path) {
                    path?.let { decodeImageFile(it) }
                        ?: item.thumbnail?.let { decodeImage(it) }
                }
                if (image == null) {
                    Text(
                        stringResource(Res.string.fileNotAvailableYet),
                        color = Color.White,
                    )
                } else {
                    ZoomableImage(image, item.text)
                }
            }
        }
    }
}

/** Dart's `InteractiveViewer(maxScale: 3.5)`: pinch to zoom, drag to pan. */
@Composable
private fun ZoomableImage(image: ImageBitmap, description: String) {
    var scale by remember(image) { mutableFloatStateOf(1f) }
    var translation by remember(image) { mutableStateOf(Offset.Zero) }
    Image(
        bitmap = image,
        contentDescription = description,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .graphicsLayer(
                scaleX = scale,
                scaleY = scale,
                translationX = translation.x,
                translationY = translation.y,
            )
            .pointerInput(image) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, MEDIA_VIEWER_MAX_ZOOM)
                    // A zoomed-out image is pinned back to the centre.
                    translation = if (scale > 1f) translation + pan else Offset.Zero
                }
            },
    )
}

/** Flutter's `InteractiveViewer(maxScale: 3.5)`. */
private const val MEDIA_VIEWER_MAX_ZOOM = 3.5f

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
