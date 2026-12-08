@file:OptIn(ExperimentalMaterial3Api::class)

package com.sudiplun.notes.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sudiplun.notes.auth.OtpPurpose
import com.sudiplun.notes.auth.PasswordRules
import com.sudiplun.notes.auth.ServerKeys
import com.sudiplun.notes.resources.*
import com.sudiplun.notes.resources.Res
import org.jetbrains.compose.resources.stringResource

@Composable
fun AccountFlow(controller: AccountController, onClose: (() -> Unit)? = null) {
    val state by controller.state.collectAsState()
    val busy by controller.busy.collectAsState()
    val error by controller.error.collectAsState()
    val errorDetail by controller.errorDetail.collectAsState()

    CompositionLocalProvider(LocalAccountErrorDetail provides errorDetail) {
        AccountFlowContent(controller, state, busy, error, onClose)
    }
}

private val LocalAccountErrorDetail = staticCompositionLocalOf<String?> { null }

@Composable
private fun AccountFlowContent(
    controller: AccountController,
    state: AccountUiState,
    busy: Boolean,
    error: AccountError?,
    onClose: (() -> Unit)?,
) {
    when (val current = state) {
        AccountUiState.Loading ->
            AccountMessage(stringResource(Res.string.processingMessage), onClose)
        AccountUiState.Offline ->
            AccountMessage(stringResource(Res.string.pleaseCheckInternetMessage), onClose)
        AccountUiState.SignedOut -> SignInScreen(controller, busy, error, onClose)
        AccountUiState.ForgotPassword -> ForgotPasswordScreen(controller, busy, error)
        is AccountUiState.EnterOtp ->
            EnterOtpScreen(controller, current.email, current.purpose, busy, error)
        AccountUiState.ResetPassword -> ResetPasswordScreen(controller, busy, error)
        AccountUiState.RegisterDevice -> RegisterDeviceScreen(controller, busy, error)
        AccountUiState.ManageDevices ->
            RegisteredDevicesScreen(controller, onBack = controller::backToRegisterDevice)
        AccountUiState.ChooseKeyType -> KeyTypeScreen(controller, error)
        AccountUiState.CreatePassword -> PasswordCreateScreen(controller, busy, error)
        AccountUiState.NoticeAccessKey -> AccessKeyNoticeScreen(controller, busy, error)
        is AccountUiState.UnlockPassword ->
            PasswordUnlockScreen(controller, current.keys, busy, error)
        is AccountUiState.UnlockAccessKey ->
            AccessKeyUnlockScreen(controller, current.keys, busy, error)
        is AccountUiState.ShowAccessKey -> AccessKeyShowScreen(controller, current.words)
        AccountUiState.Ready -> AccountMessage(stringResource(Res.string.loadingLabel))
    }
}

