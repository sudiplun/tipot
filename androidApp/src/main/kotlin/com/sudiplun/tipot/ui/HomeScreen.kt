package com.sudiplun.tipot.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Reorder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Workspaces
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.sudiplun.tipot.core.Category
import com.sudiplun.tipot.core.CoreClient
import com.sudiplun.tipot.core.Group
import com.sudiplun.tipot.core.NoteItem
import com.sudiplun.tipot.core.PlanStatus
import com.sudiplun.tipot.core.SyncStatus
import com.sudiplun.tipot.core.TrashData
import java.io.File
import kotlin.math.absoluteValue
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext

private const val AUTO_SYNC_GAP_MILLIS = 8_000L
private const val AUTO_SYNC_RETRY_MILLIS = 60_000L

private data class HomeEntryUi(
    val kind: String,
    val id: String,
    val title: String,
    val color: String,
    val position: Int,
    val category: Category?,
    val group: Group?,
)

private sealed interface ItemListRow {
    data class Header(val title: String, val dateKey: String) : ItemListRow

    data class Entry(val item: NoteItem) : ItemListRow
}

private suspend fun readBytes(context: Context, uri: Uri): ByteArray =
    withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
    }

private fun displayName(context: Context, uri: Uri): String {
    val fromQuery =
        runCatching {
                context.contentResolver
                    .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            }
            .getOrNull()
    return fromQuery?.takeIf { it.isNotBlank() } ?: "file"
}

private fun mediaKind(mime: String): String =
    when {
        mime.startsWith("image/") -> "image"
        mime.startsWith("video/") -> "video"
        mime.startsWith("audio/") -> "audio"
        else -> "document"
    }

