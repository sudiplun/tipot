package com.sudiplun.tipot.ui

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.withResumed
import com.sudiplun.tipot.core.CoreClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val LOCK_AFTER_MILLIS = 30_000L

object AppLock {
    var unlocked by mutableStateOf(false)
        private set

    private var leftAt = 0L

    fun unlock() {
        unlocked = true
    }

    fun lock() {
        unlocked = false
    }

    fun left() {
        leftAt = SystemClock.elapsedRealtime()
    }

    fun returned() {
        if (leftAt > 0L && SystemClock.elapsedRealtime() - leftAt >= LOCK_AFTER_MILLIS) {
            unlocked = false
        }
    }
}

fun canUsePhoneUnlock(context: Context): Boolean =
    context
        .getSystemService(BiometricManager::class.java)
        ?.canAuthenticate(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL) ==
        BiometricManager.BIOMETRIC_SUCCESS

fun hasBiometrics(context: Context): Boolean =
    context
        .getSystemService(BiometricManager::class.java)
        ?.canAuthenticate(Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

fun hasBiometricHardware(context: Context): Boolean {
    val result =
        context
            .getSystemService(BiometricManager::class.java)
            ?.canAuthenticate(Authenticators.BIOMETRIC_WEAK)
    return result == BiometricManager.BIOMETRIC_SUCCESS ||
        result == BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED
}

fun authenticate(context: Context, title: String, onSuccess: () -> Unit = {}) {
    if (!canUsePhoneUnlock(context)) {
        AppLock.unlock()
        onSuccess()
        return
    }
    BiometricPrompt.Builder(context)
        .setTitle(title)
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
        .build()
        .authenticate(
            CancellationSignal(),
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult?
                ) {
                    AppLock.unlock()
                    onSuccess()
                }
            },
        )
}

fun authenticateBiometric(
    context: Context,
    title: String,
    negativeText: String,
    onSuccess: () -> Unit,
) {
    if (!hasBiometrics(context)) return
    BiometricPrompt.Builder(context)
        .setTitle(title)
        .setNegativeButton(negativeText, context.mainExecutor) { _, _ -> }
        .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK)
        .build()
        .authenticate(
            CancellationSignal(),
            context.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(
                    result: BiometricPrompt.AuthenticationResult?
                ) {
                    onSuccess()
                }
            },
        )
}

@Composable
fun LockScreen(
    client: CoreClient,
    pinLock: Boolean,
    localAuth: Boolean,
    signedIn: Boolean,
    onSignedOut: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    val biometrics = localAuth && hasBiometrics(context)

    val scope = rememberCoroutineScope()
    var forgot by remember { mutableStateOf(false) }
    var pending by remember { mutableIntStateOf(0) }
    var signingOut by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(forgot) {
        if (forgot) {
            error = null
            pending = runCatching { client.syncStatus().pendingChanges }.getOrDefault(0)
        }
    }

    fun signOut() {
        signingOut = true
        scope.launch {
            runCatching { client.signOut(keepNotes = false) }
                .onSuccess {
                    AppLock.unlock()
                    onSignedOut()
                }
                .onFailure {
                    if (it is CancellationException) throw it
                    error = it.message ?: "Could not sign out. Try again."
                }
            signingOut = false
        }
    }

    fun ask() {
        if (pinLock) {
            keyboard?.hide()
            focus.clearFocus()
            authenticateBiometric(
                context,
                title = "Unlock Tipot",
                negativeText = "Use PIN",
                onSuccess = { AppLock.unlock() },
            )
        } else {
            authenticate(context, title = "Unlock Tipot")
        }
    }

    LaunchedEffect(Unit) { if (!pinLock || biometrics) activity?.lifecycle?.withResumed { ask() } }

    Dialog(
        onDismissRequest = {},
        properties =
            DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        BackHandler { activity?.moveTaskToBack(true) }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.fillMaxSize().imePadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp),
                )
                Text("Tipot is locked", style = MaterialTheme.typography.titleLarge)
                if (pinLock) {
                    PinEntry(
                        check = { client.checkLockPin(it) },
                        onSuccess = { AppLock.unlock() },
                        autoFocus = !biometrics,
                    )
                    if (biometrics) {
                        TextButton(onClick = ::ask) { Text("Unlock with fingerprint or face") }
                    }
                    if (signedIn) {
                        TextButton(onClick = { forgot = true }) { Text("Forgot PIN?") }
                    }
                } else {
                    Button(onClick = ::ask) { Text("Unlock") }
                }
            }
        }
        if (forgot) {
            AlertDialog(
                onDismissRequest = { forgot = false },
                title = { Text("Forgot your PIN?") },
                text = {
                    Text(
                        error
                            ?: ("Sign out and sign in again. This removes the notes from this " +
                                "phone. Synced notes stay in your account." +
                                if (pending > 0) " $pending unsynced changes will be lost." else "")
                    )
                },
                confirmButton = {
                    TextButton(enabled = !signingOut, onClick = ::signOut) {
                        Text("Sign out and remove", color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = { TextButton(onClick = { forgot = false }) { Text("Cancel") } },
            )
        }
    }
}
