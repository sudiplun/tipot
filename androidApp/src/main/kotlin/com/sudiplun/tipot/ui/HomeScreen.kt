package com.sudiplun.tipot.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.sudiplun.tipot.core.Category
import com.sudiplun.tipot.core.CoreClient
import com.sudiplun.tipot.core.Group
import com.sudiplun.tipot.core.NoteItem
import com.sudiplun.tipot.core.PlanStatus
import com.sudiplun.tipot.core.SyncStatus
import com.sudiplun.tipot.core.TrashData
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    client: CoreClient,
    settings: AppSettings,
    onOpenSettings: () -> Unit,
    onOpenAccount: () -> Unit,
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
    var dndCategoryId by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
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
    var creatingCategory by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var creatingGroup by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<Group?>(null) }
    var editingItem by remember { mutableStateOf<NoteItem?>(null) }
    var viewingItem by remember { mutableStateOf<NoteItem?>(null) }
    var editingLocationItem by remember { mutableStateOf<NoteItem?>(null) }
    var editingContactItem by remember { mutableStateOf<NoteItem?>(null) }
    var archiveTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var deleteTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var entryOptions by remember { mutableStateOf<HomeEntryUi?>(null) }
    var goToDateOpen by remember { mutableStateOf(false) }
    var autoOpened by remember { mutableStateOf(false) }

    val showDateTime = selectedGroup?.let { groupShowDateTime(it.data) } ?: true
    val noteBorder = selectedGroup?.let { groupNoteBorder(it.data) } ?: true
    val taskMode = selectedGroup?.let { groupTaskMode(it.data) } ?: false

    suspend fun reload() {
        status = runCatching { client.syncStatus() }.getOrNull()
        plan = runCatching { client.plan() }.getOrNull()
        if (dndCategoryId.isEmpty()) {
            dndCategoryId = runCatching { client.dndCategoryId() }.getOrDefault("")
        }
        when (collection) {
            "recent" -> recent = client.recent()
            "starred" -> starred = client.starred()
            "trash" -> trashData = client.trash()
            "dnd" -> dndGroups = client.groups("")
            "search" -> {}
            else ->
                when (level) {
                    "categories" -> {
                        categories = client.categories()
                        dndGroups = client.groups("")
                    }
                    "groups" -> {
                        selectedCategory?.let { category -> groups = client.groups(category.id) }
                    }
                    "items" -> {
                        selectedGroup?.let { group -> items = client.items(group.id) }
                    }
                }
        }
    }

    suspend fun reloadActiveGroups() {
        val all = mutableListOf<Group>()
        val cats = runCatching { client.categories() }.getOrDefault(emptyList())
        cats.forEach { category ->
            all += runCatching { client.groups(category.id) }.getOrDefault(emptyList())
        }
        all += runCatching { client.groups("") }.getOrDefault(emptyList())
        activeGroups = all
    }

    fun runAction(done: (() -> Unit)? = null, action: suspend () -> Unit) {
        scope.launch {
            busy = true
            message = null
            runCatching {
                    action()
                    reload()
                }
                .onSuccess { done?.invoke() }
                .onFailure { message = it.message ?: "request failed" }
            busy = false
        }
    }

    LaunchedEffect(level, collection, selectedCategory?.id, selectedGroup?.id) {
        busy = true
        message = null
        runCatching { reload() }.onFailure { message = it.message ?: "cannot load notes" }
        busy = false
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
                .onFailure { message = it.message }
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
            .onFailure { message = it.message ?: "search failed" }
        searching = false
    }

    LaunchedEffect(collection) {
        selectedIds = emptySet()
        if (collection != "search") query = ""
    }

    LaunchedEffect(trashTab) { selectedIds = emptySet() }

    fun toggleSelection(item: NoteItem) {
        selectedIds = if (item.id in selectedIds) selectedIds - item.id else selectedIds + item.id
    }

    fun openMedia(item: NoteItem) {
        val info = mediaInfo(item.data)
        val path = info?.path
        if (item.state == 50) {
            if (path == null || info?.name == null) {
                message = "File is not available yet"
                return
            }
            runAction(
                action = {
                    val ok = client.mediaDownload(item.id, info.name, path)
                    if (!ok) throw IllegalStateException("File is not available yet")
                },
                done = { viewingItem = item.copy(state = 40) },
            )
            return
        }
        if (path == null) {
            message = "File is not available yet"
            return
        }
        when (item.type) {
            ITEM_DOCUMENT -> openDocument(context, path, info?.mime)
            else -> viewingItem = item
        }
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
                .onFailure { message = it.message ?: "upload failed" }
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
                .onFailure { message = it.message ?: "upload failed" }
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
                .onFailure { message = it.message ?: "request failed" }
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
                    collection = null
                    level = "items"
                    reload()
                }
                .onFailure { message = it.message ?: "request failed" }
            busy = false
        }
    }

    fun deleteTrashSelection(permanent: Boolean) {
        if (selectedIds.isEmpty()) return
        val ids = selectedIds.toList()
        val tab = trashTab
        scope.launch {
            busy = true
            message = null
            runCatching {
                    ids.forEach { id ->
                        if (permanent) {
                            when (tab) {
                                "groups" -> client.deleteGroup(id)
                                "categories" -> client.deleteCategory(id)
                                else -> client.deleteItem(id)
                            }
                        } else {
                            when (tab) {
                                "groups" -> client.restoreGroup(id)
                                "categories" -> client.restoreCategory(id)
                                else -> client.restoreItem(id)
                            }
                        }
                    }
                    selectedIds = emptySet()
                    reload()
                }
                .onFailure { message = it.message ?: "request failed" }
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

    val title =
        when {
            reorderMode -> "Reordering"
            collection == "recent" -> "Recent notes"
            collection == "search" -> "Search"
            collection == "starred" -> "Starred notes"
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
            sectionItems(items).flatMap { (date, list) ->
                listOf(ItemListRow.Header(date, "")) + list.map { ItemListRow.Entry(it) }
            }
        } else {
            items.map { ItemListRow.Entry(it) }
        }
    val itemListState = rememberLazyListState()
    val datePickerState = rememberDatePickerState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (reorderMode) {
                        TextButton(onClick = { reorderMode = false }) { Text("Done") }
                    } else if (collection != null) {
                        TextButton(
                            onClick = {
                                collection = null
                                selectedIds = emptySet()
                            }
                        ) {
                            Text("Back")
                        }
                    } else if (level != "categories") {
                        TextButton(
                            onClick = {
                                when (level) {
                                    "items" -> {
                                        selectedGroup = null
                                        level = "groups"
                                    }
                                    "groups" -> {
                                        selectedCategory = null
                                        level = "categories"
                                    }
                                }
                            }
                        ) {
                            Text("Back")
                        }
                    }
                },
                actions = {
                    if (status?.offline == true) {
                        Text("Offline", color = MaterialTheme.colorScheme.error)
                    }
                    if (collection == "trash" && selectedIds.isNotEmpty()) {
                        TextButton(onClick = { deleteTrashSelection(false) }, enabled = !busy) {
                            Text("Restore")
                        }
                        TextButton(onClick = { deleteTrashSelection(true) }, enabled = !busy) {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    if (collection == null && level == "groups") {
                        TextButton(
                            onClick = {
                                val category = selectedCategory ?: return@TextButton
                                editingCategory = category
                            }
                        ) {
                            Text("Edit")
                        }
                    }
                    if (collection != "search") {
                        TextButton(onClick = { collection = "search" }) { Text("Search") }
                    }
                    if (collection == null && level == "items") {
                        TextButton(
                            onClick = {
                                updateGroupData { group ->
                                    groupDataWith(group.data, null, null, !taskMode)
                                }
                            }
                        ) {
                            Text(if (taskMode) "Tasks" else "Notes")
                        }
                    }
                    Box {
                        TextButton(onClick = { menuOpen = true }) { Text("More") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (collection == null && level != "items") {
                                DropdownMenuItem(
                                    text = { Text("Reorder") },
                                    onClick = {
                                        reorderMode = true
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
                                    onClick = {
                                        updateGroupData { group ->
                                            groupDataWith(group.data, !showDateTime, null)
                                        }
                                        menuOpen = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Checklist mode") },
                                    onClick = {
                                        updateGroupData { group ->
                                            groupDataWith(group.data, null, null, !taskMode)
                                        }
                                        menuOpen = false
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Go to date") },
                                    onClick = {
                                        goToDateOpen = true
                                        menuOpen = false
                                    },
                                )
                            }
                            if (collection != null && collection != "trash") {
                                DropdownMenuItem(
                                    text = { Text("Go to date") },
                                    onClick = {
                                        goToDateOpen = true
                                        menuOpen = false
                                    },
                                )
                            }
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
                                text = { Text("Trash") },
                                onClick = {
                                    collection = "trash"
                                    level = "categories"
                                    menuOpen = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("DND") },
                                onClick = {
                                    collection = "dnd"
                                    level = "categories"
                                    menuOpen = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Sync") },
                                onClick = {
                                    menuOpen = false
                                    runAction { client.triggerSync() }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Settings") },
                                onClick = {
                                    menuOpen = false
                                    onOpenSettings()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Account") },
                                onClick = {
                                    menuOpen = false
                                    onOpenAccount()
                                },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!reorderMode && collection == null && level != "items") {
                ExtendedFloatingActionButton(
                    onClick = {
                        when (level) {
                            "categories" -> creatingCategory = true
                            "groups" -> creatingGroup = true
                        }
                    }
                ) {
                    Text("New")
                }
            } else if (collection == "dnd") {
                ExtendedFloatingActionButton(onClick = { creatingGroup = true }) { Text("New") }
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.padding(8.dp).size(24.dp))
            }
            message?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
            when (collection) {
                "recent" ->
                    ItemCollection(client, recent, settings, emptySet(), { editOrOpen(it) }, {})
                "starred" ->
                    ItemCollection(client, starred, settings, emptySet(), { editOrOpen(it) }, {})
                "search" ->
                    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text("Search notes") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (searching) {
                            CircularProgressIndicator(modifier = Modifier.padding(8.dp).size(24.dp))
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(
                            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        ) {
                            if (query.trim().length >= 2 && searchResults.isEmpty() && !searching) {
                                Text("No results.", style = MaterialTheme.typography.bodyMedium)
                            }
                            searchResults.forEach { item ->
                                NoteCard(
                                    item = item,
                                    showTime = false,
                                    timeFormat = settings.timeFormat,
                                    selected = false,
                                    noteBorder = true,
                                    onClick = { editOrOpen(item) },
                                    onLongClick = {},
                                    onToggleComplete = {
                                        runAction { client.completeItem(item.id, it) }
                                    },
                                )
                            }
                        }
                    }
                "trash" ->
                    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                        Row {
                            TextButton(onClick = { trashTab = "notes" }) {
                                Text(
                                    "Notes",
                                    fontWeight =
                                        if (trashTab == "notes") FontWeight.Bold
                                        else FontWeight.Normal,
                                )
                            }
                            TextButton(onClick = { trashTab = "groups" }) {
                                Text(
                                    "Groups",
                                    fontWeight =
                                        if (trashTab == "groups") FontWeight.Bold
                                        else FontWeight.Normal,
                                )
                            }
                            TextButton(onClick = { trashTab = "categories" }) {
                                Text(
                                    "Categories",
                                    fontWeight =
                                        if (trashTab == "categories") FontWeight.Bold
                                        else FontWeight.Normal,
                                )
                            }
                        }
                        val trash = trashData
                        if (trash == null) {
                            Text("Loading...", modifier = Modifier.padding(16.dp))
                        } else {
                            Column(
                                modifier =
                                    Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            ) {
                                when (trashTab) {
                                    "groups" ->
                                        trash.groups.forEach { group ->
                                            TrashRow(
                                                label = group.title.ifBlank { "Untitled group" },
                                                checked = group.id in selectedIds,
                                                onToggle = {
                                                    selectedIds =
                                                        if (group.id in selectedIds)
                                                            selectedIds - group.id
                                                        else selectedIds + group.id
                                                },
                                            )
                                        }
                                    "categories" ->
                                        trash.categories.forEach { category ->
                                            TrashRow(
                                                label = category.title.ifBlank { "Category" },
                                                checked = category.id in selectedIds,
                                                onToggle = {
                                                    selectedIds =
                                                        if (category.id in selectedIds)
                                                            selectedIds - category.id
                                                        else selectedIds + category.id
                                                },
                                            )
                                        }
                                    else ->
                                        trash.items.forEach { item ->
                                            TrashRow(
                                                label = item.text.ifBlank { typeLabel(item.type) },
                                                checked = item.id in selectedIds,
                                                onToggle = {
                                                    selectedIds =
                                                        if (item.id in selectedIds)
                                                            selectedIds - item.id
                                                        else selectedIds + item.id
                                                },
                                            )
                                        }
                                }
                                if (
                                    (trashTab == "notes" && trash.items.isEmpty()) ||
                                        (trashTab == "groups" && trash.groups.isEmpty()) ||
                                        (trashTab == "categories" && trash.categories.isEmpty())
                                ) {
                                    Text("Trash is empty.", modifier = Modifier.padding(16.dp))
                                }
                            }
                        }
                    }
                "dnd" ->
                    Column(
                        modifier =
                            Modifier.fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                    ) {
                        if (dndGroups.isEmpty()) {
                            Text("No groups in DND yet.", modifier = Modifier.padding(8.dp))
                        }
                        dndGroups.forEachIndexed { index, group ->
                            GroupRow(
                                group = group,
                                reorder = false,
                                onUp = null,
                                onDown = null,
                                onClick = {
                                    selectedCategory =
                                        Category(dndCategoryId, "DND", "#000000", 0, false)
                                    selectedGroup = group
                                    collection = null
                                    level = "items"
                                },
                                onLongClick = { editingGroup = group },
                            )
                        }
                    }
                else ->
                    when (level) {
                        "categories" ->
                            Column(
                                modifier =
                                    Modifier.fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(12.dp)
                            ) {
                                if (homeEntries.isEmpty()) {
                                    Text(
                                        "No categories yet. Tap New to create one.",
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                                if (reorderMode) {
                                    categories.forEachIndexed { index, category ->
                                        ReorderRow(
                                            title = category.title.ifBlank { "Category" },
                                            color = category.color,
                                            canUp = index > 0,
                                            canDown = index < categories.lastIndex,
                                            onUp = {
                                                val list = categories.toMutableList()
                                                val swap = list[index - 1]
                                                list[index - 1] = list[index]
                                                list[index] = swap
                                                categories = list
                                                runAction {
                                                    client.reorder("category", list.map { it.id })
                                                }
                                            },
                                            onDown = {
                                                val list = categories.toMutableList()
                                                val swap = list[index + 1]
                                                list[index + 1] = list[index]
                                                list[index] = swap
                                                categories = list
                                                runAction {
                                                    client.reorder("category", list.map { it.id })
                                                }
                                            },
                                        )
                                    }
                                } else {
                                    homeEntries.forEach { entry ->
                                        HomeEntryRow(
                                            entry = entry,
                                            onClick = {
                                                if (
                                                    entry.kind == "category" &&
                                                        entry.category != null
                                                ) {
                                                    selectedCategory = entry.category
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
                                                    level = "items"
                                                }
                                            },
                                            onLongClick = { entryOptions = entry },
                                        )
                                    }
                                }
                            }
                        "groups" ->
                            Column(
                                modifier =
                                    Modifier.fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(12.dp)
                            ) {
                                if (groups.isEmpty()) {
                                    Text(
                                        "No groups in this category yet.",
                                        modifier = Modifier.padding(8.dp),
                                    )
                                }
                                val ordered = if (reorderMode) groups else groups
                                ordered.forEachIndexed { index, group ->
                                    GroupRow(
                                        group = group,
                                        reorder = reorderMode,
                                        onUp =
                                            if (index > 0) {
                                                {
                                                    val list = groups.toMutableList()
                                                    val swap = list[index - 1]
                                                    list[index - 1] = list[index]
                                                    list[index] = swap
                                                    groups = list
                                                    runAction {
                                                        client.reorder("group", list.map { it.id })
                                                    }
                                                }
                                            } else null,
                                        onDown =
                                            if (index < groups.lastIndex) {
                                                {
                                                    val list = groups.toMutableList()
                                                    val swap = list[index + 1]
                                                    list[index + 1] = list[index]
                                                    list[index] = swap
                                                    groups = list
                                                    runAction {
                                                        client.reorder("group", list.map { it.id })
                                                    }
                                                }
                                            } else null,
                                        onClick = {
                                            if (!reorderMode) {
                                                selectedGroup = group
                                                level = "items"
                                            }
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
                        else -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                LazyColumn(
                                    state = itemListState,
                                    modifier =
                                        Modifier.weight(1f)
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp),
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
                                            is ItemListRow.Header ->
                                                Text(
                                                    text = row.title,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier =
                                                        Modifier.fillMaxWidth()
                                                            .padding(
                                                                vertical = 6.dp,
                                                                horizontal = 6.dp,
                                                            ),
                                                )
                                            is ItemListRow.Entry -> {
                                                val item = row.item
                                                NoteCard(
                                                    item = item,
                                                    showTime = showDateTime,
                                                    timeFormat = settings.timeFormat,
                                                    selected = item.id in selectedIds,
                                                    noteBorder = noteBorder,
                                                    onClick = { openOrEdit(item) },
                                                    onLongClick =
                                                        if (
                                                            item.type == ITEM_TEXT ||
                                                                item.type == ITEM_TASK ||
                                                                item.type == ITEM_COMPLETED_TASK
                                                        ) {
                                                            { toggleSelection(item) }
                                                        } else {
                                                            { toggleSelection(item) }
                                                        },
                                                    onToggleComplete = { checked ->
                                                        runAction {
                                                            client.completeItem(item.id, checked)
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    if (items.isEmpty() && !busy) {
                                        item {
                                            Text(
                                                "No notes in this group yet.",
                                                modifier = Modifier.padding(16.dp),
                                            )
                                        }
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
                                                    .joinToString("\n") { it.text }
                                            shareText(context, copy)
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
                                        onDelete = {
                                            val ids =
                                                items.filter { it.id in selectedIds }.map { it.id }
                                            selectedIds = emptySet()
                                            runAction { ids.forEach { client.archiveItem(it) } }
                                        },
                                        onEditGroup = {
                                            val item =
                                                items.filter { it.id in selectedIds }.singleOrNull()
                                            if (item != null) editingItem = item
                                        },
                                    )
                                } else {
                                    Column(modifier = Modifier.fillMaxWidth().padding(8.dp)) {
                                        replyingTo?.let { replyItem ->
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = "Reply: ${replyPreview(replyItem)}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                TextButton(onClick = { replyingTo = null }) {
                                                    Text("Cancel")
                                                }
                                            }
                                        }
                                        Row(verticalAlignment = Alignment.Bottom) {
                                            OutlinedTextField(
                                                value = draft,
                                                onValueChange = { draft = it },
                                                placeholder = {
                                                    Text(if (taskMode) "Add task" else "Add note")
                                                },
                                                modifier = Modifier.weight(1f),
                                                maxLines = 5,
                                            )
                                            TextButton(onClick = { attachmentsOpen = true }) {
                                                Text("+")
                                            }
                                            TextButton(onClick = { startRecording() }) {
                                                Text("Mic")
                                            }
                                            TextButton(
                                                onClick = {
                                                    val text = draft.trim()
                                                    if (text.isEmpty()) return@TextButton
                                                    val group = selectedGroup ?: return@TextButton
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
                                                },
                                                enabled = draft.isNotBlank(),
                                            ) {
                                                Text("Send")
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

    if (attachmentsOpen) {
        AlertDialog(
            onDismissRequest = { attachmentsOpen = false },
            title = { Text("Attach") },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            attachmentsOpen = false
                            imagePicker.launch(arrayOf("image/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Images")
                    }
                    TextButton(
                        onClick = {
                            attachmentsOpen = false
                            filePicker.launch(arrayOf("*/*"))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Files")
                    }
                    TextButton(
                        onClick = {
                            attachmentsOpen = false
                            startRecording()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Audio")
                    }
                    TextButton(
                        onClick = {
                            attachmentsOpen = false
                            locationCreateOpen = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Location")
                    }
                    TextButton(
                        onClick = {
                            attachmentsOpen = false
                            contactCreateOpen = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Contact")
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { attachmentsOpen = false }) { Text("Cancel") } },
        )
    }

    if (recordingOpen) {
        AudioRecorderDialog(
            onDismiss = { recordingOpen = false },
            onSaved = { path ->
                recordingOpen = false
                uploadAudio(path)
            },
        )
    }

    if (locationCreateOpen) {
        LocationPickerDialog(
            initial = null,
            onDismiss = { locationCreateOpen = false },
            onPick = { latitude, longitude ->
                locationCreateOpen = false
                val group = selectedGroup ?: return@LocationPickerDialog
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
        ContactEditorDialog(
            initial = null,
            onDismiss = { contactCreateOpen = false },
            onSave = { info ->
                contactCreateOpen = false
                val group = selectedGroup ?: return@ContactEditorDialog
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

    if (creatingCategory) {
        CategoryEditorDialog(
            category = null,
            onDismiss = { creatingCategory = false },
            onSave = { title, color ->
                runAction {
                    client.createCategory(title).also { client.updateCategory(it.id, title, color) }
                }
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
            onDelete = {
                runAction {
                    client.deleteCategory(category.id)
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
                if (collection == "dnd") "#00BCD4" else selectedCategory?.color ?: "#06b6d4",
            onDismiss = { creatingGroup = false },
            onSave = { title, color, categoryId, dateTime, border ->
                createGroupFromEditor(title, color, categoryId, dateTime, border)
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
            onDelete = { runAction { client.deleteItem(item.id) } },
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
        LocationPickerDialog(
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
        AlertDialog(
            onDismissRequest = { entryOptions = null },
            title = { Text(entry.title.ifBlank { "Untitled" }) },
            text = {
                Column {
                    if (entry.kind == "category" && entry.category != null) {
                        TextButton(
                            onClick = {
                                entryOptions = null
                                editingCategory = entry.category
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Edit")
                        }
                    } else if (entry.group != null) {
                        TextButton(
                            onClick = {
                                entryOptions = null
                                editingGroup = entry.group
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Edit")
                        }
                    }
                    TextButton(
                        onClick = {
                            entryOptions = null
                            archiveTarget = entry.kind to entry.id
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Archive")
                    }
                    TextButton(
                        onClick = {
                            entryOptions = null
                            deleteTarget = entry.kind to entry.id
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { entryOptions = null }) { Text("Cancel") } },
        )
    }
    archiveTarget?.let { (kind, id) ->
        AlertDialog(
            onDismissRequest = { archiveTarget = null },
            title = { Text("Move to trash?") },
            text = { Text("You can restore it from Trash later.") },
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
                    Text("Move to trash")
                }
            },
            dismissButton = { TextButton(onClick = { archiveTarget = null }) { Text("Cancel") } },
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
private fun ItemCollection(
    client: CoreClient,
    items: List<NoteItem>,
    settings: AppSettings,
    selectedIds: Set<String>,
    onClick: (NoteItem) -> Unit,
    onLongClick: (NoteItem) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        if (items.isEmpty()) {
            Text("No notes yet.", modifier = Modifier.padding(8.dp))
        }
        items.forEach { item ->
            NoteCard(
                item = item,
                showTime = false,
                timeFormat = settings.timeFormat,
                selected = item.id in selectedIds,
                noteBorder = true,
                onClick = { onClick(item) },
                onLongClick = { onLongClick(item) },
                onToggleComplete = {},
            )
        }
    }
}

@Composable
private fun HomeEntryRow(entry: HomeEntryUi, onClick: () -> Unit, onLongClick: () -> Unit) {
    Card(
        modifier =
            Modifier.fillMaxWidth()
                .padding(vertical = 3.dp)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(12.dp).background(colorOf(entry.color), CircleShape))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = entry.title.ifBlank { "Untitled" }, fontWeight = FontWeight.SemiBold)
                if (entry.kind == "group") {
                    Text("DND group", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun GroupRow(
    group: Group,
    reorder: Boolean,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Card(
        modifier =
            Modifier.fillMaxWidth()
                .padding(vertical = 3.dp)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(12.dp).background(colorOf(group.color), CircleShape))
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = group.title.ifBlank { "Untitled group" },
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (reorder) {
                if (onUp != null) TextButton(onClick = onUp) { Text("Up") }
                if (onDown != null) TextButton(onClick = onDown) { Text("Down") }
            }
        }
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
    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(12.dp).background(colorOf(color), CircleShape))
            Spacer(modifier = Modifier.width(12.dp))
            Text(title, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            if (canUp) TextButton(onClick = onUp) { Text("Up") }
            if (canDown) TextButton(onClick = onDown) { Text("Down") }
        }
    }
}

@Composable
private fun TrashRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Text(label, style = MaterialTheme.typography.bodyMedium)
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
    onDelete: () -> Unit,
    onEditGroup: () -> Unit,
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
    Column(modifier = Modifier.fillMaxWidth().padding(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            TextButton(onClick = onClear) { Text("Close") }
            if (items.size == 1) TextButton(onClick = { onReply(items.first()) }) { Text("Reply") }
            if (textOrTask) {
                TextButton(onClick = onCopy) { Text("Copy") }
                TextButton(onClick = onToggleTaskType) { Text(if (allTasks) "Note" else "Task") }
            }
            TextButton(onClick = onShare) { Text("Share") }
            if (items.size == 1 && textOrTask) TextButton(onClick = onEdit) { Text("Edit") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            TextButton(onClick = onToggleStar) { Text(if (allStarred) "Unstar" else "Star") }
            TextButton(onClick = onTogglePin) { Text(if (allPinned) "Unpin" else "Pin") }
            TextButton(onClick = onDelete) { Text("Trash") }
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
    onToggleComplete: (Boolean) -> Unit,
) {
    val background =
        when {
            selected -> MaterialTheme.colorScheme.inversePrimary
            noteBorder -> MaterialTheme.colorScheme.surfaceContainerLow
            else -> Color.Transparent
        }
    val media = mediaInfo(item.data)
    val contact = contactInfo(item.data)
    val reply = replyInfo(item.data)
    val completed = item.type == ITEM_COMPLETED_TASK
    val task = item.type == ITEM_TASK || completed
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .padding(vertical = 2.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(background)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(10.dp)
    ) {
        reply?.let {
            Text(
                text = "↪ ${it.text.ifBlank { "..." }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (item.type == ITEM_IMAGE) {
                ImageThumb(media?.path, 56)
                Spacer(modifier = Modifier.width(8.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                when (item.type) {
                    ITEM_IMAGE ->
                        if (item.state == 50) {
                            Text("Download")
                        }
                    ITEM_VIDEO -> {
                        Text("Video", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text = media?.size?.let { readableFileSize(it) } ?: "",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    ITEM_AUDIO -> {
                        Text("Audio", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            text =
                                media?.duration ?: media?.size?.let { readableFileSize(it) } ?: "",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    ITEM_DOCUMENT -> {
                        Text(
                            media?.title ?: media?.name ?: item.text,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            readableFileSize(media?.size),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    ITEM_LOCATION -> Text("Location", style = MaterialTheme.typography.bodyLarge)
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
                    }
                    else ->
                        Text(
                            text = item.text.ifBlank { "Empty note" },
                            style = MaterialTheme.typography.bodyLarge,
                            textDecoration = if (completed) TextDecoration.LineThrough else null,
                        )
                }
                val meta = buildList {
                    if (item.pinned) add("Pinned")
                    if (item.starred) add("Starred")
                    if (item.state == 10) add("Uploading")
                    if (item.state == 20 || item.state == 40) add("Synced")
                    if (item.state == 50) add("Downloadable")
                }
                if (meta.isNotEmpty() || (showTime && item.at > 0)) {
                    Text(
                        text =
                            (meta +
                                    if (showTime && item.at > 0)
                                        listOf(formatTime(item.at, timeFormat))
                                    else emptyList())
                                .joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (task) {
                Checkbox(checked = completed, onCheckedChange = onToggleComplete)
            }
        }
    }
}
