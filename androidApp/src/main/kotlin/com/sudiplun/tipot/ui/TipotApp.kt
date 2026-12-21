package com.sudiplun.tipot.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.sudiplun.tipot.BuildConfig
import com.sudiplun.tipot.core.CoreClient
import com.sudiplun.tipot.core.OnboardingStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

@Composable
fun TipotApp(coreError: String?) {
    val client = remember { CoreClient() }
    val density = LocalDensity.current
    var settings by remember { mutableStateOf(AppSettings()) }
    var step by remember { mutableStateOf<OnboardingStep?>(null) }
    var screen by remember { mutableStateOf("home") }
    var loading by remember { mutableStateOf(true) }
    var reload by remember { mutableIntStateOf(0) }
    var accountFlowOpen by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        coroutineScope {
            launch { runCatching { settings = loadSettings(client) } }
            launch { runCatching { step = client.step() } }
        }
        loading = false
    }

    val darkMode =
        when (settings.theme) {
            "dark" -> true
            "light" -> false
            else -> isSystemInDarkTheme()
        }
    val accountReady = step?.kind == "ready"

    CompositionLocalProvider(
        LocalDensity provides Density(density.density, settings.fontScale.toFloat())
    ) {
        TipotTheme(darkMode = darkMode, amoled = settings.amoled) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                when {
                    coreError != null -> MessageScreen("Core error", coreError)
                    loading ->
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator()
                        }
                    screen == "settings" ->
                        SettingsScreen(
                            client = client,
                            settings = settings,
                            darkMode = darkMode,
                            onChanged = { settings = it },
                            onDismiss = { screen = "home" },
                        )
                    screen == "account" ->
                        AccountScreen(
                            client = client,
                            timeFormat = settings.timeFormat,
                            onDismiss = { screen = "home" },
                            onSignedOut = {
                                screen = "home"
                                reload++
                            },
                        )
                    else ->
                        HomeScreen(
                            client = client,
                            settings = settings,
                            accountReady = accountReady,
                            onOpenSettings = { screen = "settings" },
                            onOpenAccount = {
                                if (accountReady) screen = "account"
                                else {
                                    accountFlowOpen = true
                                    reload++
                                }
                            },
                            onOpenAccountFlow = {
                                accountFlowOpen = true
                                reload++
                            },
                        )
                }
            }
            if (accountFlowOpen && coreError == null) {
                Dialog(
                    onDismissRequest = { accountFlowOpen = false },
                    properties = DialogProperties(usePlatformDefaultWidth = false),
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        AccountFlow(
                            client = client,
                            step = step,
                            onChanged = { reload++ },
                            onClose = {
                                accountFlowOpen = false
                                reload++
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountFlow(
    client: CoreClient,
    step: OnboardingStep?,
    onChanged: () -> Unit,
    onClose: () -> Unit,
) {
    when (step?.kind) {
        "register_device" -> RegisterDeviceScreen(client, onClose, onChanged)
        "choose_key_type" -> ChooseKeyTypeScreen(client, onClose, onChanged)
        "unlock_password",
        "unlock_access_key" -> UnlockScreen(client, step, onClose, onChanged)
        "ready" -> {
            LaunchedEffect(Unit) { onClose() }
            AccountMessage()
        }
        else -> SignedOutScreen(client, onClose, onChanged)
    }
}

@Composable
private fun MessageScreen(title: String, message: String) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = title, style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(12.dp))
        Text(text = message, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountScaffold(
    title: String,
    onClose: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, fontSize = AppDimens.AppBarTitleFontSize.sp) },
                navigationIcon = {
                    if (onClose != null) {
                        IconButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                        }
                    }
                },
            )
        }
    ) { padding ->
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun AccountMessage() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text("Loading", modifier = Modifier.padding(16.dp), textAlign = TextAlign.Center)
    }
}

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    password: Boolean = false,
    keyboardType: KeyboardType = if (password) KeyboardType.Password else KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        visualTransformation =
            if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    )
}

@Composable
private fun Progress(busy: Boolean, text: String) {
    if (!busy) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp))
        Text(text, modifier = Modifier.padding(start = 8.dp))
    }
}

