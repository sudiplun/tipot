package com.sudiplun.notes.account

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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sudiplun.notes.auth.KeyType
import com.sudiplun.notes.auth.PasswordRules
import com.sudiplun.notes.auth.PlanStatus
import com.sudiplun.notes.auth.RegisteredDevice
import com.sudiplun.notes.core.formatDateTime
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.accessKeyTitle
import com.sudiplun.notes.resources.accountMenuItemLabel
import com.sudiplun.notes.resources.cancelButtonLabel
import com.sudiplun.notes.resources.cannotRemoveThisDeviceMessage
import com.sudiplun.notes.resources.changeKeyPasswordLabel
import com.sudiplun.notes.resources.confirmPasswordLabel
import com.sudiplun.notes.resources.confirmRemoveDeviceContent
import com.sudiplun.notes.resources.confirmRemoveTitle
import com.sudiplun.notes.resources.copiedToClipboard
import com.sudiplun.notes.resources.copyLabel
import com.sudiplun.notes.resources.couldNotFetchDetailsMessage
import com.sudiplun.notes.resources.deleteGroupButtonLabel
import com.sudiplun.notes.resources.deviceDisabledMessage
import com.sudiplun.notes.resources.disabledLabel
import com.sudiplun.notes.resources.enabledLabel
import com.sudiplun.notes.resources.enterKeyLabel
import com.sudiplun.notes.resources.manageDevicesLabel
import com.sudiplun.notes.resources.noDevicesFoundMessage
import com.sudiplun.notes.resources.okButtonLabel
import com.sudiplun.notes.resources.passwordExample1
import com.sudiplun.notes.resources.passwordExample2
import com.sudiplun.notes.resources.passwordExample3
import com.sudiplun.notes.resources.passwordExample4
import com.sudiplun.notes.resources.planExpiredRenewLabel
import com.sudiplun.notes.resources.pleaseTryAgain
import com.sudiplun.notes.resources.registeredDevicesTitle
import com.sudiplun.notes.resources.retryButtonLabel
import com.sudiplun.notes.resources.ruleLowercaseLetter
import com.sudiplun.notes.resources.ruleMinTenCharacters
import com.sudiplun.notes.resources.ruleNumericLetter
import com.sudiplun.notes.resources.ruleSpecialCharacter
import com.sudiplun.notes.resources.ruleUppercaseLetter
import com.sudiplun.notes.resources.signOutButtonLabel
import com.sudiplun.notes.resources.signedInAsLabel
import com.sudiplun.notes.resources.storageBytesFormat
import com.sudiplun.notes.resources.storageGigabytesFormat
import com.sudiplun.notes.resources.storageKilobytesFormat
import com.sudiplun.notes.resources.storageMegabytesFormat
import com.sudiplun.notes.resources.storageUsageLabel
import com.sudiplun.notes.resources.storageUsedTotalFormat
import com.sudiplun.notes.resources.submitLabel
import com.sudiplun.notes.resources.subscribeLabel
import com.sudiplun.notes.resources.viewAccessKeyLabel
import kotlin.math.roundToLong
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private enum class AccountSubScreen {
    Overview,
    Devices,
    ViewAccessKey,
    ChangeKeyPassword,
}

