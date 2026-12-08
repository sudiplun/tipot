package com.sudiplun.notes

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.sudiplun.notes.core.ShareContent
import com.sudiplun.notes.core.model.Group as GroupModel
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.amoledDarkLabel
import com.sudiplun.notes.resources.autoOpenGroupLabel
import com.sudiplun.notes.resources.backupLabel
import com.sudiplun.notes.resources.couldNotCreate
import com.sudiplun.notes.resources.couldNotShareFile
import com.sudiplun.notes.resources.errorTitle
import com.sudiplun.notes.resources.fontSizeLabel
import com.sudiplun.notes.resources.h12Label
import com.sudiplun.notes.resources.h24Label
import com.sudiplun.notes.resources.hereIsTheBackupFile
import com.sudiplun.notes.resources.languageArabic
import com.sudiplun.notes.resources.languageChineseSimplified
import com.sudiplun.notes.resources.languageDutch
import com.sudiplun.notes.resources.languageEnglish
import com.sudiplun.notes.resources.languageFrench
import com.sudiplun.notes.resources.languageGerman
import com.sudiplun.notes.resources.languageGreek
import com.sudiplun.notes.resources.languageHebrew
import com.sudiplun.notes.resources.languageHindi
import com.sudiplun.notes.resources.languageIndonesian
import com.sudiplun.notes.resources.languageItalian
import com.sudiplun.notes.resources.languageJapanese
import com.sudiplun.notes.resources.languageKorean
import com.sudiplun.notes.resources.languageLabel
import com.sudiplun.notes.resources.languagePersian
import com.sudiplun.notes.resources.languagePortuguese
import com.sudiplun.notes.resources.languageRussian
import com.sudiplun.notes.resources.languageSpanish
import com.sudiplun.notes.resources.languageThai
import com.sudiplun.notes.resources.languageTurkish
import com.sudiplun.notes.resources.languageUkrainian
import com.sudiplun.notes.resources.languageVietnamese
import com.sudiplun.notes.resources.lockLabel
import com.sudiplun.notes.resources.okButtonLabel
import com.sudiplun.notes.resources.pleaseAuthenticate
import com.sudiplun.notes.resources.restoreLabel
import com.sudiplun.notes.resources.selectGroupTitle
import com.sudiplun.notes.resources.selectLanguageTitle
import com.sudiplun.notes.resources.settingsTitle
import com.sudiplun.notes.resources.themeLabel
import com.sudiplun.notes.resources.timeFormatLabel
import com.sudiplun.notes.sync.BackupResult
import com.sudiplun.notes.theme.AppColors
import com.sudiplun.notes.theme.AppDimens
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    services: AppServices,
    settings: AppSettings,
    darkMode: Boolean,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val notes = services.sync?.notes
    val backup = services.backup
    var busy by remember { mutableStateOf(false) }
    var alert by remember { mutableStateOf<Pair<String, String>?>(null) }
    var timeFormatMenu by remember { mutableStateOf(false) }
    var groupPicker by remember { mutableStateOf(false) }
    var languagePicker by remember { mutableStateOf(false) }
    var groups by remember { mutableStateOf(emptyList<GroupModel>()) }

    val languages =
        listOf(
            "ar" to stringResource(Res.string.languageArabic),
            "de" to stringResource(Res.string.languageGerman),
            "el" to stringResource(Res.string.languageGreek),
            "en" to stringResource(Res.string.languageEnglish),
            "es" to stringResource(Res.string.languageSpanish),
            "fa" to stringResource(Res.string.languagePersian),
            "fr" to stringResource(Res.string.languageFrench),
            "he" to stringResource(Res.string.languageHebrew),
            "hi" to stringResource(Res.string.languageHindi),
            "id" to stringResource(Res.string.languageIndonesian),
            "it" to stringResource(Res.string.languageItalian),
            "ja" to stringResource(Res.string.languageJapanese),
            "ko" to stringResource(Res.string.languageKorean),
            "nl" to stringResource(Res.string.languageDutch),
            "pt" to stringResource(Res.string.languagePortuguese),
            "ru" to stringResource(Res.string.languageRussian),
            "th" to stringResource(Res.string.languageThai),
            "tr" to stringResource(Res.string.languageTurkish),
            "uk" to stringResource(Res.string.languageUkrainian),
            "vi" to stringResource(Res.string.languageVietnamese),
            "zh" to stringResource(Res.string.languageChineseSimplified),
        )

    val authReason = stringResource(Res.string.pleaseAuthenticate)
    val couldNotCreateLabel = stringResource(Res.string.couldNotCreate)
    val couldNotShareLabel = stringResource(Res.string.couldNotShareFile)
    val errorTitleLabel = stringResource(Res.string.errorTitle)
    val shareText = stringResource(Res.string.hereIsTheBackupFile)

    LaunchedEffect(notes) {
        groups =
            notes?.let { runCatching { it.activeGroups() }.getOrDefault(emptyList()) }
                ?: emptyList()
    }

    fun createBackup() {
        if (backup == null || busy) return
        scope.launch {
            busy = true
            val result =
                runCatching { backup.createBackup() }
                    .getOrElse { BackupResult(error = it.message ?: it.toString()) }
            val path = result.path
            if (path == null) {
                busy = false
                alert = couldNotCreateLabel to (result.error ?: "")
                return@launch
            }
            val name = path.substringAfterLast('/')
            val shared =
                runCatching {
                        services.integrations.share.share(
                            ShareContent(text = shareText, files = listOf(path))
                        )
                    }
                    .getOrDefault(false)
            if (!shared) {
                val bytes = runCatching { backup.readBackup(path) }.getOrNull()
                val saved =
                    bytes != null &&
                        runCatching { services.integrations.filePicker.saveFile(name, bytes) }
                            .getOrDefault(false)
                if (!saved) alert = couldNotShareLabel to name
            }
            busy = false
        }
    }

    fun restoreBackup() {
        if (backup == null || busy) return
        scope.launch {
            val picked =
                runCatching { services.integrations.filePicker.pickFiles(listOf("zip")) }
                    .getOrDefault(emptyList())
            val path = picked.firstOrNull()?.path ?: return@launch
            busy = true
            val error =
                runCatching { backup.restoreBackup(path) }.getOrElse { it.message ?: it.toString() }
            busy = false
            if (error != null) {
                alert = errorTitleLabel to error
            } else {
                settings.load(services.settings)
                groups =
                    notes?.let { runCatching { it.activeGroups() }.getOrDefault(emptyList()) }
                        ?: emptyList()
                // The restored rows have no queued change; queue and upload them.
                runCatching { services.sync?.pushLocalContentThenSync() }
            }
        }
    }

    PlatformBackHandler(onBack = onDismiss)
    Surface(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                        }
                    },
                    title = { Text(stringResource(Res.string.settingsTitle)) },
                )
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    SettingsRow(
                        icon = Icons.Filled.Brightness6,
                        label = stringResource(Res.string.themeLabel),
                        trailing = {
                            IconButton(
                                onClick = { scope.launch { settings.toggleTheme(darkMode) } }
                            ) {
                                Icon(
                                    imageVector =
                                        if (darkMode) Icons.Filled.LightMode
                                        else Icons.Filled.DarkMode,
                                    contentDescription = null,
                                    tint = if (darkMode) Color(0xFFFF9800) else Color.Black,
                                )
                            }
                        },
                        onClick = { scope.launch { settings.toggleTheme(darkMode) } },
                    )
                    if (darkMode) {
                        SettingsRow(
                            icon = Icons.Filled.DarkMode,
                            label = stringResource(Res.string.amoledDarkLabel),
                            trailing = {
                                Switch(
                                    checked = settings.amoledDark,
                                    onCheckedChange = { enabled ->
                                        scope.launch { settings.setAmoledDark(enabled) }
                                    },
                                )
                            },
                            onClick = {
                                scope.launch { settings.setAmoledDark(!settings.amoledDark) }
                            },
                        )
                    }
                    SettingsRow(
                        icon = Icons.Filled.Lock,
                        label = stringResource(Res.string.lockLabel),
                        trailing = {
                            Switch(
                                checked = settings.localAuth,
                                onCheckedChange = { want ->
                                    if (!want) {
                                        scope.launch { settings.setLocalAuth(false) }
                                    } else {
                                        scope.launch {
                                            if (services.biometrics.unlock(authReason)) {
                                                settings.setLocalAuth(true)
                                            }
                                        }
                                    }
                                },
                            )
                        },
                    )
                    Box {
                        SettingsRow(
                            icon = Icons.Filled.Timer,
                            label = stringResource(Res.string.timeFormatLabel),
                            onClick = { timeFormatMenu = true },
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        if (settings.timeFormat == AppSettings.H24) {
                                            stringResource(Res.string.h24Label)
                                        } else {
                                            stringResource(Res.string.h12Label)
                                        }
                                    )
                                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                                }
                            },
                        )
                        DropdownMenu(
                            expanded = timeFormatMenu,
                            onDismissRequest = { timeFormatMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.h12Label)) },
                                onClick = {
                                    scope.launch { settings.setTimeFormat(AppSettings.H12) }
                                    timeFormatMenu = false
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.h24Label)) },
                                onClick = {
                                    scope.launch { settings.setTimeFormat(AppSettings.H24) }
                                    timeFormatMenu = false
                                },
                            )
                        }
                    }
                    SettingsRow(
                        icon = Icons.Filled.TextFields,
                        label = stringResource(Res.string.fontSizeLabel),
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { scope.launch { settings.decreaseFontScale() } }
                                ) {
                                    Icon(Icons.Filled.Remove, contentDescription = null)
                                }
                                IconButton(
                                    onClick = { scope.launch { settings.increaseFontScale() } }
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null)
                                }
                            }
                        },
                    )
                    SettingsRow(
                        icon = Icons.Filled.Translate,
                        label = stringResource(Res.string.languageLabel),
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
                                        onClick = { scope.launch { settings.setLocale(null) } }
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null)
                                    }
                                }
                            },
                        onClick = { languagePicker = true },
                    )
                    SettingsRow(
                        icon = Icons.Filled.FolderOpen,
                        label = stringResource(Res.string.autoOpenGroupLabel),
                        subtitle = groups.firstOrNull { it.id == settings.autoOpenGroupId }?.title,
                        trailing =
                            if (settings.autoOpenGroupId.isEmpty()) {
                                null
                            } else {
                                {
                                    IconButton(
                                        onClick = {
                                            scope.launch { settings.setAutoOpenGroup(null) }
                                        }
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = null)
                                    }
                                }
                            },
                        onClick =
                            if (groups.isEmpty()) null
                            else {
                                { groupPicker = true }
                            },
                    )
                    SettingsRow(
                        icon = Icons.Filled.Backup,
                        label = stringResource(Res.string.backupLabel),
                        onClick = if (backup != null) ({ createBackup() }) else null,
                    )
                    SettingsRow(
                        icon = Icons.Filled.Restore,
                        label = stringResource(Res.string.restoreLabel),
                        onClick = if (backup != null) ({ restoreBackup() }) else null,
                    )
                }
            }
        }
    }

    alert?.let { (title, message) ->
        AlertDialog(
            onDismissRequest = { alert = null },
            title = { Text(title) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { alert = null }) {
                    Text(stringResource(Res.string.okButtonLabel))
                }
            },
        )
    }

    if (languagePicker) {
        LanguagePickerDialog(
            languages = languages,
            selected = settings.locale,
            onDismiss = { languagePicker = false },
            onPick = { code ->
                languagePicker = false
                scope.launch { settings.setLocale(code) }
            },
        )
    }

    if (groupPicker) {
        GroupPickerDialog(
            groups = groups,
            onDismiss = { groupPicker = false },
            onPick = { group ->
                groupPicker = false
                scope.launch {
                    settings.setAutoOpenGroup(group.id)
                    groups =
                        notes?.let { runCatching { it.activeGroups() }.getOrDefault(groups) }
                            ?: groups
                }
            },
        )
    }
}

@Composable
private fun GroupPickerDialog(
    groups: List<GroupModel>,
    onDismiss: () -> Unit,
    onPick: (GroupModel) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(vertical = 16.dp)) {
                Text(
                    stringResource(Res.string.selectGroupTitle),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(groups, key = { it.id ?: it.title }) { group ->
                        Text(
                            group.title,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable { onPick(group) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguagePickerDialog(
    languages: List<Pair<String, String>>,
    selected: String?,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(vertical = 16.dp)) {
                Text(
                    stringResource(Res.string.selectLanguageTitle),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(languages, key = { it.first }) { (code, name) ->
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
                    start = AppDimens.ListTileContentStartPadding,
                    end = AppDimens.ListTileContentEndPadding,
                    top = AppDimens.ListTileMinVerticalPadding,
                    bottom = AppDimens.ListTileMinVerticalPadding,
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = AppColors.SubtitleGrey)
        Spacer(Modifier.width(24.dp))
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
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