@Composable
private fun AccountMessage(text: String, onClose: (() -> Unit)? = null) {
    Scaffold(
        topBar = {
            if (onClose != null) {
                TopAppBar(
                    title = {},
                    navigationIcon = { TextButton(onClick = onClose) { Text("←") } },
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator()
            Text(text, modifier = Modifier.padding(16.dp), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun AccountScaffold(
    title: String,
    onClose: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    if (onClose != null) {
                        TextButton(onClick = onClose) { Text("←") }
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
private fun ErrorText(error: AccountError?) {
    val message = error?.let { accountErrorText(it) } ?: return
    val detail = LocalAccountErrorDetail.current
    Text(message, color = MaterialTheme.colorScheme.error)
    if (!detail.isNullOrBlank()) {
        Text(
            detail,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun Progress(busy: Boolean, text: String) {
    if (!busy) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(16.dp))
        Text(text, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun PasswordField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    ime: ImeAction = ImeAction.Next,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ime),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SignInScreen(
    controller: AccountController,
    busy: Boolean,
    error: AccountError?,
    onClose: (() -> Unit)? = null,
) {
    var createAccount by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }

    AccountScaffold(
        stringResource(
            if (createAccount) Res.string.createAccountButtonLabel else Res.string.emailSignInTitle
        ),
        onClose = onClose,
    ) {
        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text(stringResource(Res.string.enterEmailLabel)) },
            singleLine = true,
            keyboardOptions =
                KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        PasswordField(
            label = stringResource(Res.string.enterPasswordLabel),
            value = password,
            onValueChange = { password = it },
            ime = if (createAccount) ImeAction.Next else ImeAction.Done,
        )
        if (createAccount) {
            PasswordField(
                label = stringResource(Res.string.confirmPasswordLabel),
                value = confirmPassword,
                onValueChange = { confirmPassword = it },
                ime = ImeAction.Done,
            )
            Text(
                stringResource(Res.string.emailPasswordNote),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        ErrorText(error)
        Button(
            onClick = {
                controller.dismissError()
                controller.signIn(
                    email = email,
                    password = password,
                    confirmPassword = if (createAccount) confirmPassword else null,
                    createAccount = createAccount,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(
                    if (createAccount) Res.string.createAccountButtonLabel
                    else Res.string.signInButtonLabel
                )
            )
        }
        Progress(busy, stringResource(Res.string.processingMessage))
        TextButton(
            onClick = {
                controller.dismissError()
                createAccount = !createAccount
            }
        ) {
            Text(
                stringResource(
                    if (createAccount) Res.string.alreadyHaveAccountLabel
                    else Res.string.createAccountButtonLabel
                )
            )
        }
        if (!createAccount) {
            TextButton(onClick = controller::openForgotPassword) {
                Text(stringResource(Res.string.sendOtpLabel))
            }
        }
    }
}

@Composable
private fun ForgotPasswordScreen(
    controller: AccountController,
    busy: Boolean,
    error: AccountError?,
) {
    var email by remember { mutableStateOf("") }
    AccountScaffold(stringResource(Res.string.sendOtpLabel)) {
        OutlinedTextField(
            value = email,
            onValueChange = {
                email = it
                controller.dismissError()
            },
            label = { Text(stringResource(Res.string.enterEmailLabel)) },
            singleLine = true,
            keyboardOptions =
                KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        ErrorText(error)
        Button(
            onClick = { controller.sendPasswordResetOtp(email) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(Res.string.sendOtpLabel))
        }
        TextButton(onClick = controller::backToSignIn) {
            Text(stringResource(Res.string.cancelButtonLabel))
        }
        Progress(busy, stringResource(Res.string.processingMessage))
    }
}

@Composable
private fun EnterOtpScreen(
    controller: AccountController,
    email: String,
    purpose: OtpPurpose,
    busy: Boolean,
    error: AccountError?,
) {
    var token by remember { mutableStateOf("") }
    AccountScaffold(stringResource(Res.string.verifyOtpLabel)) {
        Text(stringResource(Res.string.otpSentToEmailMessage, email))
        OutlinedTextField(
            value = token,
            onValueChange = {
                token = it
                controller.dismissError()
            },
            label = { Text(stringResource(Res.string.enterOtpLabel)) },
            singleLine = true,
            keyboardOptions =
                KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        ErrorText(error)
        Button(
            onClick = { controller.verifyOtp(email, token, purpose) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(Res.string.verifyOtpLabel))
        }
        TextButton(
            onClick = {
                if (purpose == OtpPurpose.SIGN_UP) {
                    controller.resendSignUpOtp(email)
                } else {
                    controller.sendPasswordResetOtp(email)
                }
            },
            enabled = !busy,
        ) {
            Text(stringResource(Res.string.sendOtpLabel))
        }
        TextButton(onClick = controller::backToSignIn) {
            Text(stringResource(Res.string.cancelButtonLabel))
        }
        Progress(busy, stringResource(Res.string.processingMessage))
    }
}

@Composable
private fun ResetPasswordScreen(
    controller: AccountController,
    busy: Boolean,
    error: AccountError?,
) {
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    AccountScaffold(stringResource(Res.string.enterPasswordLabel)) {
        OutlinedTextField(
            value = password,
            onValueChange = {
                password = it
                controller.dismissError()
            },
            label = { Text(stringResource(Res.string.enterPasswordLabel)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions =
                KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = confirmPassword,
            onValueChange = {
                confirmPassword = it
                controller.dismissError()
            },
            label = { Text(stringResource(Res.string.confirmPasswordLabel)) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions =
                KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        ErrorText(error)
        Button(
            onClick = { controller.updateAccountPassword(password, confirmPassword) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(Res.string.submitLabel))
        }
        Progress(busy, stringResource(Res.string.processingMessage))
    }
}

@Composable
private fun RegisterDeviceScreen(
    controller: AccountController,
    busy: Boolean,
    error: AccountError?,
) {
    AccountScaffold(stringResource(Res.string.registerDeviceTitle)) {
        Text(
            stringResource(
                if (error == AccountError.DeviceLimitExceeded) {
                    Res.string.manageDevicesLabel
                } else {
                    Res.string.registerDeviceTitle
                }
            ),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            controller.deviceTitle(),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
        )
        ErrorText(error)
        Button(
            onClick = {
                controller.dismissError()
                if (error == AccountError.DeviceLimitExceeded) {
                    controller.openManageDevices()
                } else {
                    controller.registerDevice()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                stringResource(
                    if (error == AccountError.DeviceLimitExceeded) {
                        Res.string.manageButtonLabel
                    } else {
                        Res.string.continueLabel
                    }
                )
            )
        }
        if (error == AccountError.DeviceLimitExceeded) {
            OutlinedButton(
                onClick = {
                    controller.dismissError()
                    controller.registerDevice()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(Res.string.retryButtonLabel))
            }
        }
        Progress(busy, stringResource(Res.string.pleaseWaitTitle))
    }
}

@Composable
private fun KeyTypeScreen(controller: AccountController, error: AccountError?) {
    var welcomed by remember { mutableStateOf(false) }
    var agreedTerms by remember { mutableStateOf(false) }

    if (!welcomed) {
        AccountScaffold(stringResource(Res.string.helloTitle)) {
            Text(
                stringResource(Res.string.welcomeToAppName, "Note Safe"),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(Res.string.e2eEncryptionDescription), textAlign = TextAlign.Center)
            Text(
                stringResource(Res.string.timeToStartEncryptionLabel),
                textAlign = TextAlign.Center,
            )
            Button(onClick = { welcomed = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.nextButtonLabel))
            }
        }
        return
    }

    AccountScaffold(stringResource(Res.string.importantTitle)) {
        Text(stringResource(Res.string.selectKeyMasterKeyDescription), textAlign = TextAlign.Center)
        Text(
            stringResource(Res.string.selectKeyTwoOptionsDescription),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = agreedTerms, onCheckedChange = { agreedTerms = it == true })
            Text(
                stringResource(Res.string.understandLoseKeyAcknowledgement),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        ErrorText(error)
        Button(
            onClick = {
                controller.dismissError()
                controller.chooseAccessKeyFlow(agreedTerms)
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(Res.string.createKeyForMeButtonLabel))
                Text(
                    stringResource(Res.string.recommendedLabel),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        OutlinedButton(
            onClick = {
                controller.dismissError()
                controller.choosePasswordFlow(agreedTerms)
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(Res.string.createKeyMyselfButtonLabel))
        }
    }
}

@Composable
private fun PasswordCreateScreen(
    controller: AccountController,
    busy: Boolean,
    error: AccountError?,
) {
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showExamples by remember { mutableStateOf(false) }
    val examples =
        listOf(
            stringResource(Res.string.passwordExample1),
            stringResource(Res.string.passwordExample2),
            stringResource(Res.string.passwordExample3),
            stringResource(Res.string.passwordExample4),
        )
    val check = remember(password) { PasswordRules.check(password) }

    if (showExamples) {
        AlertDialog(
            onDismissRequest = { showExamples = false },
            title = { Text(stringResource(Res.string.examplesTitle)) },
            text = { Column { examples.forEach { Text(it) } } },
            confirmButton = {
                TextButton(onClick = { showExamples = false }) {
                    Text(stringResource(Res.string.gotItButtonLabel))
                }
            },
        )
    }

    AccountScaffold(stringResource(Res.string.encryptionKeyTitle)) {
        Text(stringResource(Res.string.createKeyDescription))
        PasswordField(
            label = stringResource(Res.string.enterKeyLabel),
            value = password,
            onValueChange = {
                password = it
                controller.dismissError()
            },
        )
        PasswordField(
            label = stringResource(Res.string.enterKeyAgainLabel),
            value = confirmPassword,
            onValueChange = { confirmPassword = it },
            ime = ImeAction.Done,
        )
        RuleItem(stringResource(Res.string.ruleUppercaseLetter), check.hasUppercase)
        RuleItem(stringResource(Res.string.ruleLowercaseLetter), check.hasLowercase)
        RuleItem(stringResource(Res.string.ruleNumericLetter), check.hasDigit)
        RuleItem(stringResource(Res.string.ruleSpecialCharacter), check.hasSpecial)
        RuleItem(stringResource(Res.string.ruleMinTenCharacters), check.longEnough)
        TextButton(onClick = { showExamples = true }) {
            Text(stringResource(Res.string.seeExamplesTooltip))
        }
        ErrorText(error)
        Button(
            onClick = {
                controller.dismissError()
                controller.createPasswordKey(password, confirmPassword, examples)
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
        ) {
            Text(stringResource(Res.string.submitLabel))
        }
        Progress(busy, stringResource(Res.string.processingMessage))
    }
}

@Composable
private fun RuleItem(text: String, satisfied: Boolean) {
    Text(
        text,
        color =
            if (satisfied) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            },
        style = MaterialTheme.typography.labelSmall,
    )
}

@Composable
private fun PasswordUnlockScreen(
    controller: AccountController,
    keys: ServerKeys,
    busy: Boolean,
    error: AccountError?,
) {
    var password by remember { mutableStateOf("") }

    AccountScaffold(stringResource(Res.string.encryptionKeyTitle)) {
        Text(stringResource(Res.string.enterPasswordLabel), textAlign = TextAlign.Center)
        PasswordField(
            label = stringResource(Res.string.enterPasswordLabel),
            value = password,
            onValueChange = { password = it },
            ime = ImeAction.Done,
        )
        ErrorText(error)
        Button(
            onClick = {
                controller.dismissError()
                controller.unlockWithPassword(password, keys)
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
        ) {
            Text(stringResource(Res.string.submitLabel))
        }
        Progress(busy, stringResource(Res.string.processingMessage))
    }
}

@Composable
private fun AccessKeyNoticeScreen(
    controller: AccountController,
    busy: Boolean,
    error: AccountError?,
) {
    AccountScaffold(stringResource(Res.string.importantTitle)) {
        Text(stringResource(Res.string.accessKeyNoticeDescription1), textAlign = TextAlign.Center)
        Text(
            stringResource(Res.string.accessKeyNoticeDescription2, "Note Safe"),
            textAlign = TextAlign.Center,
        )
        ErrorText(error)
        Button(
            onClick = {
                controller.dismissError()
                controller.createAccessKey()
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
        ) {
            Text(stringResource(Res.string.iUnderstandShowMeTheKey))
        }
        Progress(busy, stringResource(Res.string.pleaseWaitTitle))
    }
}

@Composable
private fun AccessKeyShowScreen(controller: AccountController, words: String) {
    AccountScaffold(stringResource(Res.string.accessKeyTitle)) {
        Text(stringResource(Res.string.accessKeyDescription), textAlign = TextAlign.Center)
        Text(
            words,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = controller::finishAccessKeySetup, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.nextButtonLabel))
        }
    }
}

@Composable
private fun AccessKeyUnlockScreen(
    controller: AccountController,
    keys: ServerKeys,
    busy: Boolean,
    error: AccountError?,
) {
    var words by remember { mutableStateOf("") }

    AccountScaffold(stringResource(Res.string.accessKeyInputTitle)) {
        Text(stringResource(Res.string.accessKeyInputDescription), textAlign = TextAlign.Center)
        OutlinedTextField(
            value = words,
            onValueChange = { words = it },
            label = { Text(stringResource(Res.string.enterYour24WordPhrase)) },
            placeholder = { Text(stringResource(Res.string.enterYourRecoveryPhraseHere)) },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        ErrorText(error)
        Button(
            onClick = {
                controller.dismissError()
                controller.unlockWithAccessKey(words, keys)
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
        ) {
            Text(stringResource(Res.string.submitLabel))
        }
        Progress(busy, stringResource(Res.string.processingMessage))
    }
}

@Composable
internal fun accountErrorText(error: AccountError): String =
    stringResource(
        when (error) {
            AccountError.InvalidEmail -> Res.string.pleaseEnterValidData
            AccountError.PasswordTooShort -> Res.string.passwordTooShortMessage
            AccountError.PasswordsDoNotMatch -> Res.string.passwordsDoNotMatchMessage
            AccountError.RulesNotMet -> Res.string.pleaseEnterKey
            AccountError.SequenceNotAccepted -> Res.string.sequenceNotAcceptedError
            AccountError.ExamplePassword -> Res.string.examplesNotAcceptedError
            AccountError.AccountExists -> Res.string.accountExistsMessage
            AccountError.InvalidCredentials -> Res.string.invalidCredentialsMessage
            AccountError.InvalidPasswordKey -> Res.string.invalidPasswordKey
            AccountError.InvalidWords -> Res.string.invalidWordList
            AccountError.TooManyAttempts -> Res.string.tooManyAttemptsMessage
            AccountError.DeviceLimitExceeded -> Res.string.manageDevicesLabel
            AccountError.MustAcceptTerms -> Res.string.pleaseAcknowledgeMessage
            AccountError.ConfirmationRequired -> Res.string.otpVerificationFailedMessage
            AccountError.SomethingWentWrong -> Res.string.somethingWentWrongMessage
        }
    )
