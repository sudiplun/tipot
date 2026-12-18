package com.sudiplun.tipot.ui

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sudiplun.tipot.core.CoreClient
import com.sudiplun.tipot.core.Group
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val languages =
    listOf(
        "ar" to "Arabic",
        "zh" to "Chinese (Simplified)",
        "nl" to "Dutch",
        "en" to "English",
        "fr" to "French",
        "de" to "German",
        "el" to "Greek",
        "he" to "Hebrew",
        "hi" to "Hindi",
        "id" to "Indonesian",
        "it" to "Italian",
        "ja" to "Japanese",
        "ko" to "Korean",
        "fa" to "Persian",
        "pt" to "Portuguese",
        "ru" to "Russian",
        "es" to "Spanish",
        "th" to "Thai",
        "tr" to "Turkish",
        "uk" to "Ukrainian",
        "vi" to "Vietnamese",
    )

private fun authenticate(context: Context, onSuccess: () -> Unit, onFailure: () -> Unit) {
    val manager = context.getSystemService(Context.BIOMETRIC_SERVICE) as? BiometricManager
    val available =
        runCatching { manager?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) }
            .getOrNull() == BiometricManager.BIOMETRIC_SUCCESS
    if (!available) {
        onFailure()
        return
    }
    val executor = { runnable: Runnable ->
        Handler(Looper.getMainLooper()).post(runnable)
        Unit
    }
    val prompt =
        BiometricPrompt.Builder(context)
            .setTitle("Authenticate")
            .setDescription("Confirm your identity to lock this app")
            .setNegativeButton("Cancel", executor) { _, _ -> onFailure() }
            .build()
    prompt.authenticate(
        CancellationSignal(),
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                onFailure()
            }
        },
    )
}