private suspend fun loadPreviews(client: CoreClient, groups: List<Group>): Map<String, String> {
    val rows = runCatching { client.previews() }.getOrDefault(emptyMap())
    return groups.associate { group ->
        val row = rows[group.id]
        val preview =
            when {
                row == null -> "Empty note"
                row.type == ITEM_TEXT || row.type == ITEM_TASK || row.type == ITEM_COMPLETED_TASK ->
                    row.text.ifBlank { "Empty note" }
                else -> typeLabel(row.type)
            }
        group.id to preview
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    client: CoreClient,
    settings: AppSettings,
    accountReady: Boolean,
    onOpenSettings: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenAccountFlow: () -> Unit,
    onAccountChanged: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<SyncStatus?>(null) }
    var plan by remember { mutableStateOf<PlanStatus?>(null) }
    var level by remember { mutableStateOf("categories") }
    var collection by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<Category?>(null) }
    var selectedGroup by remember { mutableStateOf<Group?>(null) }
    var categories by remember { mutableStateOf<List<Category>>(emptyList()) }
    var dndGroups by remember { mutableStateOf<List<Group>>(emptyList()) }
    var groups by remember { mutableStateOf<List<Group>>(emptyList()) }
    var items by remember { mutableStateOf<List<NoteItem>>(emptyList()) }
    var activeGroups by remember { mutableStateOf<List<Group>>(emptyList()) }
    var recent by remember { mutableStateOf<List<NoteItem>>(emptyList()) }
    var starred by remember { mutableStateOf<List<NoteItem>>(emptyList()) }
    var searchResults by remember { mutableStateOf<List<NoteItem>>(emptyList()) }
    var trashData by remember { mutableStateOf<TrashData?>(null) }
    var archiveData by remember { mutableStateOf<TrashData?>(null) }
    var dndCategoryId by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var manualSyncing by remember { mutableStateOf(false) }
    var wasOffline by remember { mutableStateOf(false) }
    var openedFromHome by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var reorderMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var trashTab by remember { mutableStateOf("notes") }
    var draft by remember { mutableStateOf("") }
    var replyingTo by remember { mutableStateOf<NoteItem?>(null) }
    var attachmentsOpen by remember { mutableStateOf(false) }
    var recordingOpen by remember { mutableStateOf(false) }
    var locationCreateOpen by remember { mutableStateOf(false) }
    var contactCreateOpen by remember { mutableStateOf(false) }
    var filePickerOpen by remember { mutableStateOf(false) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val inputFocus = remember { FocusRequester() }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var creatingGroup by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<Group?>(null) }
    var editingItem by remember { mutableStateOf<NoteItem?>(null) }
    var viewingItem by remember { mutableStateOf<NoteItem?>(null) }
    var editingLocationItem by remember { mutableStateOf<NoteItem?>(null) }
    var editingContactItem by remember { mutableStateOf<NoteItem?>(null) }
    var archiveTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var trashTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var deleteTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var entryOptions by remember { mutableStateOf<HomeEntryUi?>(null) }
    var goToDateOpen by remember { mutableStateOf(false) }
    var autoOpened by remember { mutableStateOf(false) }
    var autoSyncAt by remember { mutableStateOf(0L) }
    var syncFailed by remember { mutableStateOf(false) }
    var autoSyncPending by remember { mutableStateOf(false) }
    var autoSyncJob by remember { mutableStateOf<Job?>(null) }
    var wasReady by remember { mutableStateOf(accountReady) }
    var groupPreviews by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var categoryGroupCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }

    val online = rememberOnline(context)
    val offline = !online || status?.offline == true
    val canSync by rememberUpdatedState(accountReady && online)
    val showDateTime = selectedGroup?.let { groupShowDateTime(it.data) } ?: true
    val noteBorder = selectedGroup?.let { groupNoteBorder(it.data) } ?: true
    val taskMode = selectedGroup?.let { groupTaskMode(it.data) } ?: false

    suspend fun reload() {
        supervisorScope {
            val statusJob = async { runCatching { client.syncStatus() } }
            val planJob = async { runCatching { client.plan() } }
            val dndIdJob =
                if (dndCategoryId.isEmpty()) async { runCatching { client.dndCategoryId() } }
                else null
            try {
                when (collection) {
                    "recent" -> recent = client.recent()
                    "starred" -> starred = client.starred()
                    "archive" -> archiveData = client.archive()
                    "trash" -> trashData = client.trash()
                    "dnd" -> {
                        val loaded = client.groups("")
                        dndGroups = loaded
                        groupPreviews = groupPreviews + loadPreviews(client, loaded)
                    }
                    "search" -> {}
                    else ->
                        when (level) {
                            "categories" ->
                                supervisorScope {
                                    val catsJob = async { client.categories() }
                                    val dndGroupsJob = async { client.groups("") }
                                    val cats = catsJob.await()
                                    val dnd = dndGroupsJob.await()
                                    categories = cats
                                    dndGroups = dnd
                                    val countsJob =
                                        cats.map { category ->
                                            async {
                                                category.id to
                                                    runCatching { client.groups(category.id).size }
                                                        .getOrDefault(0)
                                            }
                                        }
                                    val previewsJob = async { loadPreviews(client, dnd) }
                                    categoryGroupCounts = countsJob.awaitAll().toMap()
                                    groupPreviews = groupPreviews + previewsJob.await()
                                }
                            "groups" -> {
                                selectedCategory?.let { category ->
                                    val loaded = client.groups(category.id)
                                    groups = loaded
                                    groupPreviews = groupPreviews + loadPreviews(client, loaded)
                                }
                            }
                            "items" -> {
                                selectedGroup?.let { group -> items = client.items(group.id) }
                            }
                        }
                }
            } finally {
                status = statusJob.await().getOrNull()
                plan = planJob.await().getOrNull()
                dndIdJob?.await()?.onSuccess { if (it.isNotEmpty()) dndCategoryId = it }
            }
        }
    }

    suspend fun reloadActiveGroups() {
        activeGroups = coroutineScope {
            val catsJob = async { runCatching { client.categories() }.getOrDefault(emptyList()) }
            val cats = catsJob.await()
            val categoryGroups =
                cats.map { category ->
                    async { runCatching { client.groups(category.id) }.getOrDefault(emptyList()) }
                }
            val dndJob = async { runCatching { client.groups("") }.getOrDefault(emptyList()) }
            categoryGroups.awaitAll().flatten() + dndJob.await()
        }
    }

    fun autoSync(skipRecent: Boolean = false) {
        if (!canSync) return
        if (skipRecent && System.currentTimeMillis() - autoSyncAt < AUTO_SYNC_GAP_MILLIS) return
        autoSyncPending = true
        if (autoSyncJob?.isActive == true) return
        autoSyncJob =
            scope.launch {
                while (autoSyncPending) {
                    val wait = autoSyncAt + AUTO_SYNC_GAP_MILLIS - System.currentTimeMillis()
                    if (wait > 0) delay(wait.coerceAtMost(AUTO_SYNC_GAP_MILLIS))
                    autoSyncPending = false
                    if (!canSync) break
                    autoSyncAt = System.currentTimeMillis()
                    runCatching { client.triggerSync() }
                        .onSuccess {
                            syncFailed = false
                            runCatching { reload() }
                        }
                        .onFailure {
                            if (it is CancellationException) throw it
                            syncFailed = true
                            onAccountChanged()
                        }
                }
            }
    }

    fun runAction(done: (() -> Unit)? = null, action: suspend () -> Unit) {
        scope.launch {
            busy = true
            message = null
            runCatching {
                    action()
                    reload()
                }
                .onSuccess {
                    autoSync()
                    done?.invoke()
                }
                .onFailure {
                    if (it is CancellationException) throw it
                    message = it.message ?: "request failed"
                }
            busy = false
        }
    }

    fun triggerManualSync() {
        if (manualSyncing) return
        manualSyncing = true
        autoSyncAt = System.currentTimeMillis()
        scope.launch {
            try {
                runCatching { client.triggerSync() }
                    .onSuccess {
                        syncFailed = false
                        message = null
                    }
                    .onFailure {
                        if (it is CancellationException) throw it
                        syncFailed = true
                        message = friendlyError(it.message ?: "sync failed")
                        onAccountChanged()
                    }
                runCatching { reload() }
            } finally {
                manualSyncing = false
            }
        }
    }

    LaunchedEffect(level, collection, selectedCategory?.id, selectedGroup?.id) {
        busy = true
        message = null
        runCatching { reload() }
            .onFailure {
                if (it is CancellationException) throw it
                message = it.message ?: "cannot load notes"
            }
        busy = false
        autoSync(skipRecent = true)
    }

    LaunchedEffect(accountReady) {
        if (accountReady && !wasReady) triggerManualSync()
        wasReady = accountReady
    }

    LaunchedEffect(context, settings.syncSeconds) {
        val interval = settings.syncSeconds * 1_000L
        (context as? LifecycleOwner)?.lifecycle?.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (!reorderMode) autoSync(skipRecent = true)
            while (true) {
                delay(1_000)
                val wait = if (syncFailed) minOf(interval, AUTO_SYNC_RETRY_MILLIS) else interval
                val idle = autoSyncJob?.isActive != true && !manualSyncing && !reorderMode
                if (idle && System.currentTimeMillis() - autoSyncAt >= wait) autoSync()
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!autoOpened && settings.autoOpenGroupId.isNotEmpty()) {
            autoOpened = true
            runCatching {
                    if (dndCategoryId.isEmpty()) dndCategoryId = client.dndCategoryId()
                    val cats = client.categories()
                    val candidateGroups = mutableListOf<Group>()
                    cats.forEach { category -> candidateGroups += client.groups(category.id) }
                    candidateGroups += client.groups("")
                    val found = candidateGroups.firstOrNull { it.id == settings.autoOpenGroupId }
                    if (found != null) {
                        val category =
                            cats.firstOrNull { it.id == found.categoryId }
                                ?: Category(dndCategoryId, "DND", "#000000", 0, false)
                        selectedCategory = category
                        selectedGroup = found
                        level = "items"
                        collection = null
                    }
                }
                .onFailure {
                    if (it is CancellationException) throw it
                    message = it.message
                }
        }
    }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            searchResults = emptyList()
            searching = false
            return@LaunchedEffect
        }
        delay(400)
        searching = true
        runCatching { client.search(trimmed) }
            .onSuccess {
                searchResults = it
                message = null
            }
            .onFailure {
                if (it is CancellationException) throw it
                message = it.message ?: "search failed"
            }
        searching = false
    }

    LaunchedEffect(online) {
        if (!online) {
            wasOffline = true
        } else if (wasOffline) {
            wasOffline = false
            if (accountReady) triggerManualSync()
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            runCatching { client.syncStatus() }.onSuccess { status = it }
            delay(5000)
        }
    }

    LaunchedEffect(collection) {
        selectedIds = emptySet()
        if (collection != "search") query = ""
    }

    LaunchedEffect(trashTab) { selectedIds = emptySet() }

    LaunchedEffect(selectedGroup?.id, items.size, busy, recordingOpen) {
        if (selectedGroup != null && items.isEmpty() && !busy && !recordingOpen) {
            runCatching { inputFocus.requestFocus() }
        }
    }

    fun toggleSelection(item: NoteItem) {
        selectedIds = if (item.id in selectedIds) selectedIds - item.id else selectedIds + item.id
    }

    fun showMedia(item: NoteItem) {
        val info = mediaInfo(item.data)
        val path = info?.path
        when {
            path == null -> message = "File is not available yet"
            item.type == ITEM_DOCUMENT -> openDocument(context, path, info.mime)
            else -> viewingItem = item
        }
    }

    fun openMedia(item: NoteItem) {
        val info = mediaInfo(item.data)
        val path = info?.path
        if (item.state != 50 && !mediaFileMissing(item)) {
            showMedia(item)
            return
        }
        if (path == null || info.name == null) {
            message = "File is not available yet"
            return
        }
        runAction(
            action = {
                val ok = client.mediaDownload(item.id, info.name, path)
                if (!ok) throw IllegalStateException("File is not available yet")
            },
            done = { showMedia(item.copy(state = 40)) },
        )
    }

    fun openOrEdit(item: NoteItem) {
        if (selectedIds.isNotEmpty()) {
            toggleSelection(item)
            return
        }
        when (item.type) {
            ITEM_TEXT -> toggleSelection(item)
            ITEM_TASK,
            ITEM_COMPLETED_TASK ->
                runAction { client.completeItem(item.id, item.type != ITEM_COMPLETED_TASK) }
            ITEM_CONTACT -> editingContactItem = item
            ITEM_IMAGE,
            ITEM_VIDEO,
            ITEM_AUDIO,
            ITEM_DOCUMENT -> openMedia(item)
            ITEM_LOCATION -> {
                val position = locationInfo(item.data)
                if (position != null) openLocation(context, position.latitude, position.longitude)
                else editingItem = item
            }
            else -> editingItem = item
        }
    }

    fun editOrOpen(item: NoteItem) {
        when (item.type) {
            ITEM_IMAGE,
            ITEM_VIDEO,
            ITEM_AUDIO,
            ITEM_DOCUMENT -> openMedia(item)
            ITEM_CONTACT -> editingContactItem = item
            ITEM_LOCATION -> {
                val position = locationInfo(item.data)
                if (position != null) openLocation(context, position.latitude, position.longitude)
                else editingItem = item
            }
            else -> editingItem = item
        }
    }

    fun uploadPicked(uri: Uri) {
        val group = selectedGroup ?: return
        scope.launch {
            busy = true
            message = null
            runCatching {
                    val bytes = readBytes(context, uri)
                    if (bytes.isEmpty()) throw IllegalStateException("file is empty")
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    val name = displayName(context, uri)
                    val kind = mediaKind(mime)
                    val reply = replyingTo?.let(::replyJson)
                    client.uploadMedia(
                        groupId = group.id,
                        kind = kind,
                        fileName = name,
                        mime = mime,
                        bytes = bytes,
                        title = if (kind == "document") name else null,
                        replyTo = reply,
                    )
                    replyingTo = null
                    reload()
                }
                .onSuccess { autoSync() }
                .onFailure {
                    if (it is CancellationException) throw it
                    message = it.message ?: "upload failed"
                }
            busy = false
        }
    }

    fun uploadAudio(path: String) {
        val group = selectedGroup ?: return
        scope.launch {
            busy = true
            message = null
            runCatching {
                    val file = File(path)
                    val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                    if (bytes.isEmpty()) throw IllegalStateException("recording is empty")
                    val reply = replyingTo?.let(::replyJson)
                    client.uploadMedia(
                        groupId = group.id,
                        kind = "audio",
                        fileName = file.name,
                        mime = "audio/mp4",
                        bytes = bytes,
                        title = null,
                        replyTo = reply,
                    )
                    replyingTo = null
                    file.delete()
                    reload()
                }
                .onSuccess { autoSync() }
                .onFailure {
                    if (it is CancellationException) throw it
                    message = it.message ?: "upload failed"
                }
            busy = false
        }
    }

    fun updateGroupData(transform: (Group) -> String) {
        val group = selectedGroup ?: return
        scope.launch {
            busy = true
            message = null
            runCatching {
                    val updated =
                        client.updateGroup(
                            group.id,
                            group.title,
                            group.categoryId,
                            group.color,
                            transform(group),
                        )
                    selectedGroup = updated
                    reload()
                }
                .onSuccess { autoSync() }
                .onFailure {
                    if (it is CancellationException) throw it
                    message = it.message ?: "request failed"
                }
            busy = false
        }
    }

    fun createGroupFromEditor(
        title: String,
        color: String,
        categoryId: String,
        dateTime: Boolean,
        border: Boolean,
    ) {
        val targetCategoryId = categoryId.ifEmpty { dndCategoryId }
        val openFromHome = collection == null && level == "categories"
        val data = groupDataWith(null, dateTime, border)
        scope.launch {
            busy = true
            message = null
            runCatching {
                    val created = client.createGroup(targetCategoryId, title, color)
                    val updated =
                        client.updateGroup(created.id, title, targetCategoryId, color, data)
                    val category =
                        categories.firstOrNull { it.id == targetCategoryId }
                            ?: Category(dndCategoryId, "DND", "#000000", 0, false)
                    selectedCategory = category
                    selectedGroup = updated
                    openedFromHome = openFromHome
                    collection = null
                    level = "items"
                    reload()
                }
                .onSuccess { autoSync() }
                .onFailure {
                    if (it is CancellationException) throw it
                    message = it.message ?: "request failed"
                }
            busy = false
        }
    }

    fun deleteTrashSelection(permanent: Boolean) {
        if (selectedIds.isEmpty()) return
        val ids = selectedIds.toList()
        val tab = trashTab
        val inArchive = collection == "archive"
        scope.launch {
            busy = true
            message = null
            runCatching {
                    ids.forEach { id ->
                        if (inArchive) {
                            when (tab) {
                                "groups" ->
                                    if (permanent) client.trashGroup(id)
                                    else client.restoreGroup(id)
                                "categories" ->
                                    if (permanent) client.trashCategory(id)
                                    else client.restoreCategory(id)
                                else ->
                                    if (permanent) client.trashItem(id) else client.restoreItem(id)
                            }
                        } else if (permanent) {
                            when (tab) {
                                "groups" -> client.deleteGroup(id)
                                "categories" -> client.deleteCategory(id)
                                else -> client.deleteItem(id)
                            }
                        } else {
                            when (tab) {
                                "groups" -> client.untrashGroup(id)
                                "categories" -> client.untrashCategory(id)
                                else -> client.untrashItem(id)
                            }
                        }
                    }
                    selectedIds = emptySet()
                    reload()
                }
                .onSuccess { autoSync() }
                .onFailure {
                    if (it is CancellationException) throw it
                    message = it.message ?: "request failed"
                }
            busy = false
        }
    }

    val imagePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) uploadPicked(uri)
        }
    val filePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) uploadPicked(uri)
        }
    val cameraLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
            val uri = cameraUri
            cameraUri = null
            if (saved && uri != null) uploadPicked(uri)
        }
    val cameraPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                val uri = captureImageUri(context)
                cameraUri = uri
                cameraLauncher.launch(uri)
            } else {
                message = "Camera permission required"
            }
        }
    val micPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) recordingOpen = true else message = "Microphone permission required"
        }

    fun startRecording() {
        val granted =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (granted) recordingOpen = true
        else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun leaveLevel() {
        if (level == "items") {
            selectedGroup = null
            if (openedFromHome) {
                selectedCategory = null
                openedFromHome = false
                level = "categories"
            } else {
                level = "groups"
            }
        } else {
            selectedCategory = null
            level = "categories"
        }
    }

    fun navigateBack() {
        when {
            reorderMode -> reorderMode = false
            selectedIds.isNotEmpty() -> selectedIds = emptySet()
            collection != null -> collection = null
            else -> leaveLevel()
        }
    }

    BackHandler(
        enabled =
            reorderMode || selectedIds.isNotEmpty() || collection != null || level != "categories"
    ) {
        navigateBack()
    }

    val title =
        when {
            reorderMode -> "Reordering"
            collection == "recent" -> "Recent notes"
            collection == "search" -> "Search"
            collection == "starred" -> "Starred notes"
            collection == "archive" -> "Archive"
            collection == "trash" -> "Trash"
            collection == "dnd" -> "DND"
            level == "groups" -> selectedCategory?.title?.ifBlank { "Untitled" } ?: "Tipot"
            level == "items" -> selectedGroup?.title?.ifBlank { "Untitled group" } ?: "Tipot"
            else -> "Tipot"
        }

    val homeEntries: List<HomeEntryUi> =
        (categories.map { category ->
                HomeEntryUi(
                    "category",
                    category.id,
                    category.title,
                    category.color,
                    category.position,
                    category,
                    null,
                )
            } +
                dndGroups.map { group ->
                    HomeEntryUi(
                        "group",
                        group.id,
                        group.title,
                        group.color,
                        group.position,
                        categories.firstOrNull { it.id == group.categoryId },
                        group,
                    )
                })
            .sortedBy { it.position }

    val itemRows: List<ItemListRow> =
        if (showDateTime) {
            sectionItems(items).flatMap { section ->
                section.items.map { ItemListRow.Entry(it) } +
                    ItemListRow.Header(section.title, section.dateKey)
            }
        } else {
            items.map { ItemListRow.Entry(it) }
        }
    val itemListState = rememberLazyListState()
    val datePickerState = rememberDatePickerState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontSize = AppDimens.AppBarTitleFontSize.sp) },
                navigationIcon = {
                    if (reorderMode) {
                        TextButton(onClick = { reorderMode = false }) {
                            Text("\u2190", style = MaterialTheme.typography.titleLarge)
                        }
                    } else if (collection != null) {
                        TextButton(
                            onClick = {
                                collection = null
                                selectedIds = emptySet()
                            }
                        ) {
                            Text("\u2190", style = MaterialTheme.typography.titleLarge)
                        }
                    } else if (level != "categories") {
                        IconButton(onClick = { leaveLevel() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                        }
                    }
                },
                actions = {
                    if (offline) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(end = 10.dp),
                        ) {
                            Icon(
                                Icons.Filled.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                "No internet",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                    if (
                        (collection == "trash" || collection == "archive") &&
                            selectedIds.isNotEmpty()
                    ) {
                        TextButton(onClick = { deleteTrashSelection(false) }, enabled = !busy) {
                            Text("Restore")
                        }
                        TextButton(onClick = { deleteTrashSelection(true) }, enabled = !busy) {
                            if (collection == "archive") {
                                Text("Move to trash")
                            } else {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    if (collection == null && level == "groups") {
                        IconButton(
                            onClick = {
                                val category = selectedCategory ?: return@IconButton
                                editingCategory = category
                            },
                            modifier = Modifier.padding(AppDimens.CategoryEditIconPadding.dp),
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null)
                        }
                    } else {
                        if (collection == null && level == "categories" && !accountReady) {
                            Surface(
                                onClick = onOpenAccountFlow,
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 10.dp),
                            ) {
                                Text(
                                    "Sync",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                        if (collection != "search" && !(collection == null && level == "items")) {
                            IconButton(onClick = { collection = "search" }) {
                                Icon(Icons.Filled.Search, contentDescription = "Search")
                            }
                        }
                        if (collection == null && level == "items") {
                            IconButton(
                                onClick = {
                                    updateGroupData { group ->
                                        groupDataWith(group.data, null, null, !taskMode)
                                    }
                                }
                            ) {
                                Icon(
                                    Icons.Filled.Checklist,
                                    contentDescription = "Checklist",
                                    tint =
                                        if (taskMode) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = null)
                            }
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                            ) {
                                if (
                                    level == "items" ||
                                        collection == "recent" ||
                                        collection == "starred"
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Go to date") },
                                        onClick = {
                                            goToDateOpen = true
                                            menuOpen = false
                                        },
                                    )
                                }
                                if (collection == null && level == "items") {
                                    DropdownMenuItem(
                                        text = { Text("Edit group") },
                                        onClick = {
                                            editingGroup = selectedGroup
                                            menuOpen = false
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Date and time") },
                                        trailingIcon = { if (showDateTime) Text("\u2713") },
                                        onClick = {
                                            updateGroupData { group ->
                                                groupDataWith(group.data, !showDateTime, null)
                                            }
                                            menuOpen = false
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Checklist mode") },
                                        trailingIcon = { if (taskMode) Text("\u2713") },
                                        onClick = {
                                            updateGroupData { group ->
                                                groupDataWith(group.data, null, null, !taskMode)
                                            }
                                            menuOpen = false
                                        },
                                    )
                                }
                                if (collection != null || level != "items") {
                                    DropdownMenuItem(
                                        text = { Text("Recent notes") },
                                        onClick = {
                                            collection = "recent"
                                            level = "categories"
                                            menuOpen = false
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Starred notes") },
                                        onClick = {
                                            collection = "starred"
                                            level = "categories"
                                            menuOpen = false
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Archive") },
                                        onClick = {
                                            collection = "archive"
                                            level = "categories"
                                            menuOpen = false
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Trash") },
                                        onClick = {
                                            collection = "trash"
                                            level = "categories"
                                            menuOpen = false
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Sync") },
                                        onClick = {
                                            menuOpen = false
                                            if (accountReady) {
                                                triggerManualSync()
                                            } else {
                                                onOpenAccountFlow()
                                            }
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Settings") },
                                        onClick = {
                                            menuOpen = false
                                            onOpenSettings()
                                        },
                                    )
                                    if (accountReady) {
                                        DropdownMenuItem(
                                            text = { Text("Account") },
                                            onClick = {
                                                menuOpen = false
                                                onOpenAccount()
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (collection == "dnd" || (collection == null && level != "items")) {
                FloatingActionButton(
                    onClick = {
                        when {
                            reorderMode -> reorderMode = false
                            collection == "dnd" -> creatingGroup = true
                            level == "categories" -> creatingGroup = true
                            level == "groups" -> creatingGroup = true
                        }
                    },
                    shape = CircleShape,
                ) {
                    Icon(
                        if (reorderMode) Icons.Filled.Check else Icons.Filled.Add,
                        contentDescription = "New",
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier =
                Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
        ) {
            if (manualSyncing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            val syncMessage = message ?: status?.error?.let(::friendlyError)
            syncMessage?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            when (collection) {
                "recent" -> ItemCollection(recent, settings, { editOrOpen(it) }, {})
                "starred" -> ItemCollection(starred, settings, { editOrOpen(it) }, {})
                "search" ->
                    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        LazyColumn(
                            state = itemListState,
                            reverseLayout = true,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding =
                                androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(
                                count = searchResults.size,
                                key = { index -> searchResults[index].id },
                            ) { index ->
                                val item = searchResults[index]
                                Box(
                                    modifier =
                                        Modifier.fillMaxWidth()
                                            .background(
                                                MaterialTheme.colorScheme.surfaceContainerLow,
                                                RoundedCornerShape(AppDimens.NoteBubbleRadius.dp),
                                            )
                                            .clickable { editOrOpen(item) }
                                            .padding(AppDimens.NoteBubblePadding.dp)
                                ) {
                                    Text(
                                        item.text.ifBlank { typeLabel(item.type) },
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(25.dp),
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            placeholder = { Text("Search notes") },
                        )
                    }
                "trash",
                "archive" -> {
                    val source = if (collection == "archive") archiveData else trashData
                    Column(modifier = Modifier.fillMaxSize()) {
                        TabRow(
                            selectedTabIndex =
                                when (trashTab) {
                                    "groups" -> 1
                                    "categories" -> 2
                                    else -> 0
                                }
                        ) {
                            Tab(
                                selected = trashTab == "notes",
                                onClick = { trashTab = "notes" },
                                text = { Text("Notes") },
                            )
                            Tab(
                                selected = trashTab == "groups",
                                onClick = { trashTab = "groups" },
                                text = { Text("Groups") },
                            )
                            Tab(
                                selected = trashTab == "categories",
                                onClick = { trashTab = "categories" },
                                text = { Text("Categories") },
                            )
                        }
                        val trash = source
                        if (trash == null) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator()
                            }
                        } else {
                            val rows =
                                when (trashTab) {
                                    "groups" ->
                                        trash.groups.map {
                                            Triple(
                                                it.id,
                                                it.title.ifBlank { "Untitled group" },
                                                it.color,
                                            )
                                        }
                                    "categories" ->
                                        trash.categories.map {
                                            Triple(it.id, it.title.ifBlank { "Category" }, it.color)
                                        }
                                    else ->
                                        trash.items.map {
                                            Triple(
                                                it.id,
                                                it.text.ifBlank { typeLabel(it.type) },
                                                null,
                                            )
                                        }
                                }
                            if (rows.isEmpty()) {
                                EmptyHome()
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding =
                                        androidx.compose.foundation.layout.PaddingValues(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(
                                        count = rows.size,
                                        key = { index -> rows[index].first },
                                    ) { index ->
                                        val row = rows[index]
                                        TrashRow(
                                            label = row.second,
                                            color = row.third,
                                            selected = row.first in selectedIds,
                                            onToggle = {
                                                selectedIds =
                                                    if (row.first in selectedIds)
                                                        selectedIds - row.first
                                                    else selectedIds + row.first
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                "dnd" ->
                    PullToRefreshBox(
                        isRefreshing = manualSyncing,
                        onRefresh = { if (accountReady) triggerManualSync() },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (dndGroups.isEmpty()) {
                                EmptyHome()
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding =
                                        androidx.compose.foundation.layout.PaddingValues(
                                            top = AppDimens.CategoryGroupsTopPadding.dp
                                        ),
                                ) {
                                    items(
                                        count = dndGroups.size,
                                        key = { index -> dndGroups[index].id },
                                    ) { index ->
                                        val group = dndGroups[index]
                                        GroupRow(
                                            group = group,
                                            summary = groupPreviews[group.id] ?: "Empty note",
                                            reorder = false,
                                            onUp = null,
                                            onDown = null,
                                            onClick = {
                                                selectedCategory =
                                                    Category(
                                                        dndCategoryId,
                                                        "DND",
                                                        "#000000",
                                                        0,
                                                        false,
                                                    )
                                                selectedGroup = group
                                                openedFromHome = false
                                                collection = null
                                                level = "items"
                                            },
                                            onLongClick = { editingGroup = group },
                                        )
                                    }
                                }
                            }
                        }
                    }
                else ->
                    when (level) {
                        "categories" ->
                            PullToRefreshBox(
                                isRefreshing = manualSyncing,
                                onRefresh = { if (accountReady) triggerManualSync() },
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    if (homeEntries.isEmpty()) {
                                        EmptyHome()
                                    } else if (reorderMode) {
                                        ReorderableList(
                                            items = categories,
                                            key = { it.id },
                                            onReorderFinished = { list ->
                                                categories = list
                                                runAction {
                                                    client.reorder("category", list.map { it.id })
                                                }
                                            },
                                        ) { category ->
                                            CategoryGroupRow(
                                                title = category.title.ifBlank { "Category" },
                                                color = category.color,
                                                subtitle = "",
                                                isGroup = false,
                                                showChevron = false,
                                                onClick = {},
                                                onLongClick = {},
                                            )
                                        }
                                    } else {
                                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                                            items(
                                                count = homeEntries.size,
                                                key = { index -> homeEntries[index].id },
                                            ) { index ->
                                                val entry = homeEntries[index]
                                                val count = categoryGroupCounts[entry.id] ?: 0
                                                val summary =
                                                    if (entry.kind == "category") {
                                                        if (count == 1) "1 group"
                                                        else "$count groups"
                                                    } else {
                                                        entry.group?.let { groupPreviews[it.id] }
                                                            ?: "Empty note"
                                                    }
                                                HomeEntryRow(
                                                    entry = entry,
                                                    summary = summary,
                                                    onClick = {
                                                        if (
                                                            entry.kind == "category" &&
                                                                entry.category != null
                                                        ) {
                                                            selectedCategory = entry.category
                                                            openedFromHome = false
                                                            level = "groups"
                                                        } else if (entry.group != null) {
                                                            selectedCategory =
                                                                entry.category
                                                                    ?: Category(
                                                                        dndCategoryId,
                                                                        "DND",
                                                                        "#000000",
                                                                        0,
                                                                        false,
                                                                    )
                                                            selectedGroup = entry.group
                                                            openedFromHome = true
                                                            level = "items"
                                                        }
                                                    },
                                                    onLongClick = { entryOptions = entry },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        "groups" ->
                            PullToRefreshBox(
                                isRefreshing = manualSyncing,
                                onRefresh = { if (accountReady) triggerManualSync() },
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    if (groups.isEmpty()) {
                                        EmptyHome()
                                    } else if (reorderMode) {
                                        ReorderableList(
                                            items = groups,
                                            key = { it.id },
                                            onReorderFinished = { list ->
                                                groups = list
                                                runAction {
                                                    client.reorder("group", list.map { it.id })
                                                }
                                            },
                                        ) { group ->
                                            CategoryGroupRow(
                                                title = group.title.ifBlank { "Untitled group" },
                                                color = group.color,
                                                subtitle = "",
                                                isGroup = true,
                                                showChevron = false,
                                                onClick = {},
                                                onLongClick = {},
                                            )
                                        }
                                    } else {
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding =
                                                androidx.compose.foundation.layout.PaddingValues(
                                                    top = AppDimens.CategoryGroupsTopPadding.dp
                                                ),
                                        ) {
                                            items(
                                                count = groups.size,
                                                key = { index -> groups[index].id },
                                            ) { index ->
                                                val group = groups[index]
                                                GroupRow(
                                                    group = group,
                                                    summary =
                                                        groupPreviews[group.id] ?: "Empty note",
                                                    reorder = false,
                                                    onUp = null,
                                                    onDown = null,
                                                    onClick = {
                                                        selectedGroup = group
                                                        openedFromHome = false
                                                        level = "items"
                                                    },
                                                    onLongClick = {
                                                        entryOptions =
                                                            HomeEntryUi(
                                                                "group",
                                                                group.id,
                                                                group.title,
                                                                group.color,
                                                                group.position,
                                                                selectedCategory,
                                                                group,
                                                            )
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        else -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    LazyColumn(
                                        state = itemListState,
                                        reverseLayout = true,
                                        modifier = Modifier.fillMaxSize(),
                                    ) {
                                        items(
                                            count = itemRows.size,
                                            key = { index ->
                                                when (val row = itemRows[index]) {
                                                    is ItemListRow.Header -> "header-${row.title}"
                                                    is ItemListRow.Entry -> row.item.id
                                                }
                                            },
                                        ) { index ->
                                            when (val row = itemRows[index]) {
                                                is ItemListRow.Header -> DateHeader(row.title)
                                                is ItemListRow.Entry -> {
                                                    val item = row.item
                                                    NoteCard(
                                                        item = item,
                                                        showTime = showDateTime,
                                                        timeFormat = settings.timeFormat,
                                                        selected = item.id in selectedIds,
                                                        noteBorder = noteBorder,
                                                        onClick = { openOrEdit(item) },
                                                        onLongClick = { toggleSelection(item) },
                                                        onToggleCompleted = { checked ->
                                                            runAction {
                                                                client.completeItem(
                                                                    item.id,
                                                                    checked,
                                                                )
                                                            }
                                                        },
                                                        onPush = { triggerManualSync() },
                                                        onReply = {
                                                            replyingTo = item
                                                            selectedIds = emptySet()
                                                        },
                                                        onJumpToReply = { targetId ->
                                                            val index =
                                                                itemRows.indexOfFirst { row ->
                                                                    row is ItemListRow.Entry &&
                                                                        row.item.id == targetId
                                                                }
                                                            if (index >= 0) {
                                                                scope.launch {
                                                                    itemListState
                                                                        .animateScrollToItem(index)
                                                                }
                                                            }
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (items.isEmpty() && !busy) {
                                        EmptyHome()
                                    }
                                }
                                if (selectedIds.isNotEmpty()) {
                                    SelectionBar(
                                        items = items.filter { it.id in selectedIds },
                                        onClear = { selectedIds = emptySet() },
                                        onReply = { item ->
                                            replyingTo = item
                                            selectedIds = emptySet()
                                        },
                                        onCopy = {
                                            val copy =
                                                items
                                                    .filter { it.id in selectedIds }
                                                    .filter {
                                                        it.type == ITEM_TEXT ||
                                                            it.type == ITEM_TASK ||
                                                            it.type == ITEM_COMPLETED_TASK
                                                    }
                                                    .reversed()
                                                    .joinToString("\n") { it.text }
                                            copyText(context, copy)
                                            selectedIds = emptySet()
                                        },
                                        onToggleTaskType = {
                                            val chosen = items.filter { it.id in selectedIds }
                                            val allTasks =
                                                chosen.all {
                                                    it.type == ITEM_TASK ||
                                                        it.type == ITEM_COMPLETED_TASK
                                                }
                                            val targetType = if (allTasks) ITEM_TEXT else ITEM_TASK
                                            val ids = chosen.map { it.id }
                                            selectedIds = emptySet()
                                            runAction {
                                                ids.forEach { client.setItemType(it, targetType) }
                                            }
                                        },
                                        onShare = {
                                            val text =
                                                items
                                                    .filter { it.id in selectedIds }
                                                    .map { it.text }
                                                    .filter { it.isNotBlank() }
                                                    .joinToString("\n")
                                            shareText(context, text)
                                            selectedIds = emptySet()
                                        },
                                        onEdit = {
                                            val target =
                                                items.filter { it.id in selectedIds }.singleOrNull()
                                            selectedIds = emptySet()
                                            if (target != null) editingItem = target
                                        },
                                        onToggleStar = {
                                            val chosen = items.filter { it.id in selectedIds }
                                            val target = !chosen.all { it.starred }
                                            val ids = chosen.map { it.id }
                                            selectedIds = emptySet()
                                            runAction {
                                                ids.forEach { client.starItem(it, target) }
                                            }
                                        },
                                        onTogglePin = {
                                            val chosen = items.filter { it.id in selectedIds }
                                            val target = !chosen.all { it.pinned }
                                            val ids = chosen.map { it.id }
                                            selectedIds = emptySet()
                                            runAction { ids.forEach { client.pinItem(it, target) } }
                                        },
                                        onArchive = {
                                            val ids =
                                                items.filter { it.id in selectedIds }.map { it.id }
                                            selectedIds = emptySet()
                                            runAction { ids.forEach { client.archiveItem(it) } }
                                        },
                                        onTrash = {
                                            val ids =
                                                items.filter { it.id in selectedIds }.map { it.id }
                                            selectedIds = emptySet()
                                            runAction { ids.forEach { client.trashItem(it) } }
                                        },
                                    )
                                } else {
                                    val group = selectedGroup
                                    if (group != null) {
                                        if (recordingOpen) {
                                            AudioRecordingBar(
                                                onCancel = { recordingOpen = false },
                                                onSaved = { path ->
                                                    recordingOpen = false
                                                    uploadAudio(path)
                                                },
                                            )
                                        } else {
                                            BottomInputBar(
                                                draft = draft,
                                                taskMode = taskMode,
                                                replyingTo = replyingTo,
                                                focusRequester = inputFocus,
                                                onDraftChange = { draft = it },
                                                onCancelReply = { replyingTo = null },
                                                onAttach = { attachmentsOpen = true },
                                                onMic = { startRecording() },
                                                onSend = {
                                                    val text = draft.trim()
                                                    if (text.isNotEmpty()) {
                                                        val reply = replyingTo?.let(::replyJson)
                                                        draft = ""
                                                        replyingTo = null
                                                        runAction {
                                                            client.createItem(
                                                                groupId = group.id,
                                                                text = text,
                                                                type =
                                                                    if (taskMode) ITEM_TASK
                                                                    else ITEM_TEXT,
                                                                replyTo = reply,
                                                            )
                                                        }
                                                    }
                                                },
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

    if (attachmentsOpen) {
        ModalBottomSheet(onDismissRequest = { attachmentsOpen = false }) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    "Attach",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                )
                AttachRow("Camera", Icons.Filled.PhotoCamera) {
                    attachmentsOpen = false
                    if (
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                    ) {
                        val uri = captureImageUri(context)
                        cameraUri = uri
                        cameraLauncher.launch(uri)
                    } else {
                        cameraPermission.launch(Manifest.permission.CAMERA)
                    }
                }
                AttachRow("Photos", Icons.Filled.Image) {
                    attachmentsOpen = false
                    imagePicker.launch(arrayOf("image/*"))
                }
                AttachRow("Files", Icons.Filled.Folder) {
                    attachmentsOpen = false
                    filePickerOpen = true
                }
                AttachRow("Location", Icons.Filled.Place) {
                    attachmentsOpen = false
                    locationCreateOpen = true
                }
                AttachRow("Contact", Icons.Filled.Person) {
                    attachmentsOpen = false
                    contactCreateOpen = true
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    if (locationCreateOpen) {
        MapPickerDialog(
            initial = null,
            onDismiss = { locationCreateOpen = false },
            onPick = { latitude, longitude ->
                locationCreateOpen = false
                val group = selectedGroup ?: return@MapPickerDialog
                val reply = replyingTo?.let(::replyJson)
                replyingTo = null
                runAction {
                    client.createItem(
                        groupId = group.id,
                        text = "DND|#location",
                        type = ITEM_LOCATION,
                        data = locationData(latitude, longitude),
                        replyTo = reply,
                    )
                }
            },
        )
    }

    if (contactCreateOpen) {
        ContactPickerDialog(
            onDismiss = { contactCreateOpen = false },
            onPick = { info ->
                contactCreateOpen = false
                val group = selectedGroup ?: return@ContactPickerDialog
                val reply = replyingTo?.let(::replyJson)
                replyingTo = null
                runAction {
                    client.createItem(
                        groupId = group.id,
                        text = contactText(info),
                        type = ITEM_CONTACT,
                        data = contactData(info),
                        replyTo = reply,
                    )
                }
            },
        )
    }

    if (filePickerOpen) {
        FilePickerDialog(
            onDismiss = { filePickerOpen = false },
            onPick = { uri ->
                filePickerOpen = false
                uploadPicked(uri)
            },
            onSystemPicker = {
                filePickerOpen = false
                filePicker.launch(arrayOf("*/*"))
            },
        )
    }

    editingCategory?.let { category ->
        CategoryEditorDialog(
            category = category,
            onDismiss = { editingCategory = null },
            onSave = { title, color ->
                runAction {
                    val updated = client.updateCategory(category.id, title, color)
                    if (selectedCategory?.id == updated.id) selectedCategory = updated
                }
            },
            onArchive = {
                runAction {
                    client.archiveCategory(category.id)
                    if (selectedCategory?.id == category.id) {
                        selectedCategory = null
                        level = "categories"
                    }
                }
            },
            onTrash = {
                runAction {
                    client.trashCategory(category.id)
                    if (selectedCategory?.id == category.id) {
                        selectedCategory = null
                        level = "categories"
                    }
                }
            },
        )
    }
    if (creatingGroup) {
        GroupEditorDialog(
            group = null,
            categories = categories,
            dndCategoryId = dndCategoryId,
            initialCategoryId =
                if (collection == "dnd") dndCategoryId else selectedCategory?.id.orEmpty(),
            initialColor =
                if (collection == "dnd" || level == "categories") "#00BCD4"
                else selectedCategory?.color ?: "#06b6d4",
            onDismiss = { creatingGroup = false },
            onSave = { title, color, categoryId, dateTime, border ->
                createGroupFromEditor(title, color, categoryId, dateTime, border)
            },
            onCreateCategory = { title, color ->
                client.createCategory(title).also { client.updateCategory(it.id, title, color) }
            },
        )
    }
    editingGroup?.let { group ->
        GroupEditorDialog(
            group = group,
            categories = categories,
            dndCategoryId = dndCategoryId,
            initialCategoryId = group.categoryId,
            initialColor = group.color,
            onDismiss = { editingGroup = null },
            onCreateCategory = { title, color ->
                client.createCategory(title).also { client.updateCategory(it.id, title, color) }
            },
            onSave = { title, color, categoryId, dateTime, border ->
                runAction {
                    val updated =
                        client.updateGroup(
                            group.id,
                            title,
                            categoryId,
                            color,
                            groupDataWith(group.data, dateTime, border),
                        )
                    if (selectedGroup?.id == group.id) selectedGroup = updated
                }
            },
            onArchive = { runAction { client.archiveGroup(group.id) } },
            onTrash = { runAction { client.trashGroup(group.id) } },
        )
    }
    editingItem?.let { item ->
        ItemEditorDialog(
            item = item,
            groups = activeGroups,
            onDismiss = { editingItem = null },
            onSaveText = { text -> runAction { client.updateItem(item.id, text = text) } },
            onSaveData = { data -> runAction { client.updateItemData(item.id, data) } },
            onTypeChange = { type -> runAction { client.setItemType(item.id, type) } },
            onStar = { value -> runAction { client.starItem(item.id, value) } },
            onPin = { value -> runAction { client.pinItem(item.id, value) } },
            onMove = { groupId -> runAction { client.moveItem(item.id, groupId) } },
            onArchive = { runAction { client.archiveItem(item.id) } },
            onTrash = { runAction { client.trashItem(item.id) } },
            onPickLocation = {
                editingItem = null
                editingLocationItem = item
            },
            onEditContact = {
                editingItem = null
                editingContactItem = item
            },
        )
    }
    editingLocationItem?.let { item ->
        MapPickerDialog(
            initial = locationInfo(item.data),
            onDismiss = { editingLocationItem = null },
            onPick = { latitude, longitude ->
                editingLocationItem = null
                runAction { client.updateItemData(item.id, locationData(latitude, longitude)) }
            },
        )
    }
    editingContactItem?.let { item ->
        ContactEditorDialog(
            initial = contactInfo(item.data),
            onDismiss = { editingContactItem = null },
            onSave = { info ->
                editingContactItem = null
                runAction {
                    client.updateItem(item.id, text = contactText(info), data = contactData(info))
                }
            },
        )
    }
    viewingItem?.let { item -> MediaViewer(item = item, onDismiss = { viewingItem = null }) }

    entryOptions?.let { entry ->
        ModalBottomSheet(onDismissRequest = { entryOptions = null }) {
            Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                ListItem(
                    leadingContent = {
                        Icon(
                            Icons.Filled.Reorder,
                            contentDescription = null,
                            tint = AppColors.SubtitleGrey,
                        )
                    },
                    headlineContent = { Text("Reorder") },
                    modifier =
                        Modifier.clickable {
                            entryOptions = null
                            reorderMode = true
                        },
                )
                if (entry.kind == "category" && entry.category != null) {
                    ListItem(
                        leadingContent = {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = null,
                                tint = AppColors.SubtitleGrey,
                            )
                        },
                        headlineContent = { Text("Edit") },
                        modifier =
                            Modifier.clickable {
                                entryOptions = null
                                editingCategory = entry.category
                            },
                    )
                } else if (entry.group != null) {
                    ListItem(
                        leadingContent = {
                            Icon(
                                Icons.Filled.Edit,
                                contentDescription = null,
                                tint = AppColors.SubtitleGrey,
                            )
                        },
                        headlineContent = { Text("Edit") },
                        modifier =
                            Modifier.clickable {
                                entryOptions = null
                                editingGroup = entry.group
                            },
                    )
                }
                ListItem(
                    leadingContent = {
                        Icon(
                            Icons.Filled.Archive,
                            contentDescription = null,
                            tint = AppColors.SubtitleGrey,
                        )
                    },
                    headlineContent = { Text("Archive") },
                    modifier =
                        Modifier.clickable {
                            entryOptions = null
                            archiveTarget = entry.kind to entry.id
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
                    headlineContent = { Text("Move to trash") },
                    modifier =
                        Modifier.clickable {
                            entryOptions = null
                            trashTarget = entry.kind to entry.id
                        },
                )
                ListItem(
                    leadingContent = {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    headlineContent = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                    modifier =
                        Modifier.clickable {
                            entryOptions = null
                            deleteTarget = entry.kind to entry.id
                        },
                )
            }
        }
    }
    archiveTarget?.let { (kind, id) ->
        AlertDialog(
            onDismissRequest = { archiveTarget = null },
            title = { Text("Move to Archive?") },
            text = { Text("You can restore it from Archive later.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        archiveTarget = null
                        runAction {
                            if (kind == "category") client.archiveCategory(id)
                            else client.archiveGroup(id)
                        }
                    }
                ) {
                    Text("Archive")
                }
            },
            dismissButton = { TextButton(onClick = { archiveTarget = null }) { Text("Cancel") } },
        )
    }
    trashTarget?.let { (kind, id) ->
        AlertDialog(
            onDismissRequest = { trashTarget = null },
            title = { Text("Move to trash?") },
            text = {
                Text("Items in Trash are deleted after 30 days. You can restore them before that.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        trashTarget = null
                        runAction {
                            if (kind == "category") client.trashCategory(id)
                            else client.trashGroup(id)
                        }
                    }
                ) {
                    Text("Move to trash")
                }
            },
            dismissButton = { TextButton(onClick = { trashTarget = null }) { Text("Cancel") } },
        )
    }
    deleteTarget?.let { (kind, id) ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete permanently?") },
            text = { Text("This deletes the item and all its contents.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTarget = null
                        runAction {
                            if (kind == "category") client.deleteCategory(id)
                            else client.deleteGroup(id)
                        }
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
        )
    }
    if (goToDateOpen) {
        DatePickerDialog(
            onDismissRequest = { goToDateOpen = false },
            confirmButton = {
                TextButton(
                    enabled = datePickerState.selectedDateMillis != null,
                    onClick = {
                        val millis = datePickerState.selectedDateMillis
                        if (millis != null) {
                            val targetKey = dateKey(millis)
                            val index =
                                itemRows.indexOfFirst { row ->
                                    row is ItemListRow.Header && row.dateKey == targetKey
                                }
                            if (index >= 0) {
                                scope.launch { itemListState.animateScrollToItem(index) }
                            }
                        }
                        goToDateOpen = false
                    },
                ) {
                    Text("OK")
                }
            },
            dismissButton = { TextButton(onClick = { goToDateOpen = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun EmptyHome() {
    Box(
        modifier = Modifier.fillMaxSize().padding(AppDimens.EmptyStateOuterPadding.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "No notes yet.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(AppDimens.EmptyStateInnerPadding.dp),
        )
    }
}

@Composable
private fun DateHeader(title: String) {
    Box(
        modifier =
            Modifier.fillMaxWidth().padding(vertical = AppDimens.DateHeaderVerticalMargin.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier.background(
                        MaterialTheme.colorScheme.surface,
                        RoundedCornerShape(AppDimens.DateHeaderRadius.dp),
                    )
                    .padding(AppDimens.DateHeaderPadding.dp)
        ) {
            Text(
                title,
                modifier = Modifier.alpha(AppDimens.DateHeaderAlpha),
                fontSize = AppDimens.DateHeaderFontSize.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun Dot(color: Color) {
    Box(modifier = Modifier.size(AppDimens.GroupDotSize.dp).background(color, CircleShape))
}

@Composable
private fun CategoryGroupRow(
    title: String,
    color: String,
    subtitle: String,
    isGroup: Boolean,
    showChevron: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(
                    start = AppDimens.ListTileContentStartPadding.dp,
                    end = AppDimens.ListTileContentEndPadding.dp,
                    top = AppDimens.ListTileMinVerticalPadding.dp,
                    bottom = AppDimens.ListTileMinVerticalPadding.dp,
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tinted = colorOf(color).copy(alpha = AppDimens.AvatarColorAlpha)
        if (isGroup) {
            Box(modifier = Modifier.padding(AppDimens.GroupDotPadding.dp)) {
                Box(
                    modifier =
                        Modifier.size(AppDimens.GroupDotSize.dp).background(tinted, CircleShape)
                )
            }
        } else {
            Box(modifier = Modifier.padding(AppDimens.CategoryIconPadding.dp)) {
                Icon(Icons.Filled.Workspaces, contentDescription = null, tint = tinted)
            }
        }
        Spacer(modifier = Modifier.width(AppDimens.ListTileHorizontalTitleGap.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title.ifBlank { "Untitled" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.SemiBold,
                fontSize = AppDimens.RowTitleFontSize.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontSize = AppDimens.RowSubtitleFontSize.sp,
                color = AppColors.SubtitleGrey,
            )
        }
        if (!isGroup && showChevron) {
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

@Composable
private fun ItemCollection(
    items: List<NoteItem>,
    settings: AppSettings,
    onClick: (NoteItem) -> Unit,
    onLongClick: (NoteItem) -> Unit,
) {
    if (items.isEmpty()) {
        EmptyHome()
        return
    }
    val rows: List<Any> =
        sectionItems(items).flatMap { section -> listOf(section.title) + section.items }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            count = rows.size,
            key = { index ->
                when (val row = rows[index]) {
                    is String -> "date-$row"
                    else -> (row as NoteItem).id
                }
            },
        ) { index ->
            when (val row = rows[index]) {
                is String -> DateHeader(row)
                else -> {
                    val item = row as NoteItem
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box(
                            modifier =
                                Modifier.padding(
                                        horizontal = AppDimens.NoteBubbleMarginHorizontal.dp,
                                        vertical = AppDimens.NoteBubbleMarginVertical.dp,
                                    )
                                    .background(
                                        MaterialTheme.colorScheme.surfaceContainerLow,
                                        RoundedCornerShape(AppDimens.NoteBubbleRadius.dp),
                                    )
                                    .clickable { onClick(item) }
                                    .padding(AppDimens.NoteBubblePadding.dp)
                        ) {
                            Text(
                                item.text.ifBlank { typeLabel(item.type) },
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeEntryRow(
    entry: HomeEntryUi,
    summary: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    CategoryGroupRow(
        title = entry.title,
        color = entry.color,
        subtitle = summary,
        isGroup = entry.kind == "group",
        showChevron = entry.kind == "category",
        onClick = onClick,
        onLongClick = onLongClick,
    )
}

@Composable
private fun GroupRow(
    group: Group,
    summary: String,
    reorder: Boolean,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    if (reorder) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                CategoryGroupRow(
                    title = group.title,
                    color = group.color,
                    subtitle = summary,
                    isGroup = true,
                    showChevron = false,
                    onClick = onClick,
                    onLongClick = onLongClick,
                )
            }
            if (onUp != null) TextButton(onClick = onUp) { Text("Up") }
            if (onDown != null) TextButton(onClick = onDown) { Text("Down") }
        }
    } else {
        CategoryGroupRow(
            title = group.title,
            color = group.color,
            subtitle = summary,
            isGroup = true,
            showChevron = false,
            onClick = onClick,
            onLongClick = onLongClick,
        )
    }
}

@Composable
private fun ReorderRow(
    title: String,
    color: String,
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        CategoryGroupRow(
            title = title,
            color = color,
            subtitle = "",
            isGroup = true,
            showChevron = false,
            onClick = {},
            onLongClick = {},
        )
        if (canUp) TextButton(onClick = onUp) { Text("Up") }
        if (canDown) TextButton(onClick = onDown) { Text("Down") }
    }
}

@Composable
private fun TrashRow(label: String, color: String?, selected: Boolean, onToggle: () -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(
                    if (selected) MaterialTheme.colorScheme.inversePrimary else Color.Transparent
                )
                .combinedClickable(onClick = onToggle, onLongClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        color?.let { Dot(colorOf(it)) }
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SelectionBar(
    items: List<NoteItem>,
    onClear: () -> Unit,
    onReply: (NoteItem) -> Unit,
    onCopy: () -> Unit,
    onToggleTaskType: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onToggleStar: () -> Unit,
    onTogglePin: () -> Unit,
    onArchive: () -> Unit,
    onTrash: () -> Unit,
) {
    val textOrTask =
        items.isNotEmpty() &&
            items.all {
                it.type == ITEM_TEXT || it.type == ITEM_TASK || it.type == ITEM_COMPLETED_TASK
            }
    val allTasks =
        items.isNotEmpty() && items.all { it.type == ITEM_TASK || it.type == ITEM_COMPLETED_TASK }
    val allStarred = items.isNotEmpty() && items.all { it.starred }
    val allPinned = items.isNotEmpty() && items.all { it.pinned }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 8.dp)
                .heightIn(min = 55.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClear) {
            Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        if (items.size == 1) {
            IconButton(onClick = { onReply(items.first()) }) {
                Icon(
                    Icons.AutoMirrored.Filled.Reply,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (textOrTask) {
            IconButton(onClick = onCopy) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onToggleTaskType) {
                Icon(
                    if (allTasks) Icons.Filled.TextFields else Icons.Filled.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        IconButton(onClick = onShare) {
            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        if (textOrTask && items.size == 1) {
            IconButton(onClick = onEdit) {
                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        IconButton(onClick = onToggleStar) {
            Icon(
                if (allStarred) Icons.Filled.StarBorder else Icons.Filled.Star,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
        IconButton(onClick = onArchive) {
            Icon(Icons.Filled.Archive, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onTrash) {
            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onTogglePin) {
            Icon(
                Icons.Filled.PushPin,
                contentDescription = null,
                tint =
                    if (allPinned) MaterialTheme.colorScheme.inversePrimary
                    else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun AttachRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp)
                .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier.size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun BottomInputBar(
    draft: String,
    taskMode: Boolean,
    replyingTo: NoteItem?,
    focusRequester: FocusRequester,
    onDraftChange: (String) -> Unit,
    onCancelReply: () -> Unit,
    onAttach: () -> Unit,
    onMic: () -> Unit,
    onSend: () -> Unit,
) {
    val isTyping = draft.trim().isNotEmpty()
    Column(modifier = Modifier.fillMaxWidth()) {
        replyingTo?.let { reply ->
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, top = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier.width(3.dp)
                            .height(16.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.primary)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    replyPreview(reply).ifBlank { "..." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onCancelReply, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Cancel reply",
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(8.dp)
                    .heightIn(min = AppDimens.BottomInputMinHeight.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Row(
                modifier =
                    Modifier.weight(1f)
                        .border(
                            width = AppDimens.BottomInputBorderWidth.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(AppDimens.BottomInputRadius.dp),
                        )
                        .clip(RoundedCornerShape(AppDimens.BottomInputRadius.dp))
                        .padding(
                            start = AppDimens.BottomInputPaddingHorizontal.dp,
                            end = AppDimens.BottomActionOuterPadding.dp,
                            top = AppDimens.BottomInputPaddingVertical.dp,
                            bottom = AppDimens.BottomInputPaddingVertical.dp,
                        ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (draft.isEmpty()) {
                        Text(
                            if (taskMode) "Add task" else "Add note",
                            color = MaterialTheme.colorScheme.outlineVariant,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = onDraftChange,
                        maxLines = 10,
                        textStyle =
                            MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { if (isTyping) onSend() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    )
                }
                if (!isTyping) {
                    IconButton(
                        onClick = onAttach,
                        modifier =
                            Modifier.size(
                                (AppDimens.BottomActionButtonSize -
                                        AppDimens.BottomInputPaddingVertical)
                                    .dp
                            ),
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = "Attach",
                            tint = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier =
                    Modifier.padding(4.dp)
                        .size(AppDimens.BottomActionButtonSize.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable { if (isTyping) onSend() else onMic() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    when {
                        isTyping && taskMode -> Icons.Filled.Check
                        isTyping -> Icons.AutoMirrored.Filled.Send
                        else -> Icons.Filled.Mic
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteCard(
    item: NoteItem,
    showTime: Boolean,
    timeFormat: String,
    selected: Boolean,
    noteBorder: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleCompleted: (Boolean) -> Unit,
    onPush: () -> Unit,
    onReply: () -> Unit,
    onJumpToReply: (String) -> Unit,
) {
    val completed = item.type == ITEM_COMPLETED_TASK
    val task = item.type == ITEM_TASK || item.type == ITEM_COMPLETED_TASK
    val media = mediaInfo(item.data)
    val contact = contactInfo(item.data)
    val needsDownload =
        remember(item.state, item.data) { item.state == 50 || mediaFileMissing(item) }
    val reply = remember(item.data) { replyInfo(item.data) }
    val thumbnail =
        remember(item.thumbnail, media?.path) {
            decodeThumbnail(item.thumbnail) ?: decodeImageFile(media?.path)
        }
    val audioSamples =
        rememberAudioSamples(if (item.type == ITEM_AUDIO && item.state != 50) media?.path else null)
    val density = LocalDensity.current
    val maxSwipePx = with(density) { 64.dp.toPx() }
    val triggerSwipePx = with(density) { 44.dp.toPx() }
    val swipeOffset = remember(item.id) { Animatable(0f) }
    val swipeScope = rememberCoroutineScope()
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .background(
                    if (selected) MaterialTheme.colorScheme.inversePrimary else Color.Transparent
                )
                .pointerInput(item.id) {
                    var triggered = false
                    detectHorizontalDragGestures(
                        onDragStart = { triggered = false },
                        onDragEnd = {
                            if (triggered) onReply()
                            swipeScope.launch { swipeOffset.animateTo(0f) }
                        },
                        onDragCancel = { swipeScope.launch { swipeOffset.animateTo(0f) } },
                        onHorizontalDrag = { _, dragAmount ->
                            val next = (swipeOffset.value + dragAmount).coerceIn(0f, maxSwipePx)
                            if (next >= triggerSwipePx) triggered = true
                            swipeScope.launch { swipeOffset.snapTo(next) }
                        },
                    )
                }
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.CenterEnd,
    ) {
        if (swipeOffset.value > 4f) {
            Icon(
                Icons.AutoMirrored.Filled.Reply,
                contentDescription = null,
                tint =
                    MaterialTheme.colorScheme.primary.copy(
                        alpha = (swipeOffset.value / triggerSwipePx).coerceIn(0f, 1f)
                    ),
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp).size(20.dp),
            )
        }
        Box(
            modifier =
                Modifier.offset { IntOffset(swipeOffset.value.roundToInt(), 0) }
                    .padding(
                        horizontal = AppDimens.NoteBubbleMarginHorizontal.dp,
                        vertical = AppDimens.NoteBubbleMarginVertical.dp,
                    )
                    .background(
                        if (noteBorder) MaterialTheme.colorScheme.surfaceContainerLow
                        else Color.Transparent,
                        RoundedCornerShape(AppDimens.NoteBubbleRadius.dp),
                    )
                    .padding(AppDimens.NoteBubblePadding.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(AppDimens.NoteTextStartGap.dp),
            ) {
                if ((item.type == ITEM_IMAGE || item.type == ITEM_CONTACT) && thumbnail != null) {
                    Image(
                        bitmap = thumbnail,
                        contentDescription = media?.title ?: item.text,
                        modifier = Modifier.size(56.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                }
                if (item.type == ITEM_VIDEO && thumbnail != null) {
                    Box(contentAlignment = Alignment.Center) {
                        Image(
                            bitmap = thumbnail,
                            contentDescription = "Video",
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)),
                            contentScale = ContentScale.Crop,
                        )
                        Text("\u25B6", color = Color.White, fontSize = 18.sp)
                    }
                }
                Column(
                    modifier =
                        Modifier.weight(1f, fill = false)
                            .padding(start = AppDimens.NoteTextStartGap.dp)
                ) {
                    if (reply != null) {
                        Row(
                            modifier =
                                Modifier.padding(bottom = 4.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                                            alpha = 0.75f
                                        )
                                    )
                                    .clickable { onJumpToReply(reply.id) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier =
                                    Modifier.width(3.dp)
                                        .height(16.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                reply.text.ifBlank { "..." },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (needsDownload) {
                        Text(
                            "Download",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    when (item.type) {
                        ITEM_IMAGE -> {
                            if (thumbnail == null) {
                                Text(
                                    "File is not available yet",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }
                        ITEM_VIDEO -> {
                            Text("Video", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                readableFileSize(media?.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            media?.duration?.let { duration ->
                                Text(
                                    duration,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        ITEM_AUDIO -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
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
                                        Icons.Filled.PlayArrow,
                                        contentDescription = "Audio",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                WaveBars(
                                    samples = audioSamples ?: FloatArray(0),
                                    height = 28.dp,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    media?.duration ?: readableFileSize(media?.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        ITEM_DOCUMENT -> {
                            Text(
                                media?.title ?: media?.name ?: item.text,
                                style = MaterialTheme.typography.bodyLarge,
                                textDecoration = if (completed) TextDecoration.LineThrough else null,
                            )
                            Text(
                                readableFileSize(media?.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ITEM_LOCATION ->
                            Text("Location", style = MaterialTheme.typography.bodyLarge)
                        ITEM_CONTACT -> {
                            Text(
                                contact?.name?.ifBlank { item.text } ?: item.text,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            contact?.phones?.forEach { phone ->
                                Text(
                                    phone,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            contact?.emails?.forEach { email ->
                                Text(
                                    email,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            contact?.addresses?.forEach { address ->
                                Text(
                                    address,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        else ->
                            Text(
                                item.text.ifBlank { "Empty note" },
                                style = MaterialTheme.typography.bodyLarge,
                                textDecoration = if (completed) TextDecoration.LineThrough else null,
                            )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.alpha(AppDimens.NoteMetaAlpha),
                ) {
                    if (item.pinned) {
                        Icon(
                            Icons.Filled.PushPin,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.inversePrimary,
                            modifier = Modifier.size(AppDimens.NoteMetaIconSize.dp),
                        )
                        Spacer(modifier = Modifier.width(AppDimens.NoteMetaIconGap.dp))
                    }
                    if (item.starred) {
                        Icon(
                            Icons.Filled.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.inversePrimary,
                            modifier = Modifier.size(AppDimens.NoteMetaIconSize.dp),
                        )
                        Spacer(modifier = Modifier.width(AppDimens.NoteMetaIconGap.dp))
                    }
                    when (item.state) {
                        10 -> {
                            Icon(
                                Icons.Filled.CloudUpload,
                                contentDescription = "Uploading",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier =
                                    Modifier.size(AppDimens.NoteMetaIconSize.dp).clickable {
                                        onPush()
                                    },
                            )
                            Spacer(modifier = Modifier.width(AppDimens.NoteMetaTimeGap.dp))
                        }
                        30 -> {
                            CircularProgressIndicator(
                                strokeWidth = 1.5.dp,
                                modifier = Modifier.size(AppDimens.NoteMetaIconSize.dp),
                            )
                            Spacer(modifier = Modifier.width(AppDimens.NoteMetaTimeGap.dp))
                        }
                        20,
                        40,
                        50 -> {
                            Icon(
                                Icons.Filled.DoneAll,
                                contentDescription = "Synced",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(AppDimens.NoteMetaIconSize.dp),
                            )
                            Spacer(modifier = Modifier.width(AppDimens.NoteMetaTimeGap.dp))
                        }
                    }
                    if (showTime && item.at > 0) {
                        Text(
                            formatTime(item.at, timeFormat),
                            fontSize = AppDimens.NoteMetaTimeFontSize.sp,
                        )
                    }
                }
                if (task) {
                    val boxSize =
                        with(density) { MaterialTheme.typography.bodyLarge.fontSize.toDp() }
                    Checkbox(
                        checked = completed,
                        onCheckedChange = onToggleCompleted,
                        modifier =
                            Modifier.align(Alignment.CenterVertically)
                                .padding(start = AppDimens.NoteMetaTimeGap.dp)
                                .size(boxSize),
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberOnline(context: Context): Boolean {
    val manager = remember { context.getSystemService(ConnectivityManager::class.java) }
    var online by remember { mutableStateOf(manager.hasValidatedInternet()) }
    DisposableEffect(manager) {
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    online = manager.hasValidatedInternet()
                }

                override fun onLost(network: Network) {
                    online = manager.hasValidatedInternet()
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities,
                ) {
                    online = manager.hasValidatedInternet()
                }
            }
        runCatching { manager.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { manager.unregisterNetworkCallback(callback) } }
    }
    return online
}

private fun ConnectivityManager.hasValidatedInternet(): Boolean {
    val network = activeNetwork ?: return false
    val capabilities = getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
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
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(local, key = { _, item -> key(item) }) { index, item ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) { itemContent(item) }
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

private fun decodeThumbnail(encoded: String?): ImageBitmap? {
    if (encoded.isNullOrBlank()) return null
    return runCatching {
            val bytes = Base64.decode(encoded, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
        .getOrNull()
}

private fun decodeImageFile(path: String?): ImageBitmap? {
    if (path.isNullOrBlank()) return null
    return runCatching {
            val options = BitmapFactory.Options().apply { inSampleSize = 4 }
            BitmapFactory.decodeFile(path, options)?.asImageBitmap()
        }
        .getOrNull()
}

@Composable
private fun rememberAudioSamples(path: String?): FloatArray? {
    var samples by remember(path) { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(path) {
        samples =
            if (path == null) null
            else
                withContext(Dispatchers.IO) {
                    runCatching { WaveformSamples.fromWav(File(path).readBytes()) }.getOrNull()
                }
    }
    return samples
}

@Composable
private fun WaveBars(
    samples: FloatArray,
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    barCount: Int = 32,
) {
    val idleColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    Canvas(modifier = modifier.height(height)) {
        val count = barCount.coerceAtLeast(1)
        val slot = size.width / count
        val stroke = (slot * 0.6f).coerceAtLeast(1f)
        val first = (samples.size - count).coerceAtLeast(0)
        for (i in 0 until count) {
            val sampleIndex = first + i
            val value =
                if (sampleIndex >= 0 && sampleIndex < samples.size) {
                    samples[sampleIndex].coerceIn(0.05f, 1f)
                } else {
                    0.08f
                }
            val barHeight = (size.height * value).coerceAtLeast(3.dp.toPx())
            val x = slot * i + slot / 2f
            val top = (size.height - barHeight) / 2f
            drawLine(
                color = idleColor,
                start = Offset(x, top),
                end = Offset(x, top + barHeight),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

private object WaveformSamples {
    private const val RIFF_HEADER_BYTES = 12
    private const val FMT_CHUNK_BYTES = 16
    private const val DEFAULT_BUCKETS = 96

    fun fromWav(bytes: ByteArray?, buckets: Int = DEFAULT_BUCKETS): FloatArray? {
        if (bytes == null || bytes.size < RIFF_HEADER_BYTES + 8) return null
        if (ascii(bytes, 0) != "RIFF" || ascii(bytes, 8) != "WAVE") return null
        var offset = RIFF_HEADER_BYTES
        var channels = 1
        var bitsPerSample = 16
        var dataStart = -1
        var dataSize = 0
        while (offset + 8 <= bytes.size) {
            val id = ascii(bytes, offset)
            val size = readInt(bytes, offset + 4)
            val body = offset + 8
            if (size < 0) return null
            when (id) {
                "fmt " -> {
                    if (size < FMT_CHUNK_BYTES || body + FMT_CHUNK_BYTES > bytes.size) return null
                    if (readShort(bytes, body) != 1) return null
                    channels = readShort(bytes, body + 2)
                    bitsPerSample = readShort(bytes, body + 14)
                }
                "data" -> {
                    dataStart = body
                    dataSize = min(size, bytes.size - body)
                }
            }
            if (dataStart >= 0) break
            offset = body + size + (size and 1)
        }
        if (dataStart < 0 || bitsPerSample != 16 || channels < 1) return null
        val frameBytes = channels * 2
        if (dataSize < frameBytes) return null
        val frames = dataSize / frameBytes
        val count = min(buckets.coerceAtLeast(1), frames)
        val peaks = FloatArray(count)
        var maxPeak = 0f
        for (i in 0 until count) {
            val start = (i.toLong() * frames / count).toInt()
            val end =
                (((i + 1L) * frames / count).toInt()).coerceAtLeast(start + 1).coerceAtMost(frames)
            var bucketPeak = 0f
            for (frame in start until end) {
                for (channel in 0 until channels) {
                    val at = dataStart + frame * frameBytes + channel * 2
                    if (at + 1 >= bytes.size) break
                    val raw = readShort(bytes, at)
                    val sample = (if (raw >= 32_768) raw - 65_536 else raw) / 32_768f
                    val value = sample.absoluteValue
                    if (value > bucketPeak) bucketPeak = value
                }
            }
            peaks[i] = bucketPeak
            if (bucketPeak > maxPeak) maxPeak = bucketPeak
        }
        if (maxPeak <= 0f) return peaks
        for (i in peaks.indices) peaks[i] = peaks[i] / maxPeak
        return peaks
    }

    private fun ascii(bytes: ByteArray, at: Int): String = String(bytes, at, 4, Charsets.US_ASCII)

    private fun readInt(bytes: ByteArray, at: Int): Int =
        (bytes[at].toInt() and 0xFF) or
            ((bytes[at + 1].toInt() and 0xFF) shl 8) or
            ((bytes[at + 2].toInt() and 0xFF) shl 16) or
            ((bytes[at + 3].toInt() and 0xFF) shl 24)

    private fun readShort(bytes: ByteArray, at: Int): Int =
        (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)
}