private suspend fun googleIdToken(appContext: Context, serverClientId: String): String {
    val option =
        GetGoogleIdOption.Builder()
            .setServerClientId(serverClientId)
            .setFilterByAuthorizedAccounts(false)
            .setAutoSelectEnabled(false)
            .build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    val result = CredentialManager.create(appContext).getCredential(appContext, request)
    return GoogleIdTokenCredential.createFrom(result.credential.data).idToken
}

@Composable
private fun SignedOutScreen(client: CoreClient, onClose: () -> Unit, onDone: () -> Unit) {
    val appContext = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf("signin") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    val title =
        when (mode) {
            "signup" -> "Create account"
            "otp" -> "Verify code"
            "forgot" -> "Reset password"
            "resetOtp" -> "Verify code"
            "resetPassword" -> "New password"
            else -> "Sign in"
        }
    AccountScaffold(title, onClose = if (mode == "signin" || mode == "signup") onClose else null) {
        when (mode) {
            "signin",
            "signup" -> {
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                )
                AuthField(password, { password = it }, "Password", password = true)
                if (mode == "signup") {
                    AuthField(confirm, { confirm = it }, "Confirm password", password = true)
                    Text(
                        "At least 10 characters with upper case, lower case, a digit and a symbol.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                message = null
                                runCatching {
                                        googleIdToken(appContext, BuildConfig.GOOGLE_WEB_CLIENT_ID)
                                    }
                                    .onSuccess { idToken ->
                                        runCatching { client.signInWithGoogle(idToken) }
                                            .onSuccess { outcome ->
                                                if (outcome.kind == "success") onDone()
                                                else message = outcome.reason ?: outcome.kind
                                            }
                                            .onFailure {
                                                if (it is CancellationException) throw it
                                                message = it.message ?: "request failed"
                                            }
                                    }
                                    .onFailure { error ->
                                        if (error is CancellationException) throw error
                                        if (error !is GetCredentialCancellationException) {
                                            message =
                                                if (error is GetCredentialException)
                                                    "Google sign-in failed: ${error.type}"
                                                else error.message ?: "Google sign-in failed"
                                        }
                                    }
                                busy = false
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Continue with Google")
                    }
                }
                Button(
                    onClick = {
                        if (mode == "signup" && password != confirm) {
                            message = "Passwords do not match."
                            return@Button
                        }
                        scope.launch {
                            busy = true
                            message = null
                            runCatching {
                                    if (mode == "signin") client.signIn(email.trim(), password)
                                    else client.signUp(email.trim(), password)
                                }
                                .onSuccess { outcome ->
                                    when (outcome.kind) {
                                        "success" -> onDone()
                                        "confirmation_required" -> {
                                            mode = "otp"
                                            info = "Enter the code sent to ${email.trim()}"
                                        }
                                        else -> message = outcome.reason ?: outcome.kind
                                    }
                                }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    message = it.message ?: "request failed"
                                }
                            busy = false
                        }
                    },
                    enabled = !busy && email.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (mode == "signin") "Sign in" else "Create account")
                }
                Progress(busy, "Processing")
                TextButton(
                    onClick = {
                        mode = if (mode == "signin") "signup" else "signin"
                        message = null
                        info = null
                    },
                    enabled = !busy,
                ) {
                    Text(
                        if (mode == "signin") "Create a new account"
                        else "I already have an account"
                    )
                }
                if (mode == "signin") {
                    TextButton(
                        onClick = {
                            mode = "forgot"
                            message = null
                            info = null
                        },
                        enabled = !busy,
                    ) {
                        Text("Forgot password?")
                    }
                }
            }
            "otp" -> {
                info?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
                AuthField(token, { token = it }, "Code", keyboardType = KeyboardType.Number)
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = null
                            runCatching { client.verifyOtp(email.trim(), token.trim(), "SIGN_UP") }
                                .onSuccess { outcome ->
                                    if (outcome.kind == "success") onDone()
                                    else message = outcome.reason ?: outcome.kind
                                }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    message = it.message ?: "request failed"
                                }
                            busy = false
                        }
                    },
                    enabled = !busy && token.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Verify")
                }
                Progress(busy, "Processing")
                TextButton(
                    onClick = {
                        scope.launch {
                            runCatching { client.resendSignUpOtp(email.trim()) }
                                .onSuccess { message = "Code sent again" }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    message = it.message
                                }
                        }
                    },
                    enabled = !busy,
                ) {
                    Text("Resend code")
                }
                TextButton(
                    onClick = {
                        mode = "signin"
                        message = null
                    },
                    enabled = !busy,
                ) {
                    Text("Cancel")
                }
            }
            "forgot" -> {
                AuthField(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = null
                            runCatching { client.sendPasswordResetOtp(email.trim()) }
                                .onSuccess { outcome ->
                                    if (outcome.kind == "success") {
                                        mode = "resetOtp"
                                        info = "Enter the code sent to ${email.trim()}"
                                    } else {
                                        message = outcome.reason ?: outcome.kind
                                    }
                                }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    message = it.message ?: "request failed"
                                }
                            busy = false
                        }
                    },
                    enabled = !busy && email.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Send reset code")
                }
                Progress(busy, "Processing")
                TextButton(
                    onClick = {
                        mode = "signin"
                        message = null
                    },
                    enabled = !busy,
                ) {
                    Text("Cancel")
                }
            }
            "resetOtp" -> {
                info?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
                AuthField(token, { token = it }, "Code", keyboardType = KeyboardType.Number)
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = null
                            runCatching {
                                    client.verifyOtp(email.trim(), token.trim(), "PASSWORD_RESET")
                                }
                                .onSuccess { outcome ->
                                    if (outcome.kind == "success") {
                                        mode = "resetPassword"
                                        message = null
                                    } else {
                                        message = outcome.reason ?: outcome.kind
                                    }
                                }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    message = it.message ?: "request failed"
                                }
                            busy = false
                        }
                    },
                    enabled = !busy && token.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Verify code")
                }
                Progress(busy, "Processing")
                TextButton(
                    onClick = {
                        scope.launch {
                            runCatching { client.sendPasswordResetOtp(email.trim()) }
                                .onSuccess { message = "Code sent again" }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    message = it.message
                                }
                        }
                    },
                    enabled = !busy,
                ) {
                    Text("Resend code")
                }
                TextButton(
                    onClick = {
                        mode = "signin"
                        message = null
                    },
                    enabled = !busy,
                ) {
                    Text("Cancel")
                }
            }
            "resetPassword" -> {
                AuthField(password, { password = it }, "New password", password = true)
                AuthField(confirm, { confirm = it }, "Confirm password", password = true)
                Text(
                    "At least 10 characters with upper case, lower case, a digit and a symbol.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (password != confirm && confirm.isNotEmpty()) {
                    Text("Passwords do not match.", color = MaterialTheme.colorScheme.error)
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    onClick = {
                        if (password != confirm) {
                            message = "Passwords do not match."
                            return@Button
                        }
                        scope.launch {
                            busy = true
                            message = null
                            runCatching { client.updatePassword(password) }
                                .onSuccess { outcome ->
                                    if (outcome.kind == "success") {
                                        mode = "signin"
                                        password = ""
                                        confirm = ""
                                        token = ""
                                        message = null
                                        info = "Password updated. Sign in."
                                    } else {
                                        message = outcome.reason ?: "Could not update password."
                                    }
                                }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    message = it.message ?: "request failed"
                                }
                            busy = false
                        }
                    },
                    enabled = !busy && password.isNotBlank() && confirm.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Submit")
                }
                Progress(busy, "Processing")
            }
        }
        info
            ?.takeIf { mode == "signin" || mode == "resetPassword" }
            ?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun RegisterDeviceScreen(client: CoreClient, onClose: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(Build.MODEL ?: "Android device") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    AccountScaffold("Register device", onClose = onClose) {
        Text(
            "Give this device a name so you can manage it later.",
            style = MaterialTheme.typography.bodyMedium,
        )
        AuthField(title, { title = it }, "Device name")
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                scope.launch {
                    busy = true
                    message = null
                    runCatching { client.registerDevice(title.trim()) }
                        .onSuccess { outcome ->
                            when (outcome.kind) {
                                "success" -> onDone()
                                "device_limit_exceeded" ->
                                    message = "Device limit reached. Remove a device first."
                                else -> message = outcome.reason ?: outcome.kind
                            }
                        }
                        .onFailure {
                            if (it is CancellationException) throw it
                            message = it.message ?: "request failed"
                        }
                    busy = false
                }
            },
            enabled = !busy && title.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Continue")
        }
        Progress(busy, "Please wait")
    }
}

