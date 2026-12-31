package com.sudiplun.tipot.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.sudiplun.tipot.core.CoreClient
import com.sudiplun.tipot.core.LockAnswer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PIN_DIGITS = 6

@Composable
private fun PinField(
    value: String,
    label: String,
    error: String?,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { text -> onValueChange(text.filter { it in '0'..'9' }.take(PIN_DIGITS)) },
        label = { Text(label) },
        singleLine = true,
        enabled = enabled,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun PinEntry(
    check: suspend (String) -> LockAnswer,
    onSuccess: () -> Unit,
    autoFocus: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var wait by remember { mutableIntStateOf(0) }

    LaunchedEffect(wait) {
        if (wait > 0) {
            while (wait > 0) {
                delay(1000)
                wait--
            }
            runCatching { focus.requestFocus() }
        } else if (autoFocus) {
            runCatching { focus.requestFocus() }
        }
    }

    PinField(
        value = pin,
        label = "PIN",
        error = if (wait > 0) "Too many wrong PINs. Try again in $wait s." else error,
        enabled = wait == 0,
        modifier = Modifier.focusRequester(focus),
        onValueChange = { next ->
            if (!busy) {
                pin = next
                if (next.isNotEmpty()) error = null
                if (next.length == PIN_DIGITS) {
                    busy = true
                    scope.launch {
                        runCatching { check(next) }
                            .onSuccess { answer ->
                                if (answer.ok) onSuccess()
                                else {
                                    wait = answer.waitSeconds
                                    error = "Wrong PIN. Try again."
                                }
                            }
                            .onFailure {
                                if (it is CancellationException) throw it
                                error = it.message ?: "Could not check the PIN. Try again."
                            }
                        pin = ""
                        busy = false
                    }
                }
            }
        },
    )
}

@Composable
fun SetPinDialog(client: CoreClient, signedIn: Boolean, onDismiss: () -> Unit, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set a PIN") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (signedIn)
                        "If you forget it, sign out from the lock screen and sign in again. " +
                            "That removes the notes from this phone."
                    else "You are not signed in, so Tipot cannot help if you forget it.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                PinField(pin, "6-digit PIN", null) {
                    pin = it
                    error = null
                }
                PinField(again, "Repeat the PIN", error) {
                    again = it
                    error = null
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && pin.length == PIN_DIGITS && again.length == PIN_DIGITS,
                onClick = {
                    if (pin != again) {
                        again = ""
                        error = "The PINs do not match."
                        return@TextButton
                    }
                    busy = true
                    scope.launch {
                        runCatching { client.setLockPin(pin) }
                            .onSuccess { onDone() }
                            .onFailure {
                                if (it is CancellationException) throw it
                                error = it.message ?: "Could not set the PIN."
                            }
                        busy = false
                    }
                },
            ) {
                Text("Turn on")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun RemovePinDialog(client: CoreClient, onDismiss: () -> Unit, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Turn off app lock") },
        text = { PinEntry(check = { client.removeLockPin(it) }, onSuccess = onDone) },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
