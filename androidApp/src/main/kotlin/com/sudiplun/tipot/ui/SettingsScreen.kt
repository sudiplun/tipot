package com.sudiplun.tipot.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sudiplun.tipot.core.CoreClient
import com.sudiplun.tipot.core.Group
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val languages =
    listOf(
        "ar" to "Arabic",
        "de" to "German",
        "el" to "Greek",
        "en" to "English",
        "es" to "Spanish",
        "fa" to "Persian",
        "fr" to "French",
        "he" to "Hebrew",
        "hi" to "Hindi",
        "id" to "Indonesian",
        "it" to "Italian",
        "ja" to "Japanese",
        "ko" to "Korean",
        "nl" to "Dutch",
        "pt" to "Portuguese",
        "ru" to "Russian",
        "th" to "Thai",
        "tr" to "Turkish",
        "uk" to "Ukrainian",
        "vi" to "Vietnamese",
        "zh" to "Chinese (Simplified)",
    )

private val syncChoices = listOf(30, DEFAULT_SYNC_SECONDS, 300)

private fun themeLabel(theme: String?): String =
    when (theme) {
        "light" -> "Light"
        "dark" -> "Dark"
        else -> "System"
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    client: CoreClient,
    settings: AppSettings,
    signedIn: Boolean,
    darkMode: Boolean,
    onChanged: (AppSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var alert by remember { mutableStateOf<Pair<String, String>?>(null) }
    var themeMenu by remember { mutableStateOf(false) }
    var timeMenu by remember { mutableStateOf(false) }
    var settingPin by remember { mutableStateOf(false) }
    var askPhoneUnlock by remember { mutableStateOf(false) }
    var removingPin by remember { mutableStateOf(false) }
    var languagePicker by remember { mutableStateOf(false) }
    var groupPicker by remember { mutableStateOf(false) }
    var groups by remember { mutableStateOf<List<Group>>(emptyList()) }
    var syncMenu by remember { mutableStateOf(false) }
    var customSync by remember { mutableStateOf(false) }

    BackHandler(onBack = onDismiss)

    LaunchedEffect(Unit) {
        runCatching {
            val all = mutableListOf<Group>()
            client.categories().forEach { category -> all += client.groups(category.id) }
            all += client.groups("")
            groups = all
        }
    }

    fun persist(action: suspend () -> Unit) {
        scope.launch {
            runCatching {
                    action()
                    onChanged(loadSettings(client))
                }
                .onFailure {
                    if (it is CancellationException) throw it
                    alert = "Error" to (it.message ?: "request failed")
                }
        }
    }

    fun turnOffPhoneLock() {
        authenticate(
            context,
            title = "Turn off app lock",
            onSuccess = { persist { saveSetting(client, "local_auth", null) } },
        )
    }

    fun toggleBiometrics() {
        if (settings.localAuth) {
            persist { saveSetting(client, "local_auth", null) }
            return
        }
        if (!hasBiometrics(context)) {
            alert =
                "Add fingerprint or face" to
                    "Add a fingerprint or face in the settings of your phone first."
            return
        }
        authenticateBiometric(
            context,
            title = "Turn on fingerprint or face",
            negativeText = "Cancel",
            onSuccess = { persist { saveSetting(client, "local_auth", "yes") } },
        )
    }

    fun toggleLock() {
        when {
            settings.pinLock -> removingPin = true
            settings.localAuth -> turnOffPhoneLock()
            else -> settingPin = true
        }
    }

    fun createBackup() {
        scope.launch {
            runCatching {
                    val path = client.createBackup()
                    if (path == null) throw IllegalStateException("could not create backup")
                    shareFile(context, path, "application/zip", "Here is the backup file")
                }
                .onFailure {
                    if (it is CancellationException) throw it
                    alert = "Error" to (it.message ?: "could not create backup")
                }
        }
    }

    val restorePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                runCatching {
                        val bytes =
                            withContext(Dispatchers.IO) {
                                context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                    ?: ByteArray(0)
                            }
                        if (bytes.isEmpty()) throw IllegalStateException("backup file is empty")
                        val temp =
                            File(context.cacheDir, "restore_${System.currentTimeMillis()}.zip")
                        withContext(Dispatchers.IO) { temp.writeBytes(bytes) }
                        val ok = client.restoreBackup(temp.absolutePath)
                        temp.delete()
                        if (!ok) throw IllegalStateException("restore failed")
                        onChanged(loadSettings(client))
                        runCatching {
                            val all = mutableListOf<Group>()
                            client.categories().forEach { category ->
                                all += client.groups(category.id)
                            }
                            all += client.groups("")
                            groups = all
                        }
                        runCatching { client.triggerSync() }
                    }
                    .onFailure {
                        if (it is CancellationException) throw it
                        alert = "Restore failed" to (it.message ?: "request failed")
                    }
            }
        }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontSize = AppDimens.AppBarTitleFontSize.sp) },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                SettingsRow(
                    icon = Icons.Filled.Brightness6,
                    label = "Theme",
                    onClick = { themeMenu = true },
                    trailing = {
                        Box {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(themeLabel(settings.theme))
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(
                                expanded = themeMenu,
                                onDismissRequest = { themeMenu = false },
                            ) {
                                listOf(null, "light", "dark").forEach { theme ->
                                    DropdownMenuItem(
                                        text = { Text(themeLabel(theme)) },
                                        onClick = {
                                            themeMenu = false
                                            persist { saveSetting(client, "theme", theme) }
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
                if (darkMode) {
                    SettingsRow(
                        icon = Icons.Filled.DarkMode,
                        label = "AMOLED black",
                        trailing = {
                            Switch(
                                checked = settings.amoled,
                                onCheckedChange = { enabled ->
                                    persist {
                                        saveSetting(
                                            client,
                                            "amoled_dark",
                                            if (enabled) "yes" else "no",
                                        )
                                    }
                                },
                            )
                        },
                        onClick = {
                            persist {
                                saveSetting(
                                    client,
                                    "amoled_dark",
                                    if (!settings.amoled) "yes" else "no",
                                )
                            }
                        },
                    )
                }
                SettingsRow(
                    icon = Icons.Filled.Lock,
                    label = "App lock",
                    subtitle =
                        when {
                            settings.pinLock && settings.localAuth ->
                                "Asks for your 6-digit PIN or your fingerprint or face"
                            settings.pinLock -> "Asks for your 6-digit PIN"
                            settings.localAuth -> "Asks for your fingerprint, face or screen lock"
                            else -> "Ask for a 6-digit PIN first, then optional fingerprint or face"
                        },
                    onClick = { toggleLock() },
                    trailing = {
                        Switch(checked = settings.appLock, onCheckedChange = { toggleLock() })
                    },
                )
                if (settings.pinLock && hasBiometricHardware(context)) {
                    SettingsRow(
                        icon = Icons.Filled.Fingerprint,
                        label = "Unlock with fingerprint or face",
                        onClick = { toggleBiometrics() },
                        trailing = {
                            Switch(
                                checked = settings.localAuth,
                                onCheckedChange = { toggleBiometrics() },
                            )
                        },
                    )
                }
                SettingsRow(
                    icon = Icons.Filled.Timer,
                    label = "Time format",
                    onClick = { timeMenu = true },
                    trailing = {
                        Box {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (settings.timeFormat == "H24") "24 h" else "12 h")
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(
                                expanded = timeMenu,
                                onDismissRequest = { timeMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("12 h") },
                                    onClick = {
                                        timeMenu = false
                                        persist { saveSetting(client, "time_format", "H12") }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("24 h") },
                                    onClick = {
                                        timeMenu = false
                                        persist { saveSetting(client, "time_format", "H24") }
                                    },
                                )
                            }
                        }
                    },
                )
                SettingsRow(
                    icon = Icons.Filled.Sync,
                    label = "Sync every",
                    subtitle = "While Tipot is open. Your own changes sync within seconds.",
                    onClick = { syncMenu = true },
                    trailing = {
                        Box {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(durationLabel(settings.syncSeconds))
                                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                            }
                            DropdownMenu(
                                expanded = syncMenu,
                                onDismissRequest = { syncMenu = false },
                            ) {
                                syncChoices.forEach { seconds ->
                                    DropdownMenuItem(
                                        text = { Text(durationLabel(seconds)) },
                                        onClick = {
                                            syncMenu = false
                                            persist { saveSyncSeconds(client, seconds) }
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Custom…") },
                                    onClick = {
                                        syncMenu = false
                                        customSync = true
                                    },
                                )
                            }
                        }
                    },
                )
                SettingsRow(
                    icon = Icons.Filled.TextFields,
                    label = "Font size",
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    val next =
                                        ((settings.fontScale - 0.1) * 10 + 0.5).toInt() / 10.0
                                    if (next >= 0.7)
                                        persist {
                                            saveSetting(client, "fontScale", next.toString())
                                        }
                                }
                            ) {
                                Icon(Icons.Filled.Remove, contentDescription = null)
                            }
                            IconButton(
                                onClick = {
                                    val next =
                                        ((settings.fontScale + 0.1) * 10 + 0.5).toInt() / 10.0
                                    if (next <= 1.8)
                                        persist {
                                            saveSetting(client, "fontScale", next.toString())
                                        }
                                }
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null)
                            }
                        }
                    },
                )
                SettingsRow(
                    icon = Icons.Filled.Translate,
                    label = "Language",
                    subtitle =
                        settings.locale?.let { code ->
                            languages.firstOrNull { it.first == code }?.second
                        },
                    trailing =
                        if (settings.locale == null) {
                            null
                        } else {
                            {
                                IconButton(
                                    onClick = {
                                        persist { saveSetting(client, "app_locale", null) }
                                    }
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null)
                                }
                            }
                        },
                    onClick = { languagePicker = true },
                )
                SettingsRow(
                    icon = Icons.Filled.FolderOpen,
                    label = "Auto open group",
                    subtitle = groups.firstOrNull { it.id == settings.autoOpenGroupId }?.title,
                    trailing =
                        if (settings.autoOpenGroupId.isEmpty()) {
                            null
                        } else {
                            {
                                IconButton(
                                    onClick = {
                                        persist { saveSetting(client, "autoopengroup", null) }
                                    }
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = null)
                                }
                            }
                        },
                    onClick = if (groups.isEmpty()) null else ({ groupPicker = true }),
                )
                SettingsRow(
                    icon = Icons.Filled.Backup,
                    label = "Backup",
                    onClick = ({ createBackup() }),
                )
                SettingsRow(
                    icon = Icons.Filled.Restore,
                    label = "Restore",
                    onClick = { restorePicker.launch(arrayOf("application/zip", "*/*")) },
                )
            }
        }
    }

    if (customSync) {
        SyncSecondsDialog(
            current = settings.syncSeconds,
            onDismiss = { customSync = false },
            onSave = { seconds ->
                customSync = false
                persist { saveSyncSeconds(client, seconds) }
            },
        )
    }
    if (languagePicker) {
        PickerDialog(
            title = "Select language",
            rows = languages,
            selected = settings.locale,
            onDismiss = { languagePicker = false },
            onPick = { code ->
                languagePicker = false
                persist { saveSetting(client, "app_locale", code) }
            },
        )
    }
    if (groupPicker) {
        PickerDialog(
            title = "Select group",
            rows = groups.map { it.id to it.title },
            selected = settings.autoOpenGroupId.takeIf { it.isNotEmpty() },
            onDismiss = { groupPicker = false },
            onPick = { id ->
                groupPicker = false
                persist { saveSetting(client, "autoopengroup", id) }
            },
        )
    }
    if (settingPin) {
        SetPinDialog(
            client = client,
            signedIn = signedIn,
            onDismiss = { settingPin = false },
            onDone = {
                settingPin = false
                AppLock.unlock()
                persist {}
                if (hasBiometrics(context)) askPhoneUnlock = true
            },
        )
    }
    if (askPhoneUnlock) {
        AlertDialog(
            onDismissRequest = { askPhoneUnlock = false },
            title = { Text("Use fingerprint or face?") },
            text = {
                Text(
                    "You can unlock Tipot with this instead of your PIN. " +
                        "Your PIN is still needed to turn app lock off."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        askPhoneUnlock = false
                        authenticateBiometric(
                            context,
                            title = "Turn on fingerprint or face",
                            negativeText = "Cancel",
                            onSuccess = { persist { saveSetting(client, "local_auth", "yes") } },
                        )
                    }
                ) {
                    Text("Set up")
                }
            },
            dismissButton = { TextButton(onClick = { askPhoneUnlock = false }) { Text("Not now") } },
        )
    }
    if (removingPin) {
        RemovePinDialog(
            client = client,
            onDismiss = { removingPin = false },
            onDone = {
                removingPin = false
                persist { saveSetting(client, "local_auth", null) }
            },
        )
    }
    alert?.let { (title, message) ->
        AlertDialog(
            onDismissRequest = { alert = null },
            title = { Text(title) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { alert = null }) { Text("OK") } },
        )
    }
}