@Composable
private fun ChooseKeyTypeScreen(client: CoreClient, onClose: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var welcomed by remember { mutableStateOf(false) }
    var agreed by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf("") }
    var words by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    when {
        words != null ->
            AccountScaffold("Your access key", onClose = onClose) {
                Text(
                    "Write down these 24 words. They cannot be shown again.",
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    words.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { copyText(context, words.orEmpty()) }) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("Copy words")
                }
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Next") }
            }
        !welcomed ->
            AccountScaffold("Hello", onClose = onClose) {
                Text(
                    "Welcome to Tipot",
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "Tipot encrypts your notes before they reach the server.",
                    textAlign = TextAlign.Center,
                )
                Text("It is time to start encrypting your notes.", textAlign = TextAlign.Center)
                Button(onClick = { welcomed = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("Next")
                }
            }
        mode == "password" ->
            AccountScaffold("Encryption key", onClose = onClose) {
                Text("Create a password to protect your encryption key.")
                AuthField(password, { password = it }, "Password", password = true)
                AuthField(confirm, { confirm = it }, "Confirm password", password = true)
                Text(
                    "At least 10 characters with upper case, lower case, a digit and a symbol.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (password != confirm && confirm.isNotEmpty()) {
                    Text("Passwords do not match.", color = MaterialTheme.colorScheme.error)
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    onClick = {
                        if (password != confirm) {
                            message = "Passwords do not match."
                            return@Button
                        }
                        scope.launch {
                            busy = true
                            message = null
                            runCatching { client.createPasswordKey(password) }
                                .onSuccess { ok ->
                                    if (ok) onDone()
                                    else message = "Could not create the password key"
                                }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    message = it.message ?: "request failed"
                                }
                            busy = false
                        }
                    },
                    enabled = !busy && password.isNotBlank() && confirm.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Submit")
                }
                TextButton(
                    onClick = {
                        mode = ""
                        message = null
                    },
                    enabled = !busy,
                ) {
                    Text("Cancel")
                }
                Progress(busy, "Processing")
            }
        else ->
            AccountScaffold("Important", onClose = onClose) {
                Text("Select a key to protect your master key.", textAlign = TextAlign.Center)
                Text(
                    "You have two options. Choose one that fits you.",
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = agreed, onCheckedChange = { agreed = it })
                    Text(
                        "I understand that I will lose access if I lose my key.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(
                    onClick = {
                        if (!agreed) {
                            message = "Please acknowledge the warning."
                            return@Button
                        }
                        scope.launch {
                            busy = true
                            message = null
                            runCatching { client.createAccessKey() }
                                .onSuccess { words = it }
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
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Create key for me")
                        Text("Recommended", style = MaterialTheme.typography.labelSmall)
                    }
                }
                TextButton(
                    onClick = {
                        if (!agreed) {
                            message = "Please acknowledge the warning."
                            return@TextButton
                        }
                        mode = "password"
                        message = null
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Create key myself")
                }
                Progress(busy, "Please wait")
            }
    }
}

