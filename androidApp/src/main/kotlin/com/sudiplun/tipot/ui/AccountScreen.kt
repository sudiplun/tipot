package com.sudiplun.tipot.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sudiplun.tipot.core.CoreClient
import com.sudiplun.tipot.core.Device
import com.sudiplun.tipot.core.PlanStatus
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun AccountScreen(
    client: CoreClient,
    timeFormat: String,
    onDismiss: () -> Unit,
    onSignedOut: () -> Unit,
) {
    var screen by remember { mutableStateOf("overview") }
    BackHandler { if (screen == "overview") onDismiss() else screen = "overview" }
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

@OptIn(ExperimentalMaterial3Api::class)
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
    var failure by remember { mutableStateOf<String?>(null) }
    var signingOut by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    var keepNotes by remember { mutableStateOf(true) }
    var pendingChanges by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf<PlanStatus?>(null) }
    var email by remember { mutableStateOf("") }

    fun reload() {
        scope.launch {
            loading = true
            failure = null
            runCatching { client.plan() }
                .onSuccess {
                    status = it
                    email = runCatching { client.email() }.getOrDefault("")
                }
                .onFailure {
                    if (it is CancellationException) throw it
                    failure = friendlyError(it.message ?: "Could not fetch details")
                }
            loading = false
        }
    }

    fun askSignOut() {
        scope.launch {
            pendingChanges = runCatching { client.syncStatus().pendingChanges }.getOrDefault(0)
            keepNotes = true
            confirmSignOut = true
        }
    }

    fun signOut() {
        if (signingOut) return
        signingOut = true
        scope.launch {
            runCatching { client.signOut(keepNotes) }
                .onSuccess { onSignOut() }
                .onFailure {
                    if (it is CancellationException) throw it
                    failure = friendlyError(it.message ?: "Could not sign out. Try again.")
                    signingOut = false
                }
        }
    }

    LaunchedEffect(Unit) { reload() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Account", fontSize = AppDimens.AppBarTitleFontSize.sp) },
                navigationIcon = { TextButton(onClick = onDismiss) { Text("\u2190") } },
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            when {
                loading || signingOut ->
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                failure != null ->
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(failure.orEmpty())
                        Button(onClick = ::reload) { Text("Retry") }
                        TextButton(onClick = ::askSignOut) {
                            Text("Sign Out", color = MaterialTheme.colorScheme.error)
                        }
                    }
                else -> {
                    val plan = status
                    Column(modifier = Modifier.fillMaxSize()) {
                        Text("Signed in as:", style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            email,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))
                        if (plan != null && plan.hasPlan) {
                            Text("Storage Usage", style = MaterialTheme.typography.titleMedium)
                            Spacer(modifier = Modifier.height(8.dp))
                            val ratio =
                                if (plan.totalStorageBytes > 0) {
                                    (plan.usedStorageBytes.toFloat() /
                                            plan.totalStorageBytes.toFloat())
                                        .coerceIn(0f, 1f)
                                } else 0f
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier.fillMaxWidth().height(10.dp),
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "${formatStorage(plan.usedStorageBytes)} / ${formatStorage(plan.totalStorageBytes)}",
                                fontWeight = FontWeight.Bold,
                            )
                        } else {
                            ListItem(headlineContent = { Text("Subscribe") })
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                        if (plan?.planExpired == true) {
                            ListItem(
                                headlineContent = {
                                    Text(
                                        "Plan expired. Renew to continue syncing.",
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            )
                            HorizontalDivider()
                        }
                        ListItem(
                            headlineContent = { Text("Manage devices") },
                            trailingContent = { Text("\u203A") },
                            modifier = Modifier.clickable(onClick = onDevices),
                        )
                        HorizontalDivider()
                        if (plan?.keyType != null) {
                            ListItem(
                                headlineContent = {
                                    Text(
                                        if (plan.keyType == "key") "View access key"
                                        else "Change key password"
                                    )
                                },
                                trailingContent = { Text("\u203A") },
                                modifier =
                                    Modifier.clickable {
                                        if (plan.keyType == "key") onAccessKey()
                                        else onChangePassword()
                                    },
                            )
                            HorizontalDivider()
                        }
                        ListItem(
                            headlineContent = {
                                Text("Sign Out", color = MaterialTheme.colorScheme.error)
                            },
                            modifier = Modifier.clickable(onClick = ::askSignOut),
                        )
                    }
                }
            }
        }
    }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text("Sign out?") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    SignOutChoice(
                        title = "Keep notes on this phone",
                        detail =
                            "You can still read and edit them. They sync again when you sign in " +
                                "to this account. Signing in to another account removes them.",
                        selected = keepNotes,
                        onClick = { keepNotes = true },
                    )
                    SignOutChoice(
                        title = "Remove notes from this phone",
                        detail =
                            if (pendingChanges > 0)
                                "Changes that have not synced yet ($pendingChanges) will be lost."
                            else "Synced notes stay in your account.",
                        selected = !keepNotes,
                        onClick = { keepNotes = false },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSignOut = false
                        signOut()
                    }
                ) {
                    Text(
                        if (keepNotes) "Sign out" else "Sign out and remove",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SignOutChoice(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
                .padding(vertical = 8.dp)
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(modifier = Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DevicesScreen(client: CoreClient, timeFormat: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var loading by remember { mutableStateOf(true) }
    var devices by remember { mutableStateOf<List<Device>>(emptyList()) }
    var currentId by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<Device?>(null) }

    fun reload() {
        scope.launch {
            loading = true
            currentId = runCatching { client.getPreference("device_id") }.getOrNull()
            runCatching { client.devices() }
                .onSuccess { devices = it }
                .onFailure {
                    scope.launch {
                        snackbarHostState.showSnackbar(it.message ?: "cannot load devices")
                    }
                }
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Registered Devices", fontSize = AppDimens.AppBarTitleFontSize.sp) },
                navigationIcon = { TextButton(onClick = onBack) { Text("\u2190") } },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                devices.isEmpty() ->
                    Text("No devices found", modifier = Modifier.align(Alignment.Center))
                else ->
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(count = devices.size, key = { index -> devices[index].id }) { index ->
                            val device = devices[index]
                            val enabled = device.status == 1
                            ListItem(
                                headlineContent = { Text(device.title.ifBlank { "Device" }) },
                                supportingContent = {
                                    Text(formatDateTime(device.lastAt, timeFormat))
                                },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                                                        scope.launch {
                                                            snackbarHostState.showSnackbar(
                                                                "You cannot remove this device."
                                                            )
                                                        }
                                                    } else {
                                                        pending = device
                                                    }
                                                }
                                            ) {
                                                Text(
                                                    "Disable",
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            }
                                        }
                                    }
                                },
                            )
                            HorizontalDivider()
                        }
                    }
            }
        }
    }
    pending?.let { target ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Disable ${target.title.ifBlank { "this device" }}?") },
            text = { Text("It stops syncing with your account.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pending = null
                        loading = true
                        scope.launch {
                            val ok =
                                runCatching { client.disableDevice(target.id) }.getOrDefault(false)
                            if (ok) {
                                reload()
                                snackbarHostState.showSnackbar("Device disabled!")
                            } else {
                                loading = false
                                snackbarHostState.showSnackbar("Please try again")
                            }
                        }
                    }
                ) {
                    Text("Disable", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccessKeyScreen(client: CoreClient, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var loading by remember { mutableStateOf(true) }
    var words by remember { mutableStateOf<String?>(null) }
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
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Access Key", fontSize = AppDimens.AppBarTitleFontSize.sp) },
                navigationIcon = { TextButton(onClick = onBack) { Text("\u2190") } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when {
                loading -> CircularProgressIndicator()
                !available || words.isNullOrBlank() ->
                    Text("Access key is not available on this device.")
                else -> {
                    val phrase = words.orEmpty()
                    Text(phrase, style = MaterialTheme.typography.bodyLarge)
                    OutlinedButton(
                        onClick = {
                            val clipboard =
                                context.getSystemService(Context.CLIPBOARD_SERVICE)
                                    as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("Access key", phrase))
                            scope.launch { snackbarHostState.showSnackbar("Copied to clipboard") }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Copy")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
                title = {
                    Text("Change key password", fontSize = AppDimens.AppBarTitleFontSize.sp)
                },
                navigationIcon = { TextButton(onClick = onBack) { Text("\u2190") } },
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = password,
                onValueChange = {
                    password = it
                    message = null
                },
                label = { Text("Enter key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = confirm,
                onValueChange = {
                    confirm = it
                    message = null
                },
                label = { Text("Confirm password") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            passwordRules(password).forEach { (label, met) -> RuleCheckRow(label, met) }
            message?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(
                onClick = {
                    if (password != confirm) {
                        message = "Passwords do not match."
                        return@Button
                    }
                    if (passwordRules(password).any { !it.second }) {
                        message = "The password does not meet the rules above."
                        return@Button
                    }
                    scope.launch {
                        busy = true
                        message = null
                        runCatching { client.changePasswordKey(password) }
                            .onSuccess { ok ->
                                if (ok) onBack() else message = "Could not change the password."
                            }
                            .onFailure {
                                if (it is CancellationException) throw it
                                message = it.message ?: "request failed"
                            }
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Submit")
            }
            if (busy)
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

@Composable
private fun RuleCheckRow(label: String, satisfied: Boolean) {
    Text(
        text = "${if (satisfied) "\u2713" else "\u2022"} $label",
        color =
            if (satisfied) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

private fun formatStorage(bytes: Long): String {
    if (bytes < 1024L) return "$bytes bytes"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.2f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