private suspend fun saveSyncSeconds(client: CoreClient, seconds: Int) =
    saveSetting(client, "sync_interval_seconds", seconds.toString())

@Composable
private fun SyncSecondsDialog(current: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var text by remember { mutableStateOf(current.toString()) }
    val seconds = text.toIntOrNull()?.takeIf { it in SYNC_SECONDS_RANGE }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sync every") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { value -> text = value.filter { it in '0'..'9' }.take(5) },
                label = { Text("Seconds") },
                supportingText = {
                    Text("From ${SYNC_SECONDS_RANGE.first} to ${SYNC_SECONDS_RANGE.last} seconds.")
                },
                isError = seconds == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(enabled = seconds != null, onClick = { seconds?.let(onSave) }) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun PickerDialog(
    title: String,
    rows: List<Pair<String, String>>,
    selected: String?,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(modifier = Modifier.padding(vertical = 16.dp)) {
                Text(
                    title,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(count = rows.size, key = { index -> rows[index].first }) { index ->
                        val (code, name) = rows[index]
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable { onPick(code) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(name, modifier = Modifier.weight(1f))
                            if (code == selected) Text("\u2713")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 64.dp)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(
                    start = AppDimens.ListTileContentStartPadding.dp,
                    end = AppDimens.ListTileContentEndPadding.dp,
                    top = AppDimens.ListTileMinVerticalPadding.dp,
                    bottom = AppDimens.ListTileMinVerticalPadding.dp,
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = AppColors.SubtitleGrey)
        Spacer(modifier = Modifier.width(24.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        trailing?.invoke()
    }
}
