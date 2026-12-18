package com.sudiplun.tipot.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.sudiplun.tipot.core.CoreClient
import com.sudiplun.tipot.core.OnboardingStep
import kotlinx.coroutines.launch

@Composable
fun TipotApp(coreError: String?) {
    val client = remember { CoreClient() }
    val density = LocalDensity.current
    var settings by remember { mutableStateOf(AppSettings()) }
    var step by remember { mutableStateOf<OnboardingStep?>(null) }
    var screen by remember { mutableStateOf("home") }
    var loadError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        loading = true
        loadError = null
        runCatching { client.step() }
            .onSuccess { step = it }
            .onFailure { loadError = it.message ?: "cannot reach core" }
        runCatching { settings = loadSettings(client) }
        loading = false
    }

    val darkMode =
        when (settings.theme) {
            "dark" -> true
            "light" -> false
            else -> isSystemInDarkTheme()
        }
    val colors =
        if (darkMode) {
            darkColorScheme(
                background = if (settings.amoled) Color.Black else Color(0xFF141218),
                surface = if (settings.amoled) Color.Black else Color(0xFF141218),
            )
        } else {
            lightColorScheme()
        }

    CompositionLocalProvider(
        LocalDensity provides Density(density.density, settings.fontScale.toFloat())
    ) {
        MaterialTheme(colorScheme = colors) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background,
            ) {
                val currentStep = step
                when {
                    coreError != null -> MessageScreen("Core error", coreError)
                    loading && currentStep == null ->
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator()
                        }
                    loadError != null && currentStep == null ->
                        Column(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                "Cannot reach the core",
                                style = MaterialTheme.typography.headlineSmall,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(loadError.orEmpty())
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = { reload++ }) { Text("Retry") }
                        }
                    currentStep == null -> CircularProgressIndicator()
                    currentStep.kind == "signed_out" ->
                        SignedOutScreen(client) {
                            screen = "home"
                            reload++
                        }
                    currentStep.kind == "register_device" ->
                        RegisterDeviceScreen(client) { reload++ }
                    currentStep.kind == "choose_key_type" ->
                        ChooseKeyTypeScreen(client) { reload++ }
                    currentStep.kind == "unlock_password" ||
                        currentStep.kind == "unlock_access_key" ->
                        UnlockScreen(client, currentStep) { reload++ }
                    else ->
                        when (screen) {
                            "settings" ->
                                SettingsScreen(
                                    client = client,
                                    settings = settings,
                                    darkMode = darkMode,
                                    timeFormatForDisplay = settings.timeFormat,
                                    onChanged = { settings = it },
                                    onDismiss = { screen = "home" },
                                )
                            "account" ->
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
                                    onOpenSettings = { screen = "settings" },
                                    onOpenAccount = { screen = "account" },
                                )
                        }
                }
            }
        }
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

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    password: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        visualTransformation =
            if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else KeyboardType.Text
            ),
    )
}

