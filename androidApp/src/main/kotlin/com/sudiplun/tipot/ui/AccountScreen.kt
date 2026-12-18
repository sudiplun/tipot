package com.sudiplun.tipot.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sudiplun.tipot.core.CoreClient
import com.sudiplun.tipot.core.Device
import com.sudiplun.tipot.core.PlanStatus
import kotlinx.coroutines.launch

@Composable
fun AccountScreen(
    client: CoreClient,
    timeFormat: String,
    onDismiss: () -> Unit,
    onSignedOut: () -> Unit,
) {
    var screen by remember { mutableStateOf("overview") }
    when (screen) {
        "devices" -> DevicesScreen(client, timeFormat, { screen = "overview" })
        "accesskey" -> AccessKeyScreen(client, { screen = "overview" })
        "password" -> ChangePasswordScreen(client, { screen = "overview" })
        else ->
            OverviewScreen(
                client = client,
                onDevices = { screen = "devices" },
                onAccessKey = { screen = "accesskey" },
                onChangePassword = { screen = "password" },
                onSignOut = { onSignedOut() },
                onDismiss = onDismiss,
            )
    }
}

@Composable
private fun OverviewScreen(
    client: CoreClient,
    onDevices: () -> Unit,
    onAccessKey: () -> Unit,
    onChangePassword: () -> Unit,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<PlanStatus?>(null) }

    fun reload() {
        scope.launch {
            loading = true
            failed = false
            runCatching { client.plan() }.onSuccess { status = it }.onFailure { failed = true }
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Account") },
                navigationIcon = { TextButton(onClick = onDismiss) { Text("Back") } },
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            when {
                loading -> CircularProgressIndicator()
                failed ->
                    Column {
                        Text("Could not fetch account details.")
                        Spacer(modifier = Modifier.height(12.dp))
                        TextButton(onClick = ::reload) { Text("Retry") }
                    }
                else -> {
                    val plan = status
                    if (plan != null && plan.hasPlan) {
                        Text("Storage usage", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        val ratio =
                            if (plan.totalStorageBytes > 0) {
                                (plan.usedStorageBytes.toFloat() / plan.totalStorageBytes.toFloat())
                                    .coerceIn(0f, 1f)
                            } else 0f
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier.fillMaxWidth().height(10.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "${readableFileSize(plan.usedStorageBytes)} / ${readableFileSize(plan.totalStorageBytes)}",
                            fontWeight = FontWeight.Bold,
                        )
                    } else {
                        Text("No storage plan", style = MaterialTheme.typography.titleMedium)
                    }
                    if (plan?.planExpired == true) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Plan expired. Renew to continue syncing.",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    AccountRow("Manage devices", onDevices)
                    if (plan?.keyType == "key") {
                        AccountRow("View access key", onAccessKey)
                    } else if (plan?.keyType == "password") {
                        AccountRow("Change key password", onChangePassword)
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    TextButton(
                        onClick = {
                            scope.launch {
                                runCatching { client.signOut() }
                                onSignOut()
                            }
                        }
                    ) {
                        Text("Sign out", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text("›")
    }
}

@Composable
private fun DevicesScreen(client: CoreClient, timeFormat: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var devices by remember { mutableStateOf<List<Device>>(emptyList()) }
    var currentId by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Device?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            loading = true
            currentId = runCatching { client.getPreference("device_id") }.getOrNull()
            runCatching { client.devices() }
                .onSuccess { devices = it }
                .onFailure { message = it.message ?: "cannot load devices" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Registered devices") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            if (loading) {
                CircularProgressIndicator()
            } else {
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (devices.isEmpty()) Text("No devices found.")
                devices.forEach { device ->
                    val enabled = device.status == 1
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                device.title.ifBlank { "Device" },
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                formatDateTime(device.lastAt),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text(
                            if (enabled) "Enabled" else "Disabled",
                            color =
                                if (enabled) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error,
                        )
                        if (enabled) {
                            TextButton(
                                onClick = {
                                    if (device.id == currentId) {
                                        message = "You cannot remove this device."
                                    } else {
                                        pending = device
                                    }
                                }
                            ) {
                                Text("Disable", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
    pending?.let { target ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Remove device?") },
            text = { Text("This device will be disabled.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pending = null
                        scope.launch {
                            val ok =
                                runCatching { client.disableDevice(target.id) }.getOrDefault(false)
                            if (ok) {
                                message = "Device disabled"
                                reload()
                            } else {
                                message = "Could not disable device. Try again."
                            }
                        }
                    }
                ) {
                    Text("OK", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AccessKeyScreen(client: CoreClient, onBack: () -> Unit) {
    val context = LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var words by remember { mutableStateOf("") }
    var available by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { client.accessKeyWords() }
            .onSuccess {
                words = it.words
                available = it.available
            }
        loading = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Access key") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            if (loading) {
                CircularProgressIndicator()
            } else if (!available || words.isBlank()) {
                Text("Access key is not available on this device.")
            } else {
                Text(words, fontFamily = FontFamily.Monospace)
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(
                    onClick = {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Access key", words))
                    }
                ) {
                    Text("Copy")
                }
            }
        }
    }
}

@Composable
private fun ChangePasswordScreen(client: CoreClient, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Change key password") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("New password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = confirm,
                onValueChange = { confirm = it },
                label = { Text("Confirm password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "At least 10 characters with upper case, lower case, a digit and a symbol.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (password != confirm && confirm.isNotEmpty()) {
                Text("Passwords do not match.", color = MaterialTheme.colorScheme.error)
            }
            message?.let {
                Spacer(modifier = Modifier.height(8.dp))
                Text(it, color = MaterialTheme.colorScheme.error)
            }
            Spacer(modifier = Modifier.height(12.dp))
            TextButton(
                onClick = {
                    if (password != confirm) {
                        message = "Passwords do not match."
                        return@TextButton
                    }
                    scope.launch {
                        busy = true
                        message = null
                        runCatching { client.changePasswordKey(password) }
                            .onSuccess { ok ->
                                if (ok) {
                                    message = "Password changed."
                                    password = ""
                                    confirm = ""
                                } else {
                                    message = "Could not change the password."
                                }
                            }
                            .onFailure { message = it.message ?: "request failed" }
                        busy = false
                    }
                },
                enabled = !busy && password.isNotBlank() && confirm.isNotBlank(),
            ) {
                Text("Submit")
            }
        }
    }
}