@Composable
fun SettingsScreen(
    client: CoreClient,
    settings: AppSettings,
    darkMode: Boolean,
    timeFormatForDisplay: String,
    onChanged: (AppSettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var alert by remember { mutableStateOf<Pair<String, String>?>(null) }
    var timeMenu by remember { mutableStateOf(false) }
    var languageMenu by remember { mutableStateOf(false) }
    var groupMenu by remember { mutableStateOf(false) }
    var groups by remember { mutableStateOf<List<Group>>(emptyList()) }

    LaunchedEffect(Unit) {
        runCatching {
                val all = mutableListOf<Group>()
                client.categories().forEach { category -> all += client.groups(category.id) }
                all += client.groups("")
                groups = all
            }
            .onFailure { alert = "Error" to (it.message ?: "cannot load groups") }
    }

    fun persist(action: suspend () -> Unit) {
        scope.launch {
            busy = true
            runCatching {
                    action()
                    onChanged(loadSettings(client))
                }
                .onFailure { alert = "Error" to (it.message ?: "request failed") }
            busy = false
        }
    }

    val restorePicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                busy = true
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
                        client.triggerSync()
                    }
                    .onFailure { alert = "Restore failed" to (it.message ?: "request failed") }
                busy = false
            }
        }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { TextButton(onClick = onDismiss) { Text("Back") } },
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
        ) {
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.padding(8.dp).width(24.dp))
            }
            SettingsRow(
                label = "Theme",
                subtitle =
                    when (settings.theme) {
                        "dark" -> "Dark"
                        "light" -> "Light"
                        else -> "System"
                    },
                trailing = {
                    TextButton(
                        onClick = {
                            val next = if (darkMode) "light" else "dark"
                            persist { saveSetting(client, "theme", next) }
                        }
                    ) {
                        Text(if (darkMode) "Light" else "Dark")
                    }
                },
            )
            if (settings.theme != null) {
                SettingsRow(
                    label = "Follow system theme",
                    trailing = {
                        TextButton(onClick = { persist { saveSetting(client, "theme", null) } }) {
                            Text("Use")
                        }
                    },
                )
            }
            if (darkMode) {
                SettingsRow(
                    label = "AMOLED black",
                    trailing = {
                        Switch(
                            checked = settings.amoled,
                            onCheckedChange = { enabled ->
                                persist {
                                    saveSetting(client, "amoled_dark", if (enabled) "yes" else "no")
                                }
                            },
                        )
                    },
                )
            }
            SettingsRow(
                label = "App lock",
                subtitle = if (settings.localAuth) "On" else "Off",
                trailing = {
                    Switch(
                        checked = settings.localAuth,
                        onCheckedChange = { want ->
                            if (!want) {
                                persist { saveSetting(client, "local_auth", "no") }
                            } else {
                                authenticate(
                                    context,
                                    onSuccess = {
                                        scope.launch {
                                            saveSetting(client, "local_auth", "yes")
                                            onChanged(loadSettings(client))
                                        }
                                    },
                                    onFailure = {
                                        alert =
                                            "Error" to "Authentication is not available or failed."
                                    },
                                )
                            }
                        },
                    )
                },
            )
            SettingsRow(
                label = "Time format",
                subtitle = if (settings.timeFormat == "H24") "24-hour" else "12-hour",
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (settings.timeFormat == "H24") "24 h" else "12 h")
                    }
                },
                onClick = { timeMenu = true },
            )
            SettingsRow(
                label = "Font size",
                trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                val next = ((settings.fontScale - 0.1) * 10 + 0.5).toInt() / 10.0
                                if (next >= 0.7)
                                    persist { saveSetting(client, "fontScale", next.toString()) }
                            }
                        ) {
                            Text("-")
                        }
                        Text(String.format(java.util.Locale.US, "%.1f", settings.fontScale))
                        TextButton(
                            onClick = {
                                val next = ((settings.fontScale + 0.1) * 10 + 0.5).toInt() / 10.0
                                if (next <= 1.8)
                                    persist { saveSetting(client, "fontScale", next.toString()) }
                            }
                        ) {
                            Text("+")
                        }
                    }
                },
            )
            SettingsRow(
                label = "Language",
                subtitle =
                    settings.locale?.let { code ->
                        languages.firstOrNull { it.first == code }?.second ?: code
                    } ?: "System",
                trailing = {
                    if (settings.locale != null) {
                        TextButton(
                            onClick = { persist { saveSetting(client, "app_locale", null) } }
                        ) {
                            Text("Reset")
                        }
                    }
                },
                onClick = { languageMenu = true },
            )
            SettingsRow(
                label = "Auto open group",
                subtitle = groups.firstOrNull { it.id == settings.autoOpenGroupId }?.title,
                trailing = {
                    if (settings.autoOpenGroupId.isNotEmpty()) {
                        TextButton(
                            onClick = { persist { saveSetting(client, "autoopengroup", null) } }
                        ) {
                            Text("Clear")
                        }
                    }
                },
                onClick = { if (groups.isNotEmpty()) groupMenu = true },
            )
            SettingsRow(
                label = "Backup",
                onClick = {
                    scope.launch {
                        busy = true
                        runCatching {
                                val path = client.createBackup()
                                if (path == null)
                                    throw IllegalStateException("could not create backup")
                                shareFile(
                                    context,
                                    path,
                                    "application/zip",
                                    "Here is the backup file",
                                )
                            }
                            .onFailure {
                                alert = "Error" to (it.message ?: "could not create backup")
                            }
                        busy = false
                    }
                },
            )
            SettingsRow(
                label = "Restore",
                onClick = { restorePicker.launch(arrayOf("application/zip", "*/*")) },
            )
        }
    }

    if (timeMenu) {
        AlertDialog(
            onDismissRequest = { timeMenu = false },
            title = { Text("Time format") },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            timeMenu = false
                            persist { saveSetting(client, "time_format", "H12") }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("12-hour" + if (settings.timeFormat == "H12") "  ✓" else "")
                    }
                    TextButton(
                        onClick = {
                            timeMenu = false
                            persist { saveSetting(client, "time_format", "H24") }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("24-hour" + if (settings.timeFormat == "H24") "  ✓" else "")
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { timeMenu = false }) { Text("Cancel") } },
        )
    }
    if (languageMenu) {
        AlertDialog(
            onDismissRequest = { languageMenu = false },
            title = { Text("Select language") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    languages.forEach { (code, label) ->
                        Text(
                            text = label + if (settings.locale == code) "  ✓" else "",
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        languageMenu = false
                                        persist { saveSetting(client, "app_locale", code) }
                                    }
                                    .padding(vertical = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { languageMenu = false }) { Text("Cancel") } },
        )
    }
    if (groupMenu) {
        AlertDialog(
            onDismissRequest = { groupMenu = false },
            title = { Text("Select group") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    groups.forEach { group ->
                        Text(
                            text =
                                group.title +
                                    if (settings.autoOpenGroupId == group.id) "  ✓" else "",
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        groupMenu = false
                                        persist { saveSetting(client, "autoopengroup", group.id) }
                                    }
                                    .padding(vertical = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { groupMenu = false }) { Text("Cancel") } },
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

@Composable
private fun SettingsRow(
    label: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
        }
        trailing?.invoke()
    }
}