@Composable
private fun UnlockScreen(
    client: CoreClient,
    step: OnboardingStep,
    onClose: () -> Unit,
    onDone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val keys = step.keys
    val passwordMode = step.kind == "unlock_password"
    var secret by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    AccountScaffold(if (passwordMode) "Unlock password" else "Access key", onClose = onClose) {
        Text(
            if (passwordMode) "Enter your account password." else "Enter your 24 access key words.",
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (passwordMode) {
            AuthField(secret, { secret = it }, "Password", password = true)
        } else {
            OutlinedTextField(
                value = secret,
                onValueChange = { secret = it },
                label = { Text("Enter your 24 word phrase") },
                placeholder = { Text("Enter your recovery phrase here") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            onClick = {
                if (keys == null) {
                    message = "Missing server keys"
                    return@Button
                }
                scope.launch {
                    busy = true
                    message = null
                    runCatching {
                            if (passwordMode) client.unlockWithPassword(secret, keys)
                            else client.unlockWithAccessKey(secret.trim(), keys)
                        }
                        .onSuccess { ok ->
                            if (ok) onDone()
                            else message = "Unlock failed. Check your secret and try again."
                        }
                        .onFailure {
                            if (it is CancellationException) throw it
                            message = it.message ?: "request failed"
                        }
                    busy = false
                }
            },
            enabled = !busy && secret.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Submit")
        }
        Progress(busy, "Processing")
    }
}