@Composable
private fun SignedOutScreen(client: CoreClient, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf("signin") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = "Tipot", style = MaterialTheme.typography.headlineMedium)
        Text(text = "Encrypted notes and tasks", style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.height(24.dp))

        when (mode) {
            "signin",
            "signup" -> {
                AuthField(email, { email = it }, "Email")
                Spacer(modifier = Modifier.height(12.dp))
                AuthField(password, { password = it }, "Password", password = true)
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = {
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
                                .onFailure { message = it.message ?: "request failed" }
                            busy = false
                        }
                    },
                    enabled = !busy && email.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (mode == "signin") "Sign in" else "Create account")
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        mode = if (mode == "signin") "signup" else "signin"
                        message = null
                        info = null
                    },
                    modifier = Modifier.fillMaxWidth(),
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
                info?.let {
                    Text(text = it, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                }
                AuthField(token, { token = it }, "Code")
                Spacer(modifier = Modifier.height(16.dp))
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
                                .onFailure { message = it.message ?: "request failed" }
                            busy = false
                        }
                    },
                    enabled = !busy && token.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Verify")
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            runCatching { client.resendSignUpOtp(email.trim()) }
                                .onSuccess { message = "Code sent again" }
                                .onFailure { message = it.message }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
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
                    Text("Back")
                }
            }
            "forgot" -> {
                Text("Reset password", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                AuthField(email, { email = it }, "Email")
                Spacer(modifier = Modifier.height(16.dp))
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
                                .onFailure { message = it.message ?: "request failed" }
                            busy = false
                        }
                    },
                    enabled = !busy && email.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Send reset code")
                }
                TextButton(
                    onClick = {
                        mode = "signin"
                        message = null
                    },
                    enabled = !busy,
                ) {
                    Text("Back")
                }
            }
            "resetOtp" -> {
                info?.let {
                    Text(text = it, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(8.dp))
                }
                AuthField(token, { token = it }, "Code")
                Spacer(modifier = Modifier.height(16.dp))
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
                                .onFailure { message = it.message ?: "request failed" }
                            busy = false
                        }
                    },
                    enabled = !busy && token.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Verify code")
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            runCatching { client.sendPasswordResetOtp(email.trim()) }
                                .onSuccess { message = "Code sent again" }
                                .onFailure { message = it.message }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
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
                    Text("Back")
                }
            }
            "resetPassword" -> {
                AuthField(password, { password = it }, "New password", password = true)
                Spacer(modifier = Modifier.height(12.dp))
                AuthField(confirm, { confirm = it }, "Confirm password", password = true)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "At least 10 characters with upper case, lower case, a digit and a symbol.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (password != confirm && confirm.isNotEmpty()) {
                    Text("Passwords do not match.", color = MaterialTheme.colorScheme.error)
                }
                Spacer(modifier = Modifier.height(16.dp))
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
                                .onSuccess { ok ->
                                    if (ok) {
                                        mode = "signin"
                                        password = ""
                                        confirm = ""
                                        token = ""
                                        message = null
                                        info = "Password updated. Sign in."
                                    } else {
                                        message = "Could not update password."
                                    }
                                }
                                .onFailure { message = it.message ?: "request failed" }
                            busy = false
                        }
                    },
                    enabled = !busy && password.isNotBlank() && confirm.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Set new password")
                }
                TextButton(
                    onClick = {
                        mode = "signin"
                        message = null
                    },
                    enabled = !busy,
                ) {
                    Text("Back")
                }
            }
        }
        info
            ?.takeIf { mode == "signin" }
            ?.let {
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = it, style = MaterialTheme.typography.bodyMedium)
            }
        message?.let {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun RegisterDeviceScreen(client: CoreClient, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(Build.MODEL ?: "Android device") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = "Register device", style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Give this device a name so you can manage it later.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(modifier = Modifier.height(16.dp))
        AuthField(title, { title = it }, "Device name")
        Spacer(modifier = Modifier.height(16.dp))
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
                        .onFailure { message = it.message ?: "request failed" }
                    busy = false
                }
            },
            enabled = !busy && title.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Register this device")
        }
        message?.let {
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = it, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun ChooseKeyTypeScreen(client: CoreClient, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var words by remember { mutableStateOf<String?>(null) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val savedWords = words
    if (savedWords != null) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(text = "Your access key", style = MaterialTheme.typography.headlineSmall)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Write down these 24 words. They cannot be shown again.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = savedWords,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(16.dp),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
                Text("I saved my access key")
            }
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = "Protect your master key", style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Choose how this account unlocks your encrypted notes on new devices.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(modifier = Modifier.height(24.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(text = "Access key", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "24 words. Keep them offline.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(modifier = Modifier.height(12.dp))
                FilledTonalButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = null
                            runCatching { client.createAccessKey() }
                                .onSuccess { words = it }
                                .onFailure { message = it.message ?: "request failed" }
                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Create access key")
                }
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(text = "Password", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                AuthField(password, { password = it }, "Password", password = true)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text =
                        "At least 10 characters with upper case, lower case, a digit and a symbol.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(modifier = Modifier.height(12.dp))
                FilledTonalButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = null
                            runCatching { client.createPasswordKey(password) }
                                .onSuccess { ok ->
                                    if (ok) onDone()
                                    else message = "Could not create the password key"
                                }
                                .onFailure { message = it.message ?: "request failed" }
                            busy = false
                        }
                    },
                    enabled = !busy && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Create password key")
                }
            }
        }
        message?.let {
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = it, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun UnlockScreen(client: CoreClient, step: OnboardingStep, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val keys = step.keys
    val passwordMode = step.kind == "unlock_password"
    var secret by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = if (passwordMode) "Unlock with password" else "Unlock with access key",
            style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text =
                if (passwordMode) "Enter your account password."
                else "Enter your 24 access key words.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(modifier = Modifier.height(16.dp))
        if (passwordMode) {
            AuthField(secret, { secret = it }, "Password", password = true)
        } else {
            OutlinedTextField(
                value = secret,
                onValueChange = { secret = it },
                label = { Text("Access key words") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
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
                        .onFailure { message = it.message ?: "request failed" }
                    busy = false
                }
            },
            enabled = !busy && secret.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Unlock")
        }
        message?.let {
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = it, color = MaterialTheme.colorScheme.error)
        }
    }
}
