@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.sudiplun.notes

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sudiplun.notes.account.AccountFlow
import com.sudiplun.notes.account.AccountStatusDialog
import com.sudiplun.notes.account.AccountUiState
import com.sudiplun.notes.core.ContactData
import com.sudiplun.notes.core.ContactEntry
import com.sudiplun.notes.core.ContactInfo
import com.sudiplun.notes.core.GeoPosition
import com.sudiplun.notes.core.ItemType
import com.sudiplun.notes.core.LocationAccess
import com.sudiplun.notes.core.LocationData
import com.sudiplun.notes.core.LocationResult
import com.sudiplun.notes.core.MediaData
import com.sudiplun.notes.core.ShareContent
import com.sudiplun.notes.core.SyncState
import com.sudiplun.notes.core.WaveformSamples
import com.sudiplun.notes.core.formatFullDate
import com.sudiplun.notes.core.formatTime
import com.sudiplun.notes.core.model.Category
import com.sudiplun.notes.core.model.DateSection
import com.sudiplun.notes.core.model.DateSections
import com.sudiplun.notes.core.model.Group
import com.sudiplun.notes.core.model.GroupData
import com.sudiplun.notes.core.model.Item
import com.sudiplun.notes.core.model.ReplyData
import com.sudiplun.notes.core.model.SearchHit
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.accountMenuItemLabel
import com.sudiplun.notes.resources.addCategoryTitle
import com.sudiplun.notes.resources.addGroupTitle
import com.sudiplun.notes.resources.addNoteHint
import com.sudiplun.notes.resources.addNoteTooltip
import com.sudiplun.notes.resources.cancelButtonLabel
import com.sudiplun.notes.resources.categoriesTabLabel
import com.sudiplun.notes.resources.categoryGroupSeparator
import com.sudiplun.notes.resources.categoryLabel
import com.sudiplun.notes.resources.categoryTitleHint
import com.sudiplun.notes.resources.changeColorLabel
import com.sudiplun.notes.resources.changeTaskTypeTooltip
import com.sudiplun.notes.resources.checklistAttachmentLabel
import com.sudiplun.notes.resources.closeTooltip
import com.sudiplun.notes.resources.colorLabel
import com.sudiplun.notes.resources.contactAddressesLabel
import com.sudiplun.notes.resources.contactAttachmentLabel
import com.sudiplun.notes.resources.contactEmailsLabel
import com.sudiplun.notes.resources.contactFirstNameLabel
import com.sudiplun.notes.resources.contactLastNameLabel
import com.sudiplun.notes.resources.contactNameLabel
import com.sudiplun.notes.resources.contactPhonesLabel
import com.sudiplun.notes.resources.dateTimeToggleLabel
import com.sudiplun.notes.resources.deleteGroupButtonLabel
import com.sudiplun.notes.resources.deleteGroupMenuItemLabel
import com.sudiplun.notes.resources.deletedPermanentlyLabel
import com.sudiplun.notes.resources.downloadTooltip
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
import com.sudiplun.notes.resources.fridayLabel
import com.sudiplun.notes.resources.goToDateLabel
import com.sudiplun.notes.resources.grantPermissionButtonLabel
import com.sudiplun.notes.resources.groupTitleHint
import com.sudiplun.notes.resources.groupsTabLabel
import com.sudiplun.notes.resources.latitudeLabel
import com.sudiplun.notes.resources.locationItemLabel
import com.sudiplun.notes.resources.logsMenuItemLabel
import com.sudiplun.notes.resources.longitudeLabel
import com.sudiplun.notes.resources.microphonePermissionRequired
import com.sudiplun.notes.resources.mondayLabel
import com.sudiplun.notes.resources.moveToTrashTooltip
import com.sudiplun.notes.resources.movedToTrash
import com.sudiplun.notes.resources.noteBorderToggleLabel
import com.sudiplun.notes.resources.noteTypeAudio
import com.sudiplun.notes.resources.noteTypeEmpty
import com.sudiplun.notes.resources.noteTypeVideo
import com.sudiplun.notes.resources.notesTabLabel
import com.sudiplun.notes.resources.okButtonLabel
import com.sudiplun.notes.resources.permissionRequiredText
import com.sudiplun.notes.resources.pickContactTitle
import com.sudiplun.notes.resources.pinUnpinNotesTooltip
import com.sudiplun.notes.resources.pleaseEnableLocationServicesContent
import com.sudiplun.notes.resources.recentNotesMenuItemLabel
import com.sudiplun.notes.resources.reorderMenuItemLabel
import com.sudiplun.notes.resources.reorderingTitle
import com.sudiplun.notes.resources.restoreLabel
import com.sudiplun.notes.resources.restoredLabel
import com.sudiplun.notes.resources.saturdayLabel
import com.sudiplun.notes.resources.searchHint
import com.sudiplun.notes.resources.searchNotesTooltip
import com.sudiplun.notes.resources.selectCategoryPlaceholder
import com.sudiplun.notes.resources.selectGroupTitle
import com.sudiplun.notes.resources.selectLocationTitle
import com.sudiplun.notes.resources.settingsTitle
import com.sudiplun.notes.resources.starUnstarNotesTooltip
import com.sudiplun.notes.resources.starredNotesMenuItemLabel
import com.sudiplun.notes.resources.sundayLabel
import com.sudiplun.notes.resources.syncMenuItemLabel
import com.sudiplun.notes.resources.thursdayLabel
import com.sudiplun.notes.resources.titleInputLabel
import com.sudiplun.notes.resources.todayLabel
import com.sudiplun.notes.resources.trashMenuItemLabel
import com.sudiplun.notes.resources.tuesdayLabel
import com.sudiplun.notes.resources.useCurrentLocationTooltip
import com.sudiplun.notes.resources.wednesdayLabel
import com.sudiplun.notes.resources.yesterdayLabel
import com.sudiplun.notes.sync.NotesStore
import com.sudiplun.notes.sync.SyncContainer
import com.sudiplun.notes.sync.SyncStatus
import com.sudiplun.notes.theme.AppColors
import com.sudiplun.notes.theme.AppDimens
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

private sealed interface HomeLevel {
    data object Categories : HomeLevel

    data class Groups(val category: Category) : HomeLevel

    data class Items(val category: Category, val group: Group, val fromHome: Boolean = false) :
        HomeLevel
}

private sealed interface HomeDialog {
    data object Category : HomeDialog

    data object Group : HomeDialog

    data object Item : HomeDialog

    data object DndGroup : HomeDialog
}

private enum class HomeCollection {
    Recent,
    Search,
    Starred,
    Trash,
    Dnd,
}

private sealed interface ArchiveTarget {
    val title: String

    data class CategoryTarget(val category: Category) : ArchiveTarget {
        override val title: String
            get() = category.title
    }

    data class GroupTarget(val group: Group) : ArchiveTarget {
        override val title: String
            get() = group.title
    }
}

private const val TRASH_NOTES = 0
private const val TRASH_GROUPS = 1
private const val TRASH_CATEGORIES = 2

private const val DND_TITLE = "DND"

private fun HomeLevel.parent(): HomeLevel =
    when (this) {
        HomeLevel.Categories -> this
        is HomeLevel.Groups -> HomeLevel.Categories
        is HomeLevel.Items -> if (fromHome) HomeLevel.Categories else HomeLevel.Groups(category)
    }

