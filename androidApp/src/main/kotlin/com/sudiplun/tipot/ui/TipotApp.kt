package com.sudiplun.tipot.ui

import android.content.Context
import android.graphics.Color
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.sudiplun.tipot.BuildConfig
import com.sudiplun.tipot.core.CoreClient
import com.sudiplun.tipot.core.Device
import com.sudiplun.tipot.core.OnboardingStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val NAVIGATION_SCRIM_LIGHT = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
private val NAVIGATION_SCRIM_DARK = Color.argb(0x80, 0x1B, 0x1B, 0x1B)

@Composable
fun TipotApp(coreError: String?) {
    val client = remember { CoreClient() }
    val density = LocalDensity.current
    var settings by remember { mutableStateOf(AppSettings()) }
    var step by remember { mutableStateOf<OnboardingStep?>(null) }
    var screen by remember { mutableStateOf("home") }
    var loading by remember { mutableStateOf(true) }
    var reload by remember { mutableIntStateOf(0) }
    var accountFlowOpen by rememberSaveable { mutableStateOf(false) }
    var stepError by remember { mutableStateOf<String?>(null) }
    var stepLoading by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf(false) }
    var settingsLoaded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var legacyPinAsked by remember { mutableStateOf(false) }
    var legacyPinDialog by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        stepLoading = true
        coroutineScope {
            launch {
                do {
                    runCatching { settings = loadSettings(client) }
                        .onSuccess { settingsLoaded = true }
                        .onFailure { delay(500) }
                } while (!settingsLoaded)
            }
            launch {
                runCatching { client.step() }
                    .onSuccess {
                        step = it
                        stepError = null
                    }
                    .onFailure {
                        if (it is CancellationException) throw it
                        stepError = friendlyError(it.message ?: "Could not load your account.")
                    }
            }
        }
        stepLoading = false
        loading = false
    }

    val darkMode =
        when (settings.theme) {
            "dark" -> true
            "light" -> false
            else -> isSystemInDarkTheme()
        }
    val activity = context as? ComponentActivity
    val locked = settings.appLock && !AppLock.unlocked
    LaunchedEffect(AppLock.unlocked, settings.pinLock, settings.localAuth) {
        if (!AppLock.unlocked) {
            legacyPinAsked = false
            legacyPinDialog = false
        } else if (!legacyPinAsked && !settings.pinLock && settings.localAuth) {
            legacyPinAsked = true
            legacyPinDialog = true
        }
    }
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) AppLock.left()
            if (event == Lifecycle.Event.ON_START) AppLock.returned()
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(settings.appLock) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity?.setRecentsScreenshotEnabled(!settings.appLock)
        }
    }
    LaunchedEffect(locked, settingsLoaded) { if (settingsLoaded && !locked) opened = true }
    LaunchedEffect(darkMode) {
        activity?.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkMode },
            navigationBarStyle =
                SystemBarStyle.auto(NAVIGATION_SCRIM_LIGHT, NAVIGATION_SCRIM_DARK) { darkMode },
        )
    }
    val accountReady = step?.kind == "ready"

    CompositionLocalProvider(
        LocalDensity provides Density(density.density, settings.fontScale.toFloat())
    ) {
        TipotTheme(darkMode = darkMode, amoled = settings.amoled) {
            Surface(
                modifier = Modifier.fillMaxSize().alpha(if (locked && opened) 0f else 1f),
                color = MaterialTheme.colorScheme.background,
            ) {
                when {
                    coreError != null -> MessageScreen("Core error", coreError)
                    loading || !opened ->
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
                            signedIn = step != null && step?.kind != "signed_out",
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
                            onAccountChanged = { reload++ },
                        )
                }
            }
            if (accountFlowOpen && coreError == null) {
                Dialog(
                    onDismissRequest = {
                        accountFlowOpen = false
                        reload++
                    },
                    properties = DialogProperties(usePlatformDefaultWidth = false),
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        AccountFlow(
                            client = client,
                            step = step,
                            error = stepError,
                            loading = stepLoading,
                            onChanged = { reload++ },
                            onClose = {
                                accountFlowOpen = false
                                reload++
                            },
                        )
                    }
                }
            }
            if (settingsLoaded && locked && coreError == null) {
                LockScreen(
                    client = client,
                    pinLock = settings.pinLock,
                    localAuth = settings.localAuth,
                    signedIn = step != null && step?.kind != "signed_out",
                    onSignedOut = {
                        screen = "home"
                        accountFlowOpen = false
                        reload++
                    },
                )
            }
            if (settingsLoaded && legacyPinDialog && coreError == null) {
                SetPinDialog(
                    client = client,
                    signedIn = step != null && step?.kind != "signed_out",
                    onDismiss = { legacyPinDialog = false },
                    onDone = {
                        legacyPinDialog = false
                        scope.launch {
                            runCatching {
                                if (settings.localAuth && !hasBiometrics(context)) {
                                    saveSetting(client, "local_auth", null)
                                }
                                settings = loadSettings(client)
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun AccountFlow(
    client: CoreClient,
    step: OnboardingStep?,
    error: String?,
    loading: Boolean,
    onChanged: () -> Unit,
    onClose: () -> Unit,
) {
    if (error != null) {
        AccountScaffold("Account", onClose = onClose) {
            Text(error, color = MaterialTheme.colorScheme.error)
            Button(onClick = onChanged, enabled = !loading, modifier = Modifier.fillMaxWidth()) {
                Text("Retry")
            }
            Progress(loading, "Please wait")
        }
        return
    }
    when (step?.kind) {
        null -> AccountMessage()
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
    val option = GetSignInWithGoogleOption.Builder(serverClientId).build()
    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
    val result = CredentialManager.create(appContext).getCredential(appContext, request)
    return GoogleIdTokenCredential.createFrom(result.credential.data).idToken
}

@Composable
private fun SignedOutScreen(client: CoreClient, onClose: () -> Unit, onDone: () -> Unit) {
    val appContext = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by rememberSaveable { mutableStateOf("signin") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var info by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val previous = runCatching { client.email() }.getOrDefault("")
        if (previous.isNotBlank() && email.isBlank() && mode == "signin") {
            email = previous
            info =
                "Your session has expired. Sign in again to keep syncing. " +
                    "Changes waiting to sync are kept. " +
                    "Signing in with a different account replaces the notes on this device."
            return@LaunchedEffect
        }
        val kept = runCatching { client.keptEmail() }.getOrDefault("")
        if (kept.isNotBlank() && email.isBlank() && mode == "signin") {
            email = kept
            info =
                "The notes on this phone belong to $kept. Sign in to that account to sync them " +
                    "again. Signing in with a different account removes them."
        }
    }

    fun showMode(next: String) {
        mode = next
        token = ""
        message = null
        info = null
    }

    fun sendCode(reset: Boolean) {
        if (busy) return
        scope.launch {
            busy = true
            message = null
            runCatching {
                    if (reset) client.sendPasswordResetOtp(email.trim())
                    else client.resendSignUpOtp(email.trim())
                }
                .onSuccess { outcome ->
                    if (outcome.kind == "success") {
                        info = "A new code was sent to ${email.trim()}"
                    } else {
                        message = authMessage(outcome)
                    }
                }
                .onFailure {
                    if (it is CancellationException) throw it
                    message = it.message ?: "request failed"
                }
            busy = false
        }
    }

    BackHandler(enabled = mode != "signin" && mode != "resetPassword") {
        if (!busy) showMode("signin")
    }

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
                                                else message = authMessage(outcome)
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
                                                when (error) {
                                                    is NoCredentialException ->
                                                        "No Google account was found on this " +
                                                            "device. Add one in system settings " +
                                                            "or sign in with your email."
                                                    is GetCredentialException ->
                                                        "Google sign-in failed: " +
                                                            (error.errorMessage ?: error.type)
                                                    else -> error.message ?: "Google sign-in failed"
                                                }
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
                        val signingIn = mode == "signin"
                        scope.launch {
                            busy = true
                            message = null
                            var unconfirmed = false
                            runCatching {
                                    if (signingIn) client.signIn(email.trim(), password)
                                    else client.signUp(email.trim(), password)
                                }
                                .onSuccess { outcome ->
                                    when (outcome.kind) {
                                        "success" -> onDone()
                                        "confirmation_required" -> {
                                            showMode("otp")
                                            info = "Enter the code sent to ${email.trim()}"
                                        }
                                        else ->
                                            if (
                                                signingIn &&
                                                    outcome.reason
                                                        .orEmpty()
                                                        .contains("not confirmed", true)
                                            ) {
                                                unconfirmed = true
                                            } else {
                                                message = authMessage(outcome)
                                            }
                                    }
                                }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    message = it.message ?: "request failed"
                                }
                            busy = false
                            if (unconfirmed) {
                                showMode("otp")
                                info = "Confirm your email to finish creating your account."
                                sendCode(false)
                            }
                        }
                    },
                    enabled = !busy && email.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (mode == "signin") "Sign in" else "Create account")
                }
                Progress(busy, "Processing")
                TextButton(
                    onClick = { showMode(if (mode == "signin") "signup" else "signin") },
                    enabled = !busy,
                ) {
                    Text(
                        if (mode == "signin") "Create a new account"
                        else "I already have an account"
                    )
                }
                if (mode == "signin") {
                    TextButton(onClick = { showMode("forgot") }, enabled = !busy) {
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
                                    else message = authMessage(outcome)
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
                TextButton(onClick = { sendCode(false) }, enabled = !busy) { Text("Resend code") }
                TextButton(onClick = { showMode("signin") }, enabled = !busy) { Text("Cancel") }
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
                                        showMode("resetOtp")
                                        info = "Enter the code sent to ${email.trim()}"
                                    } else {
                                        message = authMessage(outcome)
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
                TextButton(onClick = { showMode("signin") }, enabled = !busy) { Text("Cancel") }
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
                                        password = ""
                                        confirm = ""
                                        showMode("resetPassword")
                                    } else {
                                        message = authMessage(outcome)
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
                TextButton(onClick = { sendCode(true) }, enabled = !busy) { Text("Resend code") }
                TextButton(onClick = { showMode("signin") }, enabled = !busy) { Text("Cancel") }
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
                                        password = ""
                                        confirm = ""
                                        showMode("signin")
                                        onDone()
                                    } else {
                                        message = authMessage(outcome)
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
    var devices by remember { mutableStateOf<List<Device>>(emptyList()) }
    var pending by remember { mutableStateOf<Device?>(null) }

    suspend fun loadDevices() {
        runCatching { client.devices() }
            .onSuccess { list -> devices = list.filter { it.status == 1 } }
            .onFailure {
                if (it is CancellationException) throw it
                message = friendlyError(it.message ?: "Could not load your devices.")
            }
    }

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
                                "device_limit_exceeded" -> {
                                    message = authMessage(outcome)
                                    loadDevices()
                                }
                                else -> message = authMessage(outcome)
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
        devices.forEach { device ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(device.title.ifBlank { "Device" }, modifier = Modifier.weight(1f))
                TextButton(onClick = { pending = device }, enabled = !busy) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    pending?.let { target ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Remove device") },
            text = {
                Text(
                    "${target.title.ifBlank { "This device" }} will stop syncing with your account."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pending = null
                        scope.launch {
                            busy = true
                            message = null
                            runCatching { client.disableDevice(target.id) }
                                .onSuccess { ok ->
                                    if (ok) loadDevices()
                                    else message = "Could not remove the device. Try again."
                                }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    message = friendlyError(it.message ?: "request failed")
                                }
                            busy = false
                        }
                    }
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } },
        )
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

    suspend fun keyCreationFailed(reason: String) {
        val kind = runCatching { client.step().kind }.getOrNull()
        if (kind != null && kind != "choose_key_type") onDone() else message = reason
    }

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
                        if (passwordRules(password).any { !it.second }) {
                            message = "The password does not meet the rules above."
                            return@Button
                        }
                        scope.launch {
                            busy = true
                            message = null
                            runCatching { client.createPasswordKey(password) }
                                .onSuccess { ok ->
                                    if (ok) onDone()
                                    else keyCreationFailed("Could not create the password key.")
                                }
                                .onFailure {
                                    if (it is CancellationException) throw it
                                    keyCreationFailed(it.message ?: "request failed")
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
                                    keyCreationFailed(it.message ?: "request failed")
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
            if (passwordMode)
                "Enter the password that protects your encryption key. " +
                    "It can be different from your sign-in password."
            else "Enter your 24 access key words.",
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
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                    ),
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
                            else if (passwordMode)
                                message = "This password is not correct. Try again."
                            else message = "These words are not correct. Check them and try again."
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