@Composable
fun AccountStatusDialog(
    controller: AccountController,
    timeFormat: String,
    onSignOut: () -> Unit,
    onDismiss: () -> Unit,
) {
    var screen by remember { mutableStateOf(AccountSubScreen.Overview) }

    Dialog(
        onDismissRequest = {
            if (screen == AccountSubScreen.Overview) onDismiss()
            else screen = AccountSubScreen.Overview
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        when (screen) {
            AccountSubScreen.Overview ->
                AccountOverviewScreen(
                    controller = controller,
                    onManageDevices = { screen = AccountSubScreen.Devices },
                    onViewAccessKey = { screen = AccountSubScreen.ViewAccessKey },
                    onChangeKeyPassword = { screen = AccountSubScreen.ChangeKeyPassword },
                    onSignOut = {
                        onDismiss()
                        onSignOut()
                    },
                    onBack = onDismiss,
                )
            AccountSubScreen.Devices ->
                RegisteredDevicesScreen(
                    controller = controller,
                    timeFormat = timeFormat,
                    onBack = { screen = AccountSubScreen.Overview },
                )
            AccountSubScreen.ViewAccessKey ->
                ViewAccessKeyScreen(
                    controller = controller,
                    onBack = { screen = AccountSubScreen.Overview },
                )
            AccountSubScreen.ChangeKeyPassword ->
                ChangeKeyPasswordScreen(
                    controller = controller,
                    onBack = { screen = AccountSubScreen.Overview },
                )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountOverviewScreen(
    controller: AccountController,
    onManageDevices: () -> Unit,
    onViewAccessKey: () -> Unit,
    onChangeKeyPassword: () -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf<String?>(null) }
    var planStatus by remember { mutableStateOf<PlanStatus?>(null) }

    fun reload() {
        loading = true
        failed = false
        scope.launch {
            val (status, loadedEmail) = controller.loadPlanStatus()
            planStatus = status
            email = loadedEmail
            failed = status == null
            loading = false
        }
    }

    LaunchedEffect(controller) { reload() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.accountMenuItemLabel)) },
                navigationIcon = { TextButton(onClick = onBack) { Text("←") } },
            )
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            when {
                loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                failed ->
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(stringResource(Res.string.couldNotFetchDetailsMessage))
                        Button(onClick = ::reload) {
                            Text(stringResource(Res.string.retryButtonLabel))
                        }
                    }
                else -> {
                    val status = planStatus
                    Column(modifier = Modifier.fillMaxSize()) {
                        Text(
                            stringResource(Res.string.signedInAsLabel),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            email.orEmpty(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

                        if (status != null && status.hasPlan) {
                            Text(
                                stringResource(Res.string.storageUsageLabel),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(Modifier.height(8.dp))
                            val ratio =
                                if (status.totalStorageBytes > 0) {
                                    (status.usedStorageBytes.toFloat() /
                                            status.totalStorageBytes.toFloat())
                                        .coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                            LinearProgressIndicator(
                                progress = { ratio },
                                modifier = Modifier.fillMaxWidth().height(10.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                stringResource(
                                    Res.string.storageUsedTotalFormat,
                                    formatStorageSize(status.usedStorageBytes),
                                    formatStorageSize(status.totalStorageBytes),
                                ),
                                fontWeight = FontWeight.Bold,
                            )
                        } else {
                            ListItem(
                                headlineContent = {
                                    Text(stringResource(Res.string.subscribeLabel))
                                }
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

                        if (status != null && status.planExpired) {
                            ListItem(
                                headlineContent = {
                                    Text(
                                        stringResource(Res.string.planExpiredRenewLabel),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            )
                            HorizontalDivider()
                        }

                        ListItem(
                            headlineContent = {
                                Text(stringResource(Res.string.manageDevicesLabel))
                            },
                            trailingContent = { Text("›") },
                            modifier = Modifier.clickable(onClick = onManageDevices),
                        )
                        HorizontalDivider()

                        if (status?.keyType != null) {
                            ListItem(
                                headlineContent = {
                                    Text(
                                        stringResource(
                                            if (status.keyType == KeyType.ACCESS_KEY) {
                                                Res.string.viewAccessKeyLabel
                                            } else {
                                                Res.string.changeKeyPasswordLabel
                                            }
                                        )
                                    )
                                },
                                trailingContent = { Text("›") },
                                modifier =
                                    Modifier.clickable {
                                        if (status.keyType == KeyType.ACCESS_KEY) {
                                            onViewAccessKey()
                                        } else {
                                            onChangeKeyPassword()
                                        }
                                    },
                            )
                            HorizontalDivider()
                        }

                        ListItem(
                            headlineContent = {
                                Text(
                                    stringResource(Res.string.signOutButtonLabel),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            modifier = Modifier.clickable(onClick = onSignOut),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegisteredDevicesScreen(
    controller: AccountController,
    timeFormat: String = "12",
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var loading by remember { mutableStateOf(true) }
    var devices by remember { mutableStateOf<List<RegisteredDevice>>(emptyList()) }
    var currentDeviceId by remember { mutableStateOf<String?>(null) }
    var pendingRemove by remember { mutableStateOf<RegisteredDevice?>(null) }

    val cannotRemoveMessage = stringResource(Res.string.cannotRemoveThisDeviceMessage)
    val disabledMessage = stringResource(Res.string.deviceDisabledMessage)
    val tryAgainMessage = stringResource(Res.string.pleaseTryAgain)

    fun reload() {
        loading = true
        scope.launch {
            val (loaded, currentId) = controller.loadDevices()
            devices = loaded
            currentDeviceId = currentId
            loading = false
        }
    }

    LaunchedEffect(controller) { reload() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.registeredDevicesTitle)) },
                navigationIcon = { TextButton(onClick = onBack) { Text("←") } },
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                devices.isEmpty() ->
                    Text(
                        stringResource(Res.string.noDevicesFoundMessage),
                        modifier = Modifier.align(Alignment.Center),
                    )
                else ->
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(devices, key = { it.id }) { device ->
                            val enabled = device.status == 1
                            ListItem(
                                headlineContent = { Text(device.title) },
                                supportingContent = {
                                    Text(formatDateTime(device.lastAt, timeFormat))
                                },
                                trailingContent = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            stringResource(
                                                if (enabled) Res.string.enabledLabel
                                                else Res.string.disabledLabel
                                            ),
                                            color =
                                                if (enabled) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.error
                                                },
                                        )
                                        if (enabled) {
                                            TextButton(
                                                onClick = {
                                                    if (device.id == currentDeviceId) {
                                                        scope.launch {
                                                            snackbarHostState.showSnackbar(
                                                                cannotRemoveMessage
                                                            )
                                                        }
                                                    } else {
                                                        pendingRemove = device
                                                    }
                                                }
                                            ) {
                                                Text(
                                                    stringResource(
                                                        Res.string.deleteGroupButtonLabel
                                                    ),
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

    pendingRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text(stringResource(Res.string.confirmRemoveTitle)) },
            text = { Text(stringResource(Res.string.confirmRemoveDeviceContent)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRemove = null
                        loading = true
                        scope.launch {
                            val ok = controller.disableDevice(target.id)
                            if (ok) {
                                snackbarHostState.showSnackbar(disabledMessage)
                                reload()
                            } else {
                                loading = false
                                snackbarHostState.showSnackbar(tryAgainMessage)
                            }
                        }
                    }
                ) {
                    Text(
                        stringResource(Res.string.okButtonLabel),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) {
                    Text(stringResource(Res.string.cancelButtonLabel))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ViewAccessKeyScreen(controller: AccountController, onBack: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var words by remember { mutableStateOf<String?>(null) }
    val copiedMessage = stringResource(Res.string.copiedToClipboard)

    LaunchedEffect(controller) { words = controller.currentAccessKeyWords() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.accessKeyTitle)) },
                navigationIcon = { TextButton(onClick = onBack) { Text("←") } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val phrase = words
            if (phrase == null) {
                CircularProgressIndicator()
            } else {
                Text(phrase, style = MaterialTheme.typography.bodyLarge)
                OutlinedButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(phrase))
                        scope.launch { snackbarHostState.showSnackbar(copiedMessage) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(Res.string.copyLabel))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChangeKeyPasswordScreen(controller: AccountController, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<AccountError?>(null) }
    val examples =
        listOf(
            stringResource(Res.string.passwordExample1),
            stringResource(Res.string.passwordExample2),
            stringResource(Res.string.passwordExample3),
            stringResource(Res.string.passwordExample4),
        )
    val check = PasswordRules.check(password)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.changeKeyPasswordLabel)) },
                navigationIcon = { TextButton(onClick = onBack) { Text("←") } },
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
                    error = null
                },
                label = { Text(stringResource(Res.string.enterKeyLabel)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = confirmPassword,
                onValueChange = {
                    confirmPassword = it
                    error = null
                },
                label = { Text(stringResource(Res.string.confirmPasswordLabel)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            RuleCheckRow(stringResource(Res.string.ruleMinTenCharacters), check.longEnough)
            RuleCheckRow(stringResource(Res.string.ruleUppercaseLetter), check.hasUppercase)
            RuleCheckRow(stringResource(Res.string.ruleLowercaseLetter), check.hasLowercase)
            RuleCheckRow(stringResource(Res.string.ruleNumericLetter), check.hasDigit)
            RuleCheckRow(stringResource(Res.string.ruleSpecialCharacter), check.hasSpecial)
            error?.let {
                Text(
                    accountErrorText(it),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Button(
                onClick = {
                    busy = true
                    scope.launch {
                        val result =
                            controller.changePasswordKey(password, confirmPassword, examples)
                        busy = false
                        if (result == null) onBack() else error = result
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(Res.string.submitLabel))
            }
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}

@Composable
private fun RuleCheckRow(label: String, satisfied: Boolean) {
    Text(
        text = "${if (satisfied) "✓" else "•"} $label",
        color =
            if (satisfied) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun formatStorageSize(bytes: Long): String {
    if (bytes < 1024L) return stringResource(Res.string.storageBytesFormat, bytes.toString())
    val kb = bytes / 1024.0
    if (kb < 1024.0) return stringResource(Res.string.storageKilobytesFormat, formatTwoDecimals(kb))
    val mb = kb / 1024.0
    if (mb < 1024.0) return stringResource(Res.string.storageMegabytesFormat, formatTwoDecimals(mb))
    val gb = mb / 1024.0
    return stringResource(Res.string.storageGigabytesFormat, formatTwoDecimals(gb))
}

private fun formatTwoDecimals(value: Double): String {
    val hundredths = (value * 100.0).roundToLong()
    val whole = hundredths / 100L
    val frac = (hundredths % 100L).toString().padStart(2, '0')
    return "$whole.$frac"
}