private fun HomeLevel.title(): String? =
    when (this) {
        HomeLevel.Categories -> null
        is HomeLevel.Groups -> category.title
        is HomeLevel.Items -> group.title
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    services: AppServices,
    onSignOut: (() -> Unit)? = null,
    settings: AppSettings? = null,
) {
    val notesState = services.sync?.notesFlow?.collectAsState()
    val notes = notesState?.value ?: services.sync?.notes
    var level by remember(notes) { mutableStateOf<HomeLevel>(HomeLevel.Categories) }
    var settingsOpen by remember { mutableStateOf(false) }
    var accountOpen by remember { mutableStateOf(false) }
    var accountFlowOpen by remember { mutableStateOf(false) }
    var logsOpen by remember { mutableStateOf(false) }
    val accountState by
        services.account?.state?.collectAsState()
            ?: remember { mutableStateOf<AccountUiState?>(null) }
    var autoOpenedGroup by remember { mutableStateOf(false) }
    var collection by remember { mutableStateOf<HomeCollection?>(null) }
    var dialog by remember { mutableStateOf<HomeDialog?>(null) }
    var editing by remember { mutableStateOf<Item?>(null) }
    var viewing by remember { mutableStateOf<Item?>(null) }
    var editingLocation by remember { mutableStateOf<Item?>(null) }
    var recordingDialog by remember { mutableStateOf(false) }
    var locationDialog by remember { mutableStateOf(false) }
    var contactDialog by remember { mutableStateOf(false) }
    var goToDatePicker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var trashTab by remember { mutableStateOf(TRASH_NOTES) }
    var trashSelection by remember(trashTab) { mutableStateOf(emptySet<String>()) }
    var archiveTarget by remember { mutableStateOf<ArchiveTarget?>(null) }
    var editingGroup by remember { mutableStateOf<Group?>(null) }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var homeEntryOptions by remember { mutableStateOf<NotesStore.HomeEntry?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val restoredMessage = stringResource(Res.string.restoredLabel)
    val deletedMessage = stringResource(Res.string.deletedPermanentlyLabel)
    val movedMessage = stringResource(Res.string.movedToTrash)

    LaunchedEffect(settings?.autoOpenGroupId, notes) {
        val groupId = settings?.autoOpenGroupId.orEmpty()
        if (autoOpenedGroup || groupId.isEmpty()) return@LaunchedEffect
        val store = notes ?: return@LaunchedEffect
        autoOpenedGroup = true
        val group =
            runCatching { store.activeGroups().firstOrNull { it.id == groupId } }.getOrNull()
                ?: return@LaunchedEffect
        val category =
            store.categories().firstOrNull { it.id == group.categoryId } ?: return@LaunchedEffect
        level = HomeLevel.Items(category, group)
    }
    var reordering by remember(notes, level, collection) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val syncStatusState = services.sync?.status?.collectAsState(SyncStatus())
    val syncStatus = syncStatusState?.value
    var manualSyncing by remember { mutableStateOf(false) }

    fun triggerManualSync() {
        val sync = services.sync ?: return
        if (manualSyncing) return
        manualSyncing = true
        scope.launch {
            try {
                sync.triggerSync()
            } finally {
                manualSyncing = false
            }
        }
    }
    val itemsListState = rememberLazyListState()
    val collectionListState = rememberLazyListState()
    val datePickerState = rememberDatePickerState()

    val categoryId = (level as? HomeLevel.Groups)?.category?.id
    val groupId = (level as? HomeLevel.Items)?.group?.id
    val homeFlow =
        remember(notes) {
            notes?.homeEntriesFlow()?.map<List<NotesStore.HomeEntry>, List<NotesStore.HomeEntry>?> {
                it
            } ?: flowOf(emptyList())
        }
    val groupsFlow =
        remember(notes, categoryId) {
            categoryId?.let { notes?.groupEntriesFlow(it) } ?: flowOf(emptyList())
        }
    val activeGroupsFlow = remember(notes) { notes?.activeGroupsFlow() ?: flowOf(emptyList()) }
    val itemsFlow =
        remember(notes, groupId) { groupId?.let { notes?.itemsFlow(it) } ?: flowOf(emptyList()) }
    val starredFlow = remember(notes) { notes?.starredItemsFlow() ?: flowOf(emptyList()) }
    val archivedFlow = remember(notes) { notes?.archivedItemsFlow() ?: flowOf(emptyList()) }
    val archivedGroupsFlow = remember(notes) { notes?.archivedGroupsFlow() ?: flowOf(emptyList()) }
    val archivedCategoriesFlow =
        remember(notes) { notes?.archivedCategoriesFlow() ?: flowOf(emptyList()) }
    val recentFlow = remember(notes) { notes?.recentItemsFlow() ?: flowOf(emptyList()) }
    val dndGroupsFlow = remember(notes) { notes?.dndGroupsFlow() ?: flowOf(emptyList()) }
    val homeEntries by homeFlow.collectAsState(initial = null)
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
    val microphonePermissionRequired = stringResource(Res.string.microphonePermissionRequired)

    var dateTimeOverride by remember(groupId) { mutableStateOf<Boolean?>(null) }
    var replyingToItem by remember(groupId) { mutableStateOf<Item?>(null) }
    val showDateTime =
        dateTimeOverride
            ?: (level as? HomeLevel.Items)?.group?.let { GroupData.showDateTime(it.data) }
            ?: true
    var taskModeOverride by remember(groupId) { mutableStateOf<Boolean?>(null) }
    val creatingTask =
        taskModeOverride
            ?: (level as? HomeLevel.Items)?.group?.let { GroupData.taskMode(it.data) }
            ?: false
    val itemSections =
        remember(items, showDateTime) {
            if (showDateTime) DateSections.sections(items) else emptyList()
        }
    val showNoteBorder =
        (level as? HomeLevel.Items)?.group?.let { GroupData.noteBorder(it.data) } ?: true
    val collectionSections =
        remember(collection, recent, starred) {
            when (collection) {
                HomeCollection.Recent -> DateSections.sections(recent)
                HomeCollection.Starred -> DateSections.sections(starred)
                else -> emptyList()
            }
        }
    LaunchedEffect(groupId) { itemsListState.scrollToItem(0) }
    LaunchedEffect(collection) { collectionListState.scrollToItem(0) }

    fun act(block: suspend (NotesStore) -> Unit) {
        val store = notes ?: return
        scope.launch {
            runCatching { block(store) }
                .onSuccess { error = null }
                .onFailure { error = it.message ?: it.toString() }
        }
    }

    fun toggleTaskMode() {
        val group = (level as? HomeLevel.Items)?.group ?: return
        val target = !creatingTask
        taskModeOverride = target
        val store = notes ?: return
        scope.launch {
            runCatching { store.setGroupTaskMode(group.id!!, target) }
                .onSuccess { error = null }
                .onFailure {
                    taskModeOverride = null
                    error = it.message ?: it.toString()
                }
        }
    }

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

    fun openMedia(item: Item) {
        when (item.type) {
            ItemType.IMAGE -> viewing = item
            ItemType.LOCATION -> {
                val position = LocationData.parse(item.data)
                if (position == null) {
                    error = fileNotAvailable
                } else {
                    scope.launch {
                        services.integrations.openLocation(position.latitude, position.longitude)
                    }
                }
            }
            ItemType.CONTACT -> editing = item
            ItemType.VIDEO,
            ItemType.AUDIO -> viewing = item
            ItemType.DOCUMENT -> {
                val path = MediaData.parse(item.data)?.path
                if (path == null) {
                    error = fileNotAvailable
                } else {
                    scope.launch {
                        val opened =
                            runCatching { services.integrations.fileOpener.open(path) }
                                .getOrDefault(false)
                        if (!opened) error = fileNotAvailable
                    }
                }
            }
            else -> editing = item
        }
    }

    fun attach(pick: suspend () -> List<String>) {
        val intake = services.sync?.mediaIntake ?: return
        val store = notes ?: return
        val group = (level as? HomeLevel.Items)?.group ?: return
        val reply = replyingToItem?.let(ReplyData::fromItem)
        replyingToItem = null
        scope.launch {
            runCatching {
                    pick()
                        .mapNotNull { intake.prepare(it) }
                        .forEach { store.createMediaItem(group.id!!, it, replyTo = reply) }
                }
                .onSuccess { error = null }
                .onFailure { error = it.message ?: it.toString() }
        }
    }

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

    fun saveRecording(path: String) {
        val intake = services.sync?.mediaIntake
        val store = notes
        val group = (level as? HomeLevel.Items)?.group
        if (intake == null || store == null || group == null) return
        val reply = replyingToItem?.let(ReplyData::fromItem)
        replyingToItem = null
        scope.launch {
            runCatching {
                    val prepared = intake.prepare(path) ?: error(fileNotAvailable)
                    store.createMediaItem(group.id!!, prepared, replyTo = reply)
                }
                .onSuccess { error = null }
                .onFailure { error = it.message ?: it.toString() }
            intake.discardRecording(path)
        }
    }

    fun notify(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val job = launch { snackbarHostState.showSnackbar(message) }
            delay(1000)
            snackbarHostState.currentSnackbarData?.dismiss()
            job.cancel()
        }
    }

    fun mutate(message: String? = null, block: suspend (NotesStore) -> Unit) {
        val store = notes ?: return
        scope.launch {
            runCatching { block(store) }
                .onSuccess {
                    dialog = null
                    editing = null
                    error = null
                    message?.let { notify(it) }
                }
                .onFailure { error = it.message ?: it.toString() }
        }
    }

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
                    notify(restoredMessage)
                }
                .onFailure { error = it.message ?: it.toString() }
        }
    }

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
                    notify(deletedMessage)
                }
                .onFailure { error = it.message ?: it.toString() }
        }
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier =
                    if (collection == null && level is HomeLevel.Items) {
                        Modifier.padding(bottom = 72.dp)
                    } else {
                        Modifier
                    },
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (collection) {
                            HomeCollection.Recent ->
                                stringResource(Res.string.recentNotesMenuItemLabel)
                            HomeCollection.Search -> stringResource(Res.string.searchNotesTooltip)
                            HomeCollection.Starred ->
                                stringResource(Res.string.starredNotesMenuItemLabel)
                            HomeCollection.Trash -> stringResource(Res.string.trashMenuItemLabel)
                            HomeCollection.Dnd -> DND_TITLE
                            null ->
                                if (reordering) {
                                    stringResource(Res.string.reorderingTitle)
                                } else {
                                    level.title() ?: "Tipot"
                                }
                        },
                        fontSize = AppDimens.AppBarTitleFontSize,
                    )
                },
                navigationIcon = {
                    if (reordering) {
                        TextButton(onClick = { reordering = false }) {
                            Text("←", style = MaterialTheme.typography.titleLarge)
                        }
                    } else if (collection != null) {
                        TextButton(onClick = { collection = null }) {
                            Text("←", style = MaterialTheme.typography.titleLarge)
                        }
                    } else if (level != HomeLevel.Categories) {
                        IconButton(onClick = { level = level.parent() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                            )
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
                    if (collection == null && level is HomeLevel.Groups) {
                        IconButton(
                            onClick = {
                                (level as? HomeLevel.Groups)?.let { editingCategory = it.category }
                            },
                            modifier = Modifier.padding(AppDimens.CategoryEditIconPadding),
                        ) {
                            Icon(imageVector = Icons.Filled.Edit, contentDescription = null)
                        }
                    } else {
                        if (
                            collection == null &&
                                level == HomeLevel.Categories &&
                                services.account != null &&
                                accountState != null &&
                                accountState != AccountUiState.Loading &&
                                accountState !is AccountUiState.Ready
                        ) {
                            SyncPillButton(onClick = { accountFlowOpen = true })
                        }
                        if (
                            notes != null &&
                                collection != HomeCollection.Search &&
                                !(collection == null && level is HomeLevel.Items)
                        ) {
                            SearchActionButton(
                                contentDescription = stringResource(Res.string.searchNotesTooltip),
                                onClick = { collection = HomeCollection.Search },
                            )
                        }
                        if (collection == null && level is HomeLevel.Items) {
                            IconButton(onClick = { toggleTaskMode() }) {
                                Icon(
                                    imageVector = Icons.Filled.Checklist,
                                    contentDescription =
                                        stringResource(Res.string.checklistAttachmentLabel),
                                    tint =
                                        if (creatingTask) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            LocalContentColor.current
                                        },
                                )
                            }
                        }
                        if (notes != null || settings != null || services.account != null) {
                            Box {
                                MoreOptionsActionButton(
                                    showPlanWarningDot =
                                        !(collection == null && level is HomeLevel.Items) &&
                                            services.account != null &&
                                            accountState != null &&
                                            accountState != AccountUiState.Loading &&
                                            accountState !is AccountUiState.Ready,
                                    onClick = { menuOpen = true },
                                )
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                ) {
                                    if (
                                        collection == null &&
                                            (level is HomeLevel.Categories ||
                                                level is HomeLevel.Groups)
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(Res.string.reorderMenuItemLabel)
                                                )
                                            },
                                            onClick = {
                                                reordering = true
                                                menuOpen = false
                                            },
                                        )
                                    }
                                    if (
                                        level is HomeLevel.Items ||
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
                                                Text(
                                                    stringResource(
                                                        Res.string.editGroupMenuItemLabel
                                                    )
                                                )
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
                                            trailingIcon = { if (showDateTime) Text("\u2713") },
                                            onClick = {
                                                toggleDateTime()
                                                menuOpen = false
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(
                                                        Res.string.checklistAttachmentLabel
                                                    )
                                                )
                                            },
                                            trailingIcon = { if (creatingTask) Text("\u2713") },
                                            onClick = {
                                                toggleTaskMode()
                                                menuOpen = false
                                            },
                                        )
                                    }
                                    if (collection != null || level !is HomeLevel.Items) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(
                                                        Res.string.recentNotesMenuItemLabel
                                                    )
                                                )
                                            },
                                            onClick = {
                                                collection = HomeCollection.Recent
                                                menuOpen = false
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(
                                                        Res.string.starredNotesMenuItemLabel
                                                    )
                                                )
                                            },
                                            onClick = {
                                                collection = HomeCollection.Starred
                                                menuOpen = false
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(stringResource(Res.string.trashMenuItemLabel))
                                            },
                                            onClick = {
                                                collection = HomeCollection.Trash
                                                menuOpen = false
                                            },
                                        )
                                        if (services.account != null) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(Res.string.syncMenuItemLabel)
                                                    )
                                                },
                                                onClick = {
                                                    menuOpen = false
                                                    if (accountState is AccountUiState.Ready) {
                                                        triggerManualSync()
                                                    } else {
                                                        accountFlowOpen = true
                                                    }
                                                },
                                            )
                                        }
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
                                        if (
                                            services.account != null &&
                                                accountState is AccountUiState.Ready
                                        ) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            Res.string.accountMenuItemLabel
                                                        )
                                                    )
                                                },
                                                onClick = {
                                                    accountOpen = true
                                                    menuOpen = false
                                                },
                                            )
                                        }
                                        if (
                                            services.logFile != null &&
                                                settings?.loggingEnabled == true
                                        ) {
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(Res.string.logsMenuItemLabel)
                                                    )
                                                },
                                                onClick = {
                                                    logsOpen = true
                                                    menuOpen = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (
                notes != null &&
                    (collection == HomeCollection.Dnd ||
                        (collection == null && level !is HomeLevel.Items))
            ) {
                HomeCategoriesGroupsFab(
                    reordering = reordering,
                    contentDescription = stringResource(Res.string.addNoteTooltip),
                    onClick = {
                        if (collection == HomeCollection.Dnd) {
                            dialog = HomeDialog.DndGroup
                        } else if (reordering) {
                            reordering = false
                        } else {
                            dialog =
                                when (level) {
                                    HomeLevel.Categories -> HomeDialog.DndGroup
                                    is HomeLevel.Groups -> HomeDialog.Group
                                    is HomeLevel.Items -> HomeDialog.Item
                                }
                        }
                    },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            if (manualSyncing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            (error ?: syncStatus?.error)?.let { message ->
                Text(
                    message,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            when (collection) {
                HomeCollection.Recent ->
                    CollectionList(
                        items = recent,
                        sections = collectionSections,
                        listState = collectionListState,
                        onClick = { editing = it },
                    )
                HomeCollection.Search -> SearchPage(notes = notes, onClick = { editing = it })
                HomeCollection.Dnd ->
                    PullToRefreshBox(
                        isRefreshing = manualSyncing,
                        onRefresh = {
                            if (accountState is AccountUiState.Ready) {
                                triggerManualSync()
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        GroupList(
                            entries = dndGroups.map { NotesStore.HomeEntry.GroupEntry(it) },
                            onClick = { group ->
                                act {
                                    val category = it.dndCategory()
                                    level = HomeLevel.Items(category, group)
                                    collection = null
                                }
                            },
                            onLongClick = { group -> editingGroup = group },
                        )
                    }
                HomeCollection.Starred ->
                    CollectionList(
                        items = starred,
                        sections = collectionSections,
                        listState = collectionListState,
                        onClick = { editing = it },
                    )
                HomeCollection.Trash ->
                    Column(Modifier.fillMaxSize()) {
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
                                trashSelection =
                                    if (id in trashSelection) {
                                        trashSelection - id
                                    } else {
                                        trashSelection + id
                                    }
                            },
                        )
                    }
                null ->
                    when (val current = level) {
                        HomeLevel.Categories ->
                            PullToRefreshBox(
                                isRefreshing = manualSyncing,
                                onRefresh = {
                                    if (accountState is AccountUiState.Ready) {
                                        triggerManualSync()
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                HomeList(
                                    entries = homeEntries,
                                    onCategory = { category -> level = HomeLevel.Groups(category) },
                                    onGroup = { group ->
                                        act {
                                            level =
                                                HomeLevel.Items(
                                                    it.dndCategory(),
                                                    group,
                                                    fromHome = true,
                                                )
                                        }
                                    },
                                    onLongClick = { entry -> homeEntryOptions = entry },
                                    reordering = reordering,
                                    onReorderFinished = { ordered ->
                                        act { it.saveHomeOrder(ordered) }
                                    },
                                )
                            }
                        is HomeLevel.Groups ->
                            PullToRefreshBox(
                                isRefreshing = manualSyncing,
                                onRefresh = {
                                    if (accountState is AccountUiState.Ready) {
                                        triggerManualSync()
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                GroupList(
                                    entries = groups,
                                    onClick = { group ->
                                        level = HomeLevel.Items(current.category, group)
                                    },
                                    onLongClick = { group ->
                                        homeEntryOptions = NotesStore.HomeEntry.GroupEntry(group)
                                    },
                                    reordering = reordering,
                                    onReorderFinished = { ordered ->
                                        act {
                                            it.saveGroupOrder(
                                                ordered.mapNotNull { entry -> entry.group.id }
                                            )
                                        }
                                    },
                                )
                            }
                        is HomeLevel.Items -> {
                            var draftNoteText by remember(current.group.id) { mutableStateOf("") }
                            var attachmentsOpen by remember { mutableStateOf(false) }
                            var selectedItemIds by
                                remember(current.group.id) { mutableStateOf(emptySet<String>()) }
                            val selectedItems =
                                remember(items, selectedItemIds) {
                                    items.filter { it.id != null && it.id in selectedItemIds }
                                }
                            val clipboard = LocalClipboardManager.current
                            val toggleSelection = { item: Item ->
                                val id = item.id
                                if (id != null) {
                                    selectedItemIds =
                                        if (id in selectedItemIds) {
                                            selectedItemIds - id
                                        } else {
                                            selectedItemIds + id
                                        }
                                }
                            }
                            Column(Modifier.fillMaxSize()) {
                                NoteList(
                                    items = items,
                                    sections = itemSections,
                                    sync = services.sync,
                                    showDateTime = showDateTime,
                                    noteBorder = showNoteBorder,
                                    timeFormat = settings?.timeFormat ?: AppSettings.H12,
                                    reverseLayout = true,
                                    selectedItemIds = selectedItemIds,
                                    modifier = Modifier.weight(1f),
                                    listState = itemsListState,
                                    onClick = { item ->
                                        when {
                                            selectedItemIds.isNotEmpty() -> toggleSelection(item)
                                            item.type == ItemType.TEXT -> toggleSelection(item)
                                            item.type == ItemType.TASK ||
                                                item.type == ItemType.COMPLETED_TASK ->
                                                act {
                                                    it.setItemCompleted(
                                                        item.id!!,
                                                        item.type == ItemType.TASK,
                                                    )
                                                }
                                            else -> editing = item
                                        }
                                    },
                                    onLongClick = toggleSelection,
                                    onReply = { item -> replyingToItem = item },
                                    onJumpToReply = { targetId ->
                                        val rows =
                                            if (showDateTime) {
                                                itemSections.flatMap { section ->
                                                    section.notes + listOf(section.date)
                                                }
                                            } else {
                                                items
                                            }
                                        val targetIndex =
                                            rows.indexOfFirst { row ->
                                                row is Item && row.id == targetId
                                            }
                                        if (targetIndex >= 0) {
                                            scope.launch {
                                                itemsListState.animateScrollToItem(targetIndex)
                                            }
                                        }
                                    },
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
                                                    .onFailure {
                                                        error = it.message ?: it.toString()
                                                    }
                                            }
                                        }
                                    },
                                    onPush = {
                                        services.sync?.let { sync ->
                                            scope.launch { runCatching { sync.triggerSync() } }
                                        }
                                    },
                                )
                                if (selectedItems.isNotEmpty()) {
                                    GroupSelectionBar(
                                        selectedItems = selectedItems,
                                        onClear = { selectedItemIds = emptySet() },
                                        onReply = {
                                            replyingToItem = selectedItems.firstOrNull()
                                            selectedItemIds = emptySet()
                                        },
                                        onCopy = {
                                            val textToCopy =
                                                selectedItems
                                                    .filter {
                                                        it.type == ItemType.TEXT ||
                                                            it.type == ItemType.TASK ||
                                                            it.type == ItemType.COMPLETED_TASK
                                                    }
                                                    .reversed()
                                                    .joinToString("\n") { it.text }
                                            clipboard.setText(AnnotatedString(textToCopy))
                                            selectedItemIds = emptySet()
                                        },
                                        onToggleTaskType = {
                                            val allTasks =
                                                selectedItems.all {
                                                    it.type == ItemType.TASK ||
                                                        it.type == ItemType.COMPLETED_TASK
                                                }
                                            val targetType =
                                                if (allTasks) ItemType.TEXT else ItemType.TASK
                                            val toUpdate = selectedItems.mapNotNull { it.id }
                                            selectedItemIds = emptySet()
                                            act { store ->
                                                for (id in toUpdate) {
                                                    store.setItemType(id, targetType)
                                                }
                                            }
                                        },
                                        onShare = {
                                            val shareText =
                                                selectedItems
                                                    .mapNotNull {
                                                        it.text.takeIf(String::isNotBlank)
                                                    }
                                                    .joinToString("\n")
                                            selectedItemIds = emptySet()
                                            if (shareText.isNotEmpty()) {
                                                scope.launch {
                                                    runCatching {
                                                        services.integrations.share.share(
                                                            ShareContent(text = shareText)
                                                        )
                                                    }
                                                }
                                            }
                                        },
                                        onEdit = {
                                            val target = selectedItems.singleOrNull()
                                            selectedItemIds = emptySet()
                                            if (target != null) {
                                                editing = target
                                            }
                                        },
                                        onToggleStar = {
                                            val targetStarred =
                                                !selectedItems.all { it.starred == 1 }
                                            val toUpdate = selectedItems.mapNotNull { it.id }
                                            selectedItemIds = emptySet()
                                            act { store ->
                                                for (id in toUpdate) {
                                                    store.setItemStarred(id, targetStarred)
                                                }
                                            }
                                        },
                                        onDelete = {
                                            val toArchive = selectedItems.mapNotNull { it.id }
                                            selectedItemIds = emptySet()
                                            mutate(message = movedMessage) { store ->
                                                for (id in toArchive) {
                                                    store.archiveItem(id)
                                                }
                                            }
                                        },
                                        onTogglePin = {
                                            val targetPinned = !selectedItems.all { it.pinned == 1 }
                                            val toUpdate = selectedItems.mapNotNull { it.id }
                                            selectedItemIds = emptySet()
                                            act { store ->
                                                for (id in toUpdate) {
                                                    store.setItemPinned(id, targetPinned)
                                                }
                                            }
                                        },
                                    )
                                } else if (notes != null) {
                                    val intake = services.sync?.mediaIntake
                                    if (recordingDialog && intake != null) {
                                        AudioRecorderBar(
                                            intake = intake,
                                            onDismiss = { recordingDialog = false },
                                            onSaved = { path ->
                                                recordingDialog = false
                                                saveRecording(path)
                                            },
                                        )
                                    } else {
                                        GroupItemsBottomBar(
                                            text = draftNoteText,
                                            isTaskMode = creatingTask,
                                            replyingTo = replyingToItem?.let(ReplyData::fromItem),
                                            onCancelReply = { replyingToItem = null },
                                            onTextChange = { draftNoteText = it },
                                            onSend = {
                                                val text = draftNoteText.trim()
                                                if (text.isNotEmpty()) {
                                                    val reply =
                                                        replyingToItem?.let(ReplyData::fromItem)
                                                    draftNoteText = ""
                                                    replyingToItem = null
                                                    act {
                                                        it.createItem(
                                                            groupId = current.group.id!!,
                                                            text = text,
                                                            type =
                                                                if (creatingTask) ItemType.TASK
                                                                else ItemType.TEXT,
                                                            replyTo = reply,
                                                        )
                                                    }
                                                }
                                            },
                                            onAttachClick = { attachmentsOpen = true },
                                            onMicClick = { startRecording() },
                                        )
                                    }
                                }
                            }
                            if (attachmentsOpen) {
                                GroupAttachmentsSheet(
                                    onDismiss = { attachmentsOpen = false },
                                    onAudio = { startRecording() },
                                    onImages = {
                                        attach {
                                            services.integrations.filePicker
                                                .pickFiles(IMAGE_EXTENSIONS)
                                                .map { it.path }
                                        }
                                    },
                                    onFiles = {
                                        attach {
                                            services.integrations.filePicker.pickFiles().map {
                                                it.path
                                            }
                                        }
                                    },
                                    onLocation = { locationDialog = true },
                                    onContact = { contactDialog = true },
                                )
                            }
                        }
                    }
            }
        }
    }

    when (dialog) {
        HomeDialog.Category ->
            TextInputDialog(
                title = stringResource(Res.string.addCategoryTitle),
                hint = stringResource(Res.string.categoryTitleHint),
                onDismiss = { dialog = null },
                onConfirm = { title -> mutate { it.createCategory(title) } },
            )
        HomeDialog.Group -> {
            val category = (level as? HomeLevel.Groups)?.category
            val store = notes
            if (category != null && store != null) {
                GroupAddEditDialog(
                    group = null,
                    initialCategoryId = category.id,
                    initialColor = category.color,
                    notes = store,
                    onDismiss = { dialog = null },
                    onSave = { title, color, targetCategoryId, showDateTime, noteBorder ->
                        dialog = null
                        scope.launch {
                            runCatching {
                                    store.createGroup(
                                        categoryId = targetCategoryId,
                                        title = title,
                                        showDateTime = showDateTime,
                                        color = color,
                                        noteBorder = noteBorder,
                                    )
                                }
                                .onSuccess { created ->
                                    error = null
                                    level = HomeLevel.Items(category, created)
                                }
                                .onFailure { error = it.message ?: it.toString() }
                        }
                    },
                )
            }
        }
        HomeDialog.DndGroup -> {
            val store = notes
            if (store != null) {
                GroupAddEditDialog(
                    group = null,
                    initialCategoryId = "",
                    initialColor = "#00BCD4",
                    notes = store,
                    onDismiss = { dialog = null },
                    onSave = { title, color, targetCategoryId, showDateTime, noteBorder ->
                        dialog = null
                        scope.launch {
                            runCatching {
                                    val category = store.dndCategory()
                                    val cid = targetCategoryId.ifEmpty { category.id }
                                    val targetCategory =
                                        if (cid == category.id) {
                                            category
                                        } else {
                                            store.categories().firstOrNull { it.id == cid }
                                                ?: category
                                        }
                                    val created =
                                        store.createGroup(
                                            categoryId = cid,
                                            title = title,
                                            showDateTime = showDateTime,
                                            color = color,
                                            noteBorder = noteBorder,
                                        )
                                    Triple(targetCategory, cid == category.id, created)
                                }
                                .onSuccess { (targetCategory, fromHome, group) ->
                                    error = null
                                    collection = null
                                    level =
                                        HomeLevel.Items(targetCategory, group, fromHome = fromHome)
                                }
                                .onFailure { error = it.message ?: it.toString() }
                        }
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
                    onConfirm = { text ->
                        mutate {
                            it.createItem(
                                group.id!!,
                                text,
                                type = if (creatingTask) ItemType.TASK else ItemType.TEXT,
                            )
                        }
                    },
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
                            val date =
                                Instant.fromEpochMilliseconds(millis).toLocalDateTime(timeZone).date
                            val sections =
                                if (collection == null) itemSections else collectionSections
                            val listState =
                                if (collection == null) itemsListState else collectionListState
                            scope.launch {
                                listState.animateScrollToItem(DateSections.rowIndex(sections, date))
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
            onArchive = { mutate(message = movedMessage) { it.archiveItem(item.id!!) } },
            onDataChange = { data -> act { it.updateItemData(item.id!!, data) } },
            onContactChange = { data, text -> act { it.updateContactItem(item.id!!, data, text) } },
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
                act { it.updateItemData(item.id!!, LocationData.encode(latitude, longitude)) }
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
                val reply = replyingToItem?.let(ReplyData::fromItem)
                replyingToItem = null
                mutate { it.createLocationItem(activeGroup.id!!, latitude, longitude, reply) }
            },
        )
    }
    if (contactDialog && activeGroup != null) {
        ContactPickerDialog(
            services = services,
            onDismiss = { contactDialog = false },
            onPick = { contact ->
                val reply = replyingToItem?.let(ReplyData::fromItem)
                replyingToItem = null
                mutate { it.createContactItem(activeGroup.id!!, contact, reply) }
            },
        )
    }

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
                                    .onSuccess {
                                        error = null
                                        notify(movedMessage)
                                    }
                                    .onFailure { error = it.message ?: it.toString() }
                            }
                        }
                    }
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

    if (accountOpen && services.account != null) {
        AccountStatusDialog(
            controller = services.account,
            timeFormat = settings?.timeFormat ?: AppSettings.H12,
            onSignOut = { onSignOut?.invoke() },
            onDismiss = { accountOpen = false },
        )
    }

    if (accountFlowOpen && services.account != null) {
        LaunchedEffect(accountState) {
            if (accountState is AccountUiState.Ready) {
                accountFlowOpen = false
            }
        }
        Dialog(
            onDismissRequest = { accountFlowOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            AccountFlow(controller = services.account, onClose = { accountFlowOpen = false })
        }
    }

    if (logsOpen && services.logFile != null) {
        LogsDialog(logFile = services.logFile, onDismiss = { logsOpen = false })
    }

    homeEntryOptions?.let { entry ->
        ModalBottomSheet(onDismissRequest = { homeEntryOptions = null }) {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                ListItem(
                    leadingContent = {
                        Icon(
                            Icons.Filled.Reorder,
                            contentDescription = null,
                            tint = AppColors.SubtitleGrey,
                        )
                    },
                    headlineContent = { Text(stringResource(Res.string.reorderMenuItemLabel)) },
                    modifier =
                        Modifier.clickable {
                            homeEntryOptions = null
                            reordering = true
                        },
                )
                ListItem(
                    leadingContent = {
                        Icon(
                            Icons.Filled.Edit,
                            contentDescription = null,
                            tint = AppColors.SubtitleGrey,
                        )
                    },
                    headlineContent = { Text(stringResource(Res.string.editGroupMenuItemLabel)) },
                    modifier =
                        Modifier.clickable {
                            homeEntryOptions = null
                            when (entry) {
                                is NotesStore.HomeEntry.CategoryEntry ->
                                    editingCategory = entry.category
                                is NotesStore.HomeEntry.GroupEntry -> editingGroup = entry.group
                            }
                        },
                )
                ListItem(
                    leadingContent = {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = null,
                            tint = AppColors.SubtitleGrey,
                        )
                    },
                    headlineContent = { Text(stringResource(Res.string.deleteGroupMenuItemLabel)) },
                    modifier =
                        Modifier.clickable {
                            homeEntryOptions = null
                            archiveTarget =
                                when (entry) {
                                    is NotesStore.HomeEntry.CategoryEntry ->
                                        ArchiveTarget.CategoryTarget(entry.category)
                                    is NotesStore.HomeEntry.GroupEntry ->
                                        ArchiveTarget.GroupTarget(entry.group)
                                }
                        },
                )
            }
        }
    }

    editingCategory?.let { category ->
        CategoryAddEditDialog(
            category = category,
            onDismiss = { editingCategory = null },
            onSave = { title, color ->
                editingCategory = null
                val store = notes
                if (store != null) {
                    scope.launch {
                        runCatching { store.updateCategory(category.id!!, title, color) }
                            .onSuccess { updated ->
                                if (updated == null) return@onSuccess
                                val current = level
                                if (
                                    current is HomeLevel.Groups && current.category.id == updated.id
                                ) {
                                    level = HomeLevel.Groups(updated)
                                }
                            }
                            .onFailure { error = it.message ?: it.toString() }
                    }
                }
            },
        )
    }

    editingGroup?.let { group ->
        val store = notes
        if (store != null) {
            GroupAddEditDialog(
                group = group,
                initialCategoryId = group.categoryId,
                initialColor = group.color,
                notes = store,
                onDismiss = { editingGroup = null },
                onSave = { title, color, categoryId, showDateTime, noteBorder ->
                    editingGroup = null
                    mutate {
                        it.updateGroup(
                            groupId = group.id!!,
                            title = title,
                            categoryId = categoryId,
                            color = color,
                            data = GroupData.setSettings(group.data, showDateTime, noteBorder),
                        )
                    }
                },
                onDelete = {
                    editingGroup = null
                    mutate(message = movedMessage) { it.archiveGroup(group.id!!) }
                },
            )
        }
    }
}

private val IMAGE_EXTENSIONS =
    listOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")

@Composable
private fun HomeList(
    entries: List<NotesStore.HomeEntry>?,
    onCategory: (Category) -> Unit,
    onGroup: (Group) -> Unit,
    onLongClick: (NotesStore.HomeEntry) -> Unit = {},
    reordering: Boolean = false,
    onReorderFinished: (List<NotesStore.HomeEntry>) -> Unit = {},
) {
    if (entries == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    if (entries.isEmpty()) {
        HomeCategoriesGroupsEmptyState()
        return
    }
    if (reordering) {
        ReorderableList(
            items = entries,
            key = { it.id.ifEmpty { it.title } },
            onReorderFinished = onReorderFinished,
        ) { entry ->
            WidgetCategoryGroupRow(
                entry = entry,
                color = colorOf(entry.color),
                showSummary = true,
                showCategorySign = false,
            )
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(entries, key = { it.id.ifEmpty { it.title } }) { entry ->
            WidgetCategoryGroupRow(
                entry = entry,
                color = colorOf(entry.color),
                showSummary = true,
                showCategorySign = true,
                onClick = {
                    when (entry) {
                        is NotesStore.HomeEntry.CategoryEntry -> onCategory(entry.category)
                        is NotesStore.HomeEntry.GroupEntry -> onGroup(entry.group)
                    }
                },
                onLongClick = { onLongClick(entry) },
            )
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
    entries: List<NotesStore.HomeEntry.GroupEntry>,
    onClick: (Group) -> Unit,
    onLongClick: ((Group) -> Unit)? = null,
    reordering: Boolean = false,
    onReorderFinished: (List<NotesStore.HomeEntry.GroupEntry>) -> Unit = {},
) {
    if (reordering) {
        ReorderableList(
            items = entries,
            key = { it.id.ifEmpty { it.title } },
            onReorderFinished = onReorderFinished,
        ) { entry ->
            WidgetCategoryGroupRow(
                entry = entry,
                color = colorOf(entry.color),
                showSummary = true,
                showCategorySign = false,
            )
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(top = AppDimens.CategoryGroupsTopPadding)
    ) {
        items(entries, key = { it.id.ifEmpty { it.title } }) { entry ->
            WidgetCategoryGroupRow(
                entry = entry,
                color = colorOf(entry.color),
                showSummary = true,
                showCategorySign = false,
                onClick = { onClick(entry.group) },
                onLongClick = { onLongClick?.invoke(entry.group) },
            )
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

    fun dragStep(delta: Float) {
        val index = dragging ?: return
        offset += delta
        val height =
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.size ?: return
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
                    modifier =
                        Modifier.padding(horizontal = 12.dp).pointerInput(itemKey) {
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

@Composable
private fun DateHeader(date: LocalDate) {
    val timeZone = TimeZone.currentSystemDefault()
    val today = Clock.System.now().toLocalDateTime(timeZone).date
    val daysAgo = today.toEpochDays() - date.toEpochDays()
    val label =
        when {
            daysAgo <= 0L -> stringResource(Res.string.todayLabel)
            daysAgo == 1L -> stringResource(Res.string.yesterdayLabel)
            daysAgo < 7L ->
                when (date.dayOfWeek) {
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
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = AppDimens.DateHeaderVerticalMargin),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier.background(
                        MaterialTheme.colorScheme.surface,
                        RoundedCornerShape(AppDimens.DateHeaderRadius),
                    )
                    .padding(AppDimens.DateHeaderPadding)
        ) {
            Text(
                label,
                modifier = Modifier.alpha(AppDimens.DateHeaderAlpha),
                fontSize = AppDimens.DateHeaderFontSize,
                fontWeight = FontWeight.Bold,
            )
        }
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
    onPush: (Item) -> Unit = {},
    noteBorder: Boolean = true,
    timeFormat: String = AppSettings.H12,
    reverseLayout: Boolean = false,
    selectedItemIds: Set<String> = emptySet(),
    onLongClick: (Item) -> Unit = onClick,
    onReply: ((Item) -> Unit)? = null,
    onJumpToReply: ((String) -> Unit)? = null,
    sync: SyncContainer? = null,
    modifier: Modifier = Modifier.fillMaxSize(),
) {
    val rows: List<Any> =
        remember(items, sections, showDateTime, reverseLayout) {
            if (showDateTime) {
                if (reverseLayout) {
                    sections.flatMap { section -> section.notes + listOf(section.date) }
                } else {
                    sections.flatMap { section -> listOf(section.date) + section.notes }
                }
            } else {
                items
            }
        }
    LazyColumn(
        state = listState,
        reverseLayout = reverseLayout,
        modifier = modifier.fillMaxWidth(),
    ) {
        items(
            rows,
            key = { row ->
                if (row is LocalDate) "date-$row" else (row as Item).id ?: (row as Item).text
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
                val thumbnail =
                    remember(item.id, item.thumbnail) { item.thumbnail?.let { decodeImage(it) } }
                val info =
                    remember(item.data) {
                        if (image || video || audio || document) {
                            MediaData.parse(item.data)
                        } else {
                            null
                        }
                    }
                val contactInfo =
                    remember(item.data) { if (contact) ContactData.parse(item.data) else null }
                val title = info?.title ?: item.text
                val downloadable = item.state == SyncState.DOWNLOADABLE.value
                val selected = item.id != null && item.id in selectedItemIds
                val replyData = remember(item.data) { ReplyData.parse(item.data) }
                val audioSamples =
                    rememberAudioSamples(if (audio && !downloadable) info?.path else null, sync)
                val density = LocalDensity.current
                val maxSwipePx = with(density) { 64.dp.toPx() }
                val triggerSwipePx = with(density) { 44.dp.toPx() }
                val swipeOffset = remember(item.id) { Animatable(0f) }
                val swipeScope = rememberCoroutineScope()
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.inversePrimary
                                } else {
                                    Color.Transparent
                                }
                            )
                            .then(
                                if (onReply != null) {
                                    Modifier.pointerInput(item.id) {
                                        var triggered = false
                                        detectHorizontalDragGestures(
                                            onDragStart = { triggered = false },
                                            onDragEnd = {
                                                if (triggered) onReply(item)
                                                swipeScope.launch { swipeOffset.animateTo(0f) }
                                            },
                                            onDragCancel = {
                                                swipeScope.launch { swipeOffset.animateTo(0f) }
                                            },
                                            onHorizontalDrag = { _, dragAmount ->
                                                val next =
                                                    (swipeOffset.value + dragAmount).coerceIn(
                                                        0f,
                                                        maxSwipePx,
                                                    )
                                                if (next >= triggerSwipePx) triggered = true
                                                swipeScope.launch { swipeOffset.snapTo(next) }
                                            },
                                        )
                                    }
                                } else {
                                    Modifier
                                }
                            )
                            .combinedClickable(
                                onClick = {
                                    when {
                                        selectedItemIds.isNotEmpty() -> onLongClick(item)
                                        downloadable -> onDownload(item)
                                        image || video || audio || document || location ->
                                            onOpenMedia(item)
                                        else -> onClick(item)
                                    }
                                },
                                onLongClick = { onLongClick(item) },
                            ),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    if (swipeOffset.value > 4f) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Reply,
                            contentDescription = null,
                            tint =
                                MaterialTheme.colorScheme.primary.copy(
                                    alpha = (swipeOffset.value / triggerSwipePx).coerceIn(0f, 1f)
                                ),
                            modifier =
                                Modifier.align(Alignment.CenterStart)
                                    .padding(start = 16.dp)
                                    .size(20.dp),
                        )
                    }
                    Box(
                        modifier =
                            Modifier.offset { IntOffset(swipeOffset.value.roundToInt(), 0) }
                                .padding(
                                    horizontal = AppDimens.NoteBubbleMarginHorizontal,
                                    vertical = AppDimens.NoteBubbleMarginVertical,
                                )
                                .background(
                                    if (noteBorder) {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    } else {
                                        Color.Transparent
                                    },
                                    RoundedCornerShape(AppDimens.NoteBubbleRadius),
                                )
                                .padding(AppDimens.NoteBubblePadding)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(AppDimens.NoteTextStartGap),
                        ) {
                            if ((image || contact) && thumbnail != null) {
                                Image(
                                    bitmap = thumbnail,
                                    contentDescription = title,
                                    modifier = Modifier.size(56.dp).clip(CircleShape),
                                    contentScale = ContentScale.Crop,
                                )
                            }
                            if (video && thumbnail != null) {
                                Box(contentAlignment = Alignment.Center) {
                                    Image(
                                        bitmap = thumbnail,
                                        contentDescription =
                                            stringResource(Res.string.noteTypeVideo),
                                        modifier =
                                            Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)),
                                        contentScale = ContentScale.Crop,
                                    )
                                    Text("\u25B6", color = Color.White, fontSize = 18.sp)
                                }
                            }
                            Column(
                                modifier =
                                    Modifier.weight(1f, fill = false)
                                        .padding(start = AppDimens.NoteTextStartGap)
                            ) {
                                if (replyData != null) {
                                    Row(
                                        modifier =
                                            Modifier.padding(bottom = 4.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(
                                                    MaterialTheme.colorScheme
                                                        .surfaceContainerHighest
                                                        .copy(alpha = 0.75f)
                                                )
                                                .clickable(enabled = onJumpToReply != null) {
                                                    onJumpToReply?.invoke(replyData.id)
                                                }
                                                .height(IntrinsicSize.Min)
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier =
                                                Modifier.width(3.dp)
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(MaterialTheme.colorScheme.primary)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = replyData.text.ifBlank { "..." },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (downloadable) {
                                    Text(
                                        stringResource(Res.string.downloadTooltip),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                when {
                                    image && thumbnail != null -> Unit
                                    image ->
                                        Text(
                                            stringResource(Res.string.fileNotAvailableYet),
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                    location ->
                                        Text(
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
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement =
                                                Arrangement.spacedBy(AppDimens.NoteTextStartGap),
                                        ) {
                                            Box(
                                                modifier =
                                                    Modifier.size(32.dp)
                                                        .background(
                                                            MaterialTheme.colorScheme.primary,
                                                            CircleShape,
                                                        ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.PlayArrow,
                                                    contentDescription =
                                                        stringResource(Res.string.noteTypeAudio),
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                            WaveBars(
                                                samples = audioSamples ?: EMPTY_SAMPLES,
                                                height = 28.dp,
                                                modifier = Modifier.weight(1f),
                                            )
                                            (info?.duration ?: readableFileSize(info?.size)).let {
                                                duration ->
                                                Text(
                                                    duration,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color =
                                                        MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                    contact -> {
                                        Text(
                                            contactInfo?.name?.ifEmpty { item.text } ?: item.text,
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
                                            textDecoration =
                                                if (completed) {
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
                                    else ->
                                        Text(
                                            item.text.ifEmpty {
                                                stringResource(Res.string.noteTypeEmpty)
                                            },
                                            style = MaterialTheme.typography.bodyLarge,
                                            textDecoration =
                                                if (completed) {
                                                    TextDecoration.LineThrough
                                                } else {
                                                    null
                                                },
                                        )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.alpha(AppDimens.NoteMetaAlpha),
                            ) {
                                if (item.pinned == 1) {
                                    Icon(
                                        imageVector = Icons.Filled.PushPin,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.inversePrimary,
                                        modifier = Modifier.size(AppDimens.NoteMetaIconSize),
                                    )
                                    Spacer(Modifier.width(AppDimens.NoteMetaIconGap))
                                }
                                if (item.starred == 1) {
                                    Icon(
                                        imageVector = Icons.Filled.Star,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.inversePrimary,
                                        modifier = Modifier.size(AppDimens.NoteMetaIconSize),
                                    )
                                    Spacer(Modifier.width(AppDimens.NoteMetaIconGap))
                                }
                                if (item.state == SyncState.UPLOADING.value) {
                                    // A note waiting to be pushed shows a push button
                                    // instead of an endless spinner.
                                    Icon(
                                        imageVector = Icons.Filled.CloudUpload,
                                        contentDescription =
                                            stringResource(Res.string.syncMenuItemLabel),
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier =
                                            Modifier.size(AppDimens.NoteMetaIconSize).clickable {
                                                onPush(item)
                                            },
                                    )
                                    Spacer(Modifier.width(AppDimens.NoteMetaTimeGap))
                                } else if (item.state == SyncState.DOWNLOADING.value) {
                                    CircularProgressIndicator(
                                        strokeWidth = 1.5.dp,
                                        modifier = Modifier.size(AppDimens.NoteMetaIconSize),
                                    )
                                    Spacer(Modifier.width(AppDimens.NoteMetaTimeGap))
                                } else if (
                                    item.state == SyncState.UPLOADED.value ||
                                        item.state == SyncState.DOWNLOADED.value ||
                                        item.state == SyncState.DOWNLOADABLE.value
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(AppDimens.NoteMetaIconSize),
                                    )
                                    Spacer(Modifier.width(AppDimens.NoteMetaTimeGap))
                                }
                                if (showDateTime && item.at > 0L) {
                                    Text(
                                        text = formatTime(item.at, timeFormat),
                                        fontSize = AppDimens.NoteMetaTimeFontSize,
                                    )
                                }
                            }
                            if (task) {
                                // Size the box to the note text instead of the default 20dp, so
                                // it follows the font size setting along with the text.
                                val boxSize =
                                    with(density) {
                                        MaterialTheme.typography.bodyLarge.fontSize.toDp()
                                    }
                                Checkbox(
                                    checked = completed,
                                    onCheckedChange = { onToggleCompleted(item, it) },
                                    modifier =
                                        Modifier.align(Alignment.CenterVertically)
                                            .padding(start = AppDimens.NoteMetaTimeGap)
                                            .size(boxSize),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPage(notes: NotesStore?, onClick: (Item) -> Unit) {
    var query by remember { mutableStateOf("") }
    var searchedQuery by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf(emptyList<SearchHit>()) }
    var error by remember { mutableStateOf<String?>(null) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val separator = stringResource(Res.string.categoryGroupSeparator)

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

    val lastVisible by remember {
        derivedStateOf { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
    }
    LaunchedEffect(lastVisible, hasMore, loading, searchedQuery, hits.size) {
        if (!hasMore || loading || hits.isEmpty()) return@LaunchedEffect
        if (lastVisible < hits.lastIndex - 2) return@LaunchedEffect
        val store = notes ?: return@LaunchedEffect
        loading = true
        runCatching { store.searchHits(searchedQuery, NotesStore.SEARCH_PAGE_SIZE, hits.size) }
            .onSuccess { page ->
                hits = hits + page
                hasMore = page.size == NotesStore.SEARCH_PAGE_SIZE
            }
            .onFailure { error = it.message ?: it.toString() }
        loading = false
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        error?.let { message -> Text(message, color = MaterialTheme.colorScheme.error) }
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(hits, key = { hit -> hit.item.id ?: hit.item.text }) { hit ->
                SearchResultRow(hit = hit, separator = separator, onClick = { onClick(hit.item) })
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
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(25.dp),
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            placeholder = { Text(stringResource(Res.string.searchHint)) },
        )
    }
}

@Composable
private fun SearchResultRow(hit: SearchHit, separator: String, onClick: () -> Unit) {
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.surfaceContainerLow,
                    RoundedCornerShape(AppDimens.NoteBubbleRadius),
                )
                .clickable(enabled = !hit.isTrashed, onClick = onClick)
                .padding(AppDimens.NoteBubblePadding)
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    hit.header(separator),
                    modifier = Modifier.weight(1f, fill = false),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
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
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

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
    val rows: List<Any> =
        remember(sections) { sections.flatMap { section -> listOf(section.date) + section.notes } }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            rows,
            key = { row ->
                if (row is LocalDate) "date-$row" else (row as Item).id ?: (row as Item).text
            },
        ) { row ->
            if (row is LocalDate) {
                DateHeader(row)
            } else {
                val item = row as Item
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    Box(
                        modifier =
                            Modifier.padding(
                                    horizontal = AppDimens.NoteBubbleMarginHorizontal,
                                    vertical = AppDimens.NoteBubbleMarginVertical,
                                )
                                .background(
                                    MaterialTheme.colorScheme.surfaceContainerLow,
                                    RoundedCornerShape(AppDimens.NoteBubbleRadius),
                                )
                                .clickable { onClick(item) }
                                .padding(AppDimens.NoteBubblePadding)
                    ) {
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
    val rows: List<TrashRow> =
        remember(tab, notes, groups, categories) {
            when (tab) {
                TRASH_GROUPS ->
                    groups.map { TrashRow(it.id ?: it.title, it.title, colorOf(it.color)) }
                TRASH_CATEGORIES ->
                    categories.map { TrashRow(it.id ?: it.title, it.title, colorOf(it.color)) }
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
            val selected = row.id in selection
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .background(
                            if (selected) MaterialTheme.colorScheme.inversePrimary
                            else Color.Transparent
                        )
                        .combinedClickable(
                            onClick = { onToggle(row.id) },
                            onLongClick = { onToggle(row.id) },
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row.color?.let { Dot(it) }
                Text(
                    row.title.ifEmpty { stringResource(Res.string.noteTypeEmpty) },
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

private data class TrashRow(val id: String, val title: String, val color: Color?)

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
    var showDateTime by remember(group.id) { mutableStateOf(GroupData.showDateTime(group.data)) }
    var noteBorder by remember(group.id) { mutableStateOf(GroupData.noteBorder(group.data)) }
    var categoryMenu by remember { mutableStateOf(false) }
    var colorPicker by remember { mutableStateOf(false) }
    var dndCategoryId by remember(notes) { mutableStateOf("") }
    val categoriesFlow = remember(notes) { notes.categoriesFlow() }
    val categories by categoriesFlow.collectAsState(emptyList())
    LaunchedEffect(notes) {
        dndCategoryId = runCatching { notes.dndCategory().id ?: "" }.getOrDefault("")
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
                                    GroupData.setSettings(group.data, showDateTime, noteBorder),
                                )
                            }
                        }
                    ) {
                        Text(stringResource(Res.string.okButtonLabel))
                    }
                }
                Column(
                    modifier =
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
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
                        modifier =
                            Modifier.fillMaxWidth()
                                .clickable { colorPicker = true }
                                .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Dot(colorOf(color))
                        Spacer(Modifier.size(12.dp))
                        Text(stringResource(Res.string.changeColorLabel))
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
                                    ?: stringResource(Res.string.selectCategoryPlaceholder)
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
                        Switch(checked = showDateTime, onCheckedChange = { showDateTime = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(Res.string.noteBorderToggleLabel))
                        Switch(checked = noteBorder, onCheckedChange = { noteBorder = it })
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

    if (colorPicker) {
        ColorPickerDialog(
            initial = color,
            onDismiss = { colorPicker = false },
            onPick = { picked ->
                color = picked
                colorPicker = false
            },
        )
    }
}

@Composable
internal fun ColorPickerDialog(initial: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var selected by remember { mutableStateOf(colorOf(initial)) }
    var hue by remember { mutableStateOf(0f) }
    val hueColors = remember { (0..10).map { step -> Color.hsv(step * 36f, 1f, 1f) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column {
                PICKER_COLORS.chunked(6).forEach { row ->
                    Row(
                        modifier = Modifier.padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        row.forEach { hex ->
                            val swatch = colorOf(hex)
                            Box(
                                modifier =
                                    Modifier.size(30.dp)
                                        .clip(CircleShape)
                                        .background(swatch)
                                        .clickable { selected = swatch },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (swatch == selected) {
                                    Text("\u2713", color = Color.White)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(selected)
                    Spacer(Modifier.size(10.dp))
                    Box(Modifier.weight(1f).height(30.dp)) {
                        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(hueColors)))
                        Slider(
                            value = hue,
                            onValueChange = { value ->
                                hue = value
                                selected = Color.hsv(value * 360f, 1f, 1f)
                            },
                            colors =
                                SliderDefaults.colors(
                                    thumbColor = Color.Transparent,
                                    activeTrackColor = Color.Transparent,
                                    inactiveTrackColor = Color.Transparent,
                                ),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(colorToHex(selected)) }) {
                Text(stringResource(Res.string.okButtonLabel))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancelButtonLabel)) }
        },
    )
}

private val PICKER_COLORS =
    listOf(
        "#06b6d4",
        "#0ea5e9",
        "#3b82f6",
        "#6366f1",
        "#8b5cf6",
        "#ec4899",
        "#14b8a6",
        "#22c55e",
        "#84cc16",
        "#eab308",
        "#f97316",
        "#ef4444",
        "#ffffff",
        "#e5e7eb",
        "#9ca3af",
        "#4b5563",
        "#1f2937",
        "#000000",
    )

@Composable
private fun GroupCreationDialog(onDismiss: () -> Unit, onConfirm: (String, Boolean) -> Unit) {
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
                    Switch(checked = showDateTime, onCheckedChange = { showDateTime = it })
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
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancelButtonLabel)) }
        },
    )
}

@Composable
private fun TextInputDialog(
    title: String,
    hint: String,
    initial: String = "",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }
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
            TextButton(enabled = value.isNotBlank(), onClick = { onConfirm(value.trim()) }) {
                Text(stringResource(Res.string.okButtonLabel))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancelButtonLabel)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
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
    val media =
        current.type == ItemType.IMAGE ||
            current.type == ItemType.VIDEO ||
            current.type == ItemType.AUDIO ||
            current.type == ItemType.DOCUMENT
    val mediaInfo = remember(item.id) { if (media) MediaData.parse(payload) else null }
    var mediaTitle by remember(item.id) { mutableStateOf(mediaInfo?.title.orEmpty()) }
    var savedMediaTitle by remember(item.id) { mutableStateOf(mediaInfo?.title.orEmpty()) }

    fun setType(type: ItemType) {
        current = current.copy(type = type)
        onTypeChange(type)
    }

    LaunchedEffect(value) {
        val trimmed = value.trim()
        if (trimmed.isEmpty() || trimmed == saved) return@LaunchedEffect
        delay(700)
        onSave(trimmed)
        saved = trimmed
    }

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
                        title = {
                            Text(stringResource(Res.string.editNoteTooltip), fontSize = 18.sp)
                        },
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
                        value = value,
                        onValueChange = { value = it },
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

    AlertDialog(
        onDismissRequest = ::close,
        title = { Text(stringResource(Res.string.editNoteTooltip)) },
        text = {
            Column {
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
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (task) {
                        Checkbox(
                            checked = completed,
                            onCheckedChange = { checked ->
                                setType(if (checked) ItemType.COMPLETED_TASK else ItemType.TASK)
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
                        }
                    ) {
                        Text(stringResource(Res.string.starUnstarNotesTooltip))
                    }
                    TextButton(
                        onClick = {
                            val pinned = current.pinned == 0
                            current = current.copy(pinned = if (pinned) 1 else 0)
                            onPinChange(pinned)
                        }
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
        confirmButton = {
            TextButton(onClick = ::close) { Text(stringResource(Res.string.closeTooltip)) }
        },
    )
}

@Composable
private fun ContactPayloadFields(data: String?, onSave: (String, String) -> Unit) {
    val info = remember(data) { ContactData.parse(data) }
    var expanded by remember(data) { mutableStateOf(false) }
    var name by remember(data) { mutableStateOf(info?.name.orEmpty()) }
    var firstName by remember(data) { mutableStateOf(info?.firstName.orEmpty()) }
    var lastName by remember(data) { mutableStateOf(info?.lastName.orEmpty()) }
    var phones by remember(data) { mutableStateOf(info?.phones.orEmpty().joinToString("\n")) }
    var emails by remember(data) { mutableStateOf(info?.emails.orEmpty().joinToString("\n")) }
    var addresses by remember(data) { mutableStateOf(info?.addresses.orEmpty().joinToString("\n")) }
    val canSave =
        name.isNotBlank() || phones.isNotBlank() || emails.isNotBlank() || addresses.isNotBlank()

    fun lines(text: String): List<String> =
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }

    TextButton(onClick = { expanded = !expanded }) {
        Text(stringResource(Res.string.contactAttachmentLabel))
    }
    if (expanded) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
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
                    val edited =
                        ContactInfo(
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

@Composable
private fun LocationPickerDialog(
    location: LocationAccess,
    onDismiss: () -> Unit,
    onPick: (Double, Double) -> Unit,
    initial: GeoPosition? = null,
) {
    var selected by
        remember(initial) {
            mutableStateOf(initial ?: GeoPosition(DEFAULT_MAP_LATITUDE, DEFAULT_MAP_LONGITUDE))
        }
    var focus by remember(initial) { mutableStateOf(initial) }
    var latitudeText by remember(initial) { mutableStateOf(initial?.latitude?.toString() ?: "") }
    var longitudeText by remember(initial) { mutableStateOf(initial?.longitude?.toString() ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val serviceDisabled = stringResource(Res.string.pleaseEnableLocationServicesContent)
    val permissionRequired = stringResource(Res.string.permissionRequiredText)
    val useCurrentLocation = stringResource(Res.string.useCurrentLocationTooltip)
    val latitude = latitudeText.toDoubleOrNull()
    val longitude = longitudeText.toDoubleOrNull()
    val valid =
        latitude != null &&
            longitude != null &&
            latitude in -90.0..90.0 &&
            longitude in -180.0..180.0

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
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(Res.string.cancelButtonLabel))
                    }
                    Text(
                        stringResource(Res.string.selectLocationTitle),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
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
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        LocationMap(
                            selected = selected,
                            focus = focus,
                            onSelect = { selected = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                        FloatingActionButton(
                            onClick = ::useCurrentLocation,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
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
                        TextButton(onClick = ::useCurrentLocation) { Text(useCurrentLocation) }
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
                denied ->
                    Column {
                        Text(stringResource(Res.string.permissionRequiredText))
                        TextButton(
                            onClick = {
                                scope.launch { services.integrations.contacts.openSettings() }
                            }
                        ) {
                            Text(stringResource(Res.string.grantPermissionButtonLabel))
                        }
                    }
                contacts == null -> CircularProgressIndicator()
                else ->
                    LazyColumn(Modifier.heightIn(max = 400.dp)) {
                        items(contacts.orEmpty(), key = { it.id }) { contact ->
                            val name =
                                contact.displayName?.ifEmpty { null }
                                    ?: stringResource(Res.string.noteTypeEmpty)
                            Row(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .clickable {
                                            onPick(contact)
                                            onDismiss()
                                        }
                                        .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val thumbnail =
                                    remember(contact.id, contact.photoThumbnail) {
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
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancelButtonLabel)) }
        },
    )
}

@Composable
private fun MediaViewer(
    item: Item,
    notes: NotesStore?,
    sync: SyncContainer?,
    onDismiss: () -> Unit,
) {
    var media by remember(item.id) { mutableStateOf<List<Item>?>(null) }
    LaunchedEffect(item.id, notes) {
        val loaded = runCatching { notes?.mediaItems(item.groupId) }.getOrNull().orEmpty()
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
                val start = list.indexOfFirst { it.id == item.id }
                // If the tapped item is not in the group's media list (e.g. it is still
                // downloading),
                // show just that item instead of jumping to an unrelated first page.
                val pages = if (start < 0) listOf(item) else list
                val pagerState =
                    rememberPagerState(initialPage = start.coerceAtLeast(0)) { pages.size }
                // The pager state is remembered across reopenings, so align it with the tapped
                // item.
                LaunchedEffect(item.id, pages.size) {
                    val target = pages.indexOfFirst { it.id == item.id }
                    if (target >= 0 && pagerState.currentPage != target) {
                        pagerState.scrollToPage(target)
                    }
                }
                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 0,
                    key = { page -> pages[page].id ?: "page-$page" },
                ) { page ->
                    MediaPage(pages[page], notes, sync)
                }
                Text(
                    "${pagerState.currentPage + 1} / ${pages.size}",
                    modifier = Modifier.align(Alignment.TopCenter).padding(16.dp),
                    color = Color.White,
                )
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) {
                Text(stringResource(Res.string.closeTooltip), color = Color.White)
            }
        }
    }
}

@Composable
private fun rememberAudioSamples(path: String?, sync: SyncContainer?): FloatArray? {
    var samples by remember(path) { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(path, sync) {
        samples = path?.let { sync?.readMediaBytes(it) }?.let { WaveformSamples.fromWav(it) }
    }
    return samples
}

@Composable
private fun MediaPage(item: Item, notes: NotesStore?, sync: SyncContainer?) {
    val info = remember(item.data) { MediaData.parse(item.data) }
    val path = info?.path
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (item.type) {
            ItemType.VIDEO -> {
                if (path == null) {
                    Text(stringResource(Res.string.fileNotAvailableYet), color = Color.White)
                } else {
                    PlatformMediaPlayer(
                        path = path,
                        video = true,
                        modifier =
                            Modifier.fillMaxWidth()
                                .aspectRatio((info?.aspect ?: 16.0 / 9).toFloat()),
                    )
                }
            }
            ItemType.AUDIO -> {
                val samples = rememberAudioSamples(path, sync)
                if (path == null) {
                    Text(stringResource(Res.string.fileNotAvailableYet), color = Color.White)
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
                val image =
                    remember(item.id, item.thumbnail, path) {
                        path?.let { decodeImageFile(it) } ?: item.thumbnail?.let { decodeImage(it) }
                    }
                if (image == null) {
                    Text(stringResource(Res.string.fileNotAvailableYet), color = Color.White)
                } else {
                    ZoomableImage(image, item.text)
                }
            }
        }
    }
}

@Composable
private fun ZoomableImage(image: ImageBitmap, description: String) {
    var scale by remember(image) { mutableFloatStateOf(1f) }
    var translation by remember(image) { mutableStateOf(Offset.Zero) }
    Image(
        bitmap = image,
        contentDescription = description,
        contentScale = ContentScale.Fit,
        modifier =
            Modifier.fillMaxSize()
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
                        translation = if (scale > 1f) translation + pan else Offset.Zero
                    }
                },
    )
}

private val EMPTY_SAMPLES = FloatArray(0)

private const val MEDIA_VIEWER_MAX_ZOOM = 3.5f

@Composable
private fun readableFileSize(bytes: Long?): String {
    if (bytes == null || bytes <= 0L) return stringResource(Res.string.fileSizeZero)
    val units =
        listOf(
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
    val rounded =
        if (unit == 0) {
            value.toLong().toString()
        } else {
            (kotlin.math.round(value * 100) / 100).toString()
        }
    return stringResource(Res.string.fileSizeFormat, rounded, units[unit])
}

private fun colorToHex(color: Color): String {
    val rgb = color.toArgb() and 0xFFFFFF
    return "#" + rgb.toString(16).padStart(6, '0').uppercase()
}

internal fun colorOf(hex: String): Color {
    val cleaned = hex.removePrefix("#")
    val argb =
        when (cleaned.length) {
            6 -> runCatching { 0xFF000000L or cleaned.toLong(16) }.getOrNull()
            8 -> runCatching { cleaned.toLong(16) }.getOrNull()
            else -> null
        }
    return argb?.let { Color(it) } ?: Color(0xFF6C5CE7)
}
