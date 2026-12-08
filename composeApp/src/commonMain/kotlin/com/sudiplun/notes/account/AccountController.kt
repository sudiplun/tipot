package com.sudiplun.notes.account

import com.sudiplun.notes.auth.AccountService
import com.sudiplun.notes.auth.AuthGateway
import com.sudiplun.notes.auth.AuthOutcome
import com.sudiplun.notes.auth.DeviceInfo
import com.sudiplun.notes.auth.DeviceRegistrar
import com.sudiplun.notes.auth.KeyService
import com.sudiplun.notes.auth.LocalAccountStore
import com.sudiplun.notes.auth.OnboardingStep
import com.sudiplun.notes.auth.OtpPurpose
import com.sudiplun.notes.auth.PasswordRules
import com.sudiplun.notes.auth.PlanStatus
import com.sudiplun.notes.auth.RegisterOutcome
import com.sudiplun.notes.auth.RegisteredDevice
import com.sudiplun.notes.auth.ServerKeys
import com.sudiplun.notes.auth.SupabaseAccountStatusApi
import com.sudiplun.notes.auth.SupabaseAuthGateway
import com.sudiplun.notes.auth.SupabaseDeviceApi
import com.sudiplun.notes.auth.SupabaseKeyApi
import com.sudiplun.notes.core.SecureStorage
import com.sudiplun.notes.crypto.CryptoService
import com.sudiplun.notes.sync.SyncContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AccountUiState {
    data object Loading : AccountUiState

    data object Offline : AccountUiState

    data object SignedOut : AccountUiState

    data object ForgotPassword : AccountUiState

    data class EnterOtp(val email: String, val purpose: OtpPurpose) : AccountUiState

    data object ResetPassword : AccountUiState

    data object RegisterDevice : AccountUiState

    data object ManageDevices : AccountUiState

    data object ChooseKeyType : AccountUiState

    data object CreatePassword : AccountUiState

    data object NoticeAccessKey : AccountUiState

    data class UnlockPassword(val keys: ServerKeys) : AccountUiState

    data class UnlockAccessKey(val keys: ServerKeys) : AccountUiState

    data class ShowAccessKey(val words: String) : AccountUiState

    data object Ready : AccountUiState
}

enum class AccountError {
    InvalidEmail,
    PasswordTooShort,
    PasswordsDoNotMatch,
    RulesNotMet,
    SequenceNotAccepted,
    ExamplePassword,
    AccountExists,
    InvalidCredentials,
    InvalidPasswordKey,
    InvalidWords,
    TooManyAttempts,
    DeviceLimitExceeded,
    MustAcceptTerms,
    ConfirmationRequired,
    SomethingWentWrong,
}

class AccountController(
    private val container: SyncContainer?,
    private val secureStorage: SecureStorage,
    private val deviceInfo: DeviceInfo,
    private val scope: CoroutineScope,
) {
    private val _state =
        MutableStateFlow<AccountUiState>(
            if (container == null) AccountUiState.Offline else AccountUiState.Loading
        )
    val state: StateFlow<AccountUiState> = _state.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<AccountError?>(null)
    val error: StateFlow<AccountError?> = _error.asStateFlow()

    private val _errorDetail = MutableStateFlow<String?>(null)
    val errorDetail: StateFlow<String?> = _errorDetail.asStateFlow()

    private var service: AccountService? = null

    fun start() {
        if (container == null) return
        refresh()
    }

    fun dismissError() {
        _error.value = null
        _errorDetail.value = null
    }

    private fun fail(error: AccountError, detail: String? = null) {
        _errorDetail.value = detail
        _error.value = error
    }

    fun refresh() {
        withService { showStep(it.step()) }
    }

    fun signIn(
        email: String,
        password: String,
        confirmPassword: String? = null,
        createAccount: Boolean = false,
    ) {
        val trimmedEmail = email.trim()
        val trimmedPassword = password.trim()
        if (trimmedEmail.isEmpty() || !trimmedEmail.contains("@")) {
            fail(AccountError.InvalidEmail)
            return
        }
        if (trimmedPassword.length < 8) {
            fail(AccountError.PasswordTooShort)
            return
        }
        if (createAccount && confirmPassword != password) {
            fail(AccountError.PasswordsDoNotMatch)
            return
        }
        withService { service ->
            val outcome =
                if (createAccount) {
                    service.signUp(trimmedEmail, trimmedPassword)
                } else {
                    service.signIn(trimmedEmail, trimmedPassword)
                }
            when (outcome) {
                AuthOutcome.Success -> showStep(service.step())
                AuthOutcome.EmailInUse -> fail(AccountError.AccountExists)
                AuthOutcome.WeakPassword -> fail(AccountError.PasswordTooShort)
                AuthOutcome.InvalidCredentials -> fail(AccountError.InvalidCredentials)
                AuthOutcome.TooManyAttempts -> fail(AccountError.TooManyAttempts)
                AuthOutcome.ConfirmationRequired -> {
                    _error.value = null
                    _errorDetail.value = null
                    _state.value = AccountUiState.EnterOtp(trimmedEmail, OtpPurpose.SIGN_UP)
                }
                is AuthOutcome.Failed -> fail(AccountError.SomethingWentWrong, outcome.reason)
            }
        }
    }

    fun openForgotPassword() {
        _error.value = null
        _state.value = AccountUiState.ForgotPassword
    }

    fun backToSignIn() {
        _error.value = null
        _state.value = AccountUiState.SignedOut
    }

    fun sendPasswordResetOtp(email: String) {
        val trimmedEmail = email.trim()
        if (trimmedEmail.isEmpty() || !trimmedEmail.contains("@")) {
            fail(AccountError.InvalidEmail)
            return
        }
        withService { service ->
            when (val outcome = service.sendPasswordResetOtp(trimmedEmail)) {
                AuthOutcome.Success -> {
                    _error.value = null
                    _errorDetail.value = null
                    _state.value = AccountUiState.EnterOtp(trimmedEmail, OtpPurpose.PASSWORD_RESET)
                }
                AuthOutcome.TooManyAttempts -> fail(AccountError.TooManyAttempts)
                is AuthOutcome.Failed ->
                    fail(AccountError.SomethingWentWrong, outcome.reason)
                else -> fail(AccountError.SomethingWentWrong)
            }
        }
    }

    fun verifyOtp(email: String, token: String, purpose: OtpPurpose) {
        val trimmedToken = token.trim()
        if (trimmedToken.isEmpty()) {
            fail(AccountError.ConfirmationRequired)
            return
        }
        withService { service ->
            when (val outcome = service.verifyOtp(email, trimmedToken, purpose)) {
                AuthOutcome.Success -> {
                    _error.value = null
                    _errorDetail.value = null
                    if (purpose == OtpPurpose.PASSWORD_RESET) {
                        _state.value = AccountUiState.ResetPassword
                    } else {
                        showStep(service.step())
                    }
                }
                AuthOutcome.TooManyAttempts -> fail(AccountError.TooManyAttempts)
                is AuthOutcome.Failed ->
                    fail(AccountError.ConfirmationRequired, outcome.reason)
                else -> fail(AccountError.ConfirmationRequired)
            }
        }
    }

    fun resendSignUpOtp(email: String) {
        withService { service ->
            when (val outcome = service.resendSignUpOtp(email)) {
                AuthOutcome.Success -> {
                    _error.value = null
                    _errorDetail.value = null
                }
                AuthOutcome.TooManyAttempts -> fail(AccountError.TooManyAttempts)
                is AuthOutcome.Failed ->
                    fail(AccountError.SomethingWentWrong, outcome.reason)
                else -> fail(AccountError.SomethingWentWrong)
            }
        }
    }

    fun updateAccountPassword(password: String, confirmPassword: String) {
        val trimmedPassword = password.trim()
        if (trimmedPassword.length < 8) {
            _error.value = AccountError.PasswordTooShort
            return
        }
        if (confirmPassword != password) {
            _error.value = AccountError.PasswordsDoNotMatch
            return
        }
        withService { service ->
            when (val outcome = service.updateAccountPassword(trimmedPassword)) {
                AuthOutcome.Success -> showStep(service.step())
                AuthOutcome.WeakPassword -> fail(AccountError.PasswordTooShort)
                is AuthOutcome.Failed ->
                    fail(AccountError.SomethingWentWrong, outcome.reason)
                else -> fail(AccountError.SomethingWentWrong)
            }
        }
    }

    fun openManageDevices() {
        _error.value = null
        _state.value = AccountUiState.ManageDevices
    }

    fun backToRegisterDevice() {
        _error.value = null
        _state.value = AccountUiState.RegisterDevice
    }

    suspend fun loadDevices(): Pair<List<RegisteredDevice>, String?> {
        val svc = activeService() ?: return emptyList<RegisteredDevice>() to null
        val list = runCatching { svc.listDevices() }.getOrDefault(emptyList())
        val currentId = runCatching { svc.currentDeviceId() }.getOrNull()
        return list to currentId
    }

    suspend fun disableDevice(deviceId: String): Boolean {
        val svc = activeService() ?: return false
        return runCatching { svc.disableDevice(deviceId) }.isSuccess
    }

    suspend fun loadPlanStatus(): Pair<PlanStatus?, String?> {
        val svc = activeService() ?: return null to null
        val email = runCatching { svc.signedInEmail() }.getOrNull()
        val status = runCatching { svc.planStatus() }.getOrNull()
        return status to email
    }

    suspend fun currentAccessKeyWords(): String? {
        val svc = activeService() ?: return null
        return runCatching { svc.currentAccessKeyWords() }.getOrNull()
    }

    suspend fun changePasswordKey(
        password: String,
        confirmPassword: String,
        examples: List<String>,
    ): AccountError? {
        val check = PasswordRules.check(password)
        return when {
            password.isEmpty() || !check.satisfiesRules -> AccountError.RulesNotMet
            confirmPassword != password -> AccountError.PasswordsDoNotMatch
            check.hasSequence -> AccountError.SequenceNotAccepted
            password in examples -> AccountError.ExamplePassword
            else -> {
                val svc = activeService() ?: return AccountError.SomethingWentWrong
                if (svc.changePasswordKey(password)) null else AccountError.SomethingWentWrong
            }
        }
    }

    private suspend fun activeService(): AccountService? {
        val currentContainer = container ?: return null
        currentContainer.start()
        return service ?: buildService(currentContainer)
    }

    fun registerDevice() {
        withService { service ->
            when (val outcome = service.registerDevice(deviceInfo.title())) {
                RegisterOutcome.Success -> showStep(service.step())
                RegisterOutcome.DeviceLimitExceeded ->
                    _error.value = AccountError.DeviceLimitExceeded
                is RegisterOutcome.Failed ->
                    fail(AccountError.SomethingWentWrong, outcome.reason)
            }
        }
    }

    fun choosePasswordFlow(acceptedTerms: Boolean) {
        if (!acceptedTerms) {
            _error.value = AccountError.MustAcceptTerms
            return
        }
        _state.value = AccountUiState.CreatePassword
    }

    fun chooseAccessKeyFlow(acceptedTerms: Boolean) {
        if (!acceptedTerms) {
            _error.value = AccountError.MustAcceptTerms
            return
        }
        _state.value = AccountUiState.NoticeAccessKey
    }

    fun backToKeyType() {
        _state.value = AccountUiState.ChooseKeyType
    }

    fun createPasswordKey(password: String, confirmPassword: String, examples: List<String>) {
        val check = PasswordRules.check(password)
        when {
            password.isEmpty() || !check.satisfiesRules -> _error.value = AccountError.RulesNotMet
            confirmPassword != password -> _error.value = AccountError.PasswordsDoNotMatch
            check.hasSequence -> _error.value = AccountError.SequenceNotAccepted
            password in examples -> _error.value = AccountError.ExamplePassword
            else ->
                withService { service ->
                    if (service.createPasswordKey(password)) {
                        showStep(service.step())
                    } else {
                        _error.value = AccountError.SomethingWentWrong
                    }
                }
        }
    }

    fun unlockWithPassword(password: String, keys: ServerKeys) {
        if (password.isEmpty()) {
            _error.value = AccountError.InvalidPasswordKey
            return
        }
        withService { service ->
            if (service.unlockWithPassword(password, keys)) {
                showStep(service.step())
            } else {
                _error.value = AccountError.InvalidPasswordKey
            }
        }
    }

    fun createAccessKey() {
        withService { service ->
            val setup = service.createAccessKey()
            if (setup == null) {
                _error.value = AccountError.SomethingWentWrong
            } else {
                _state.value = AccountUiState.ShowAccessKey(setup.words)
            }
        }
    }

    fun unlockWithAccessKey(words: String, keys: ServerKeys) {
        val normalized = words.trim().replace(Regex("\\s+"), " ")
        if (normalized.split(" ").size != 24) {
            _error.value = AccountError.InvalidWords
            return
        }
        withService { service ->
            if (service.unlockWithAccessKey(normalized, keys)) {
                showStep(service.step())
            } else {
                _error.value = AccountError.InvalidWords
            }
        }
    }

    fun finishAccessKeySetup() {
        _state.value = AccountUiState.Ready
        container?.let { container ->
            scope.launch { runCatching { container.pushLocalContentThenSync() } }
        }
    }

    fun signOut() {
        withService { service ->
            if (service.signOut()) {
                container?.stop()
                showStep(service.step())
            }
        }
    }

    suspend fun signOutNow() {
        val container = container ?: return
        container.start()
        val accountService = service ?: buildService(container)
        try {
            accountService.signOut()
            container.stop()
            showStep(accountService.step())
        } catch (t: Throwable) {
            _error.value = AccountError.SomethingWentWrong
        }
    }

    fun deviceTitle(): String = deviceInfo.title()

    private fun showStep(step: OnboardingStep) {
        when (step) {
            OnboardingStep.SignedOut -> _state.value = AccountUiState.SignedOut
            OnboardingStep.RegisterDevice -> _state.value = AccountUiState.RegisterDevice
            OnboardingStep.ChooseKeyType -> _state.value = AccountUiState.ChooseKeyType
            OnboardingStep.Ready -> {
                _state.value = AccountUiState.Ready
                container?.let { container ->
                    scope.launch { runCatching { container.pushLocalContentThenSync() } }
                }
            }
            is OnboardingStep.UnlockPassword ->
                _state.value = AccountUiState.UnlockPassword(step.keys)
            is OnboardingStep.UnlockAccessKey ->
                _state.value = AccountUiState.UnlockAccessKey(step.keys)
        }
    }

    private fun withService(block: suspend (AccountService) -> Unit) {
        val container =
            container
                ?: run {
                    _state.value = AccountUiState.Offline
                    return
                }
        _busy.value = true
        scope.launch {
            try {
                block(service ?: buildService(container))
            } catch (t: Throwable) {
                _errorDetail.value = "${t::class.simpleName}: ${t.message}"
                _error.value = AccountError.SomethingWentWrong
                if (_state.value == AccountUiState.Loading) {
                    _state.value = AccountUiState.SignedOut
                }
            } finally {
                _busy.value = false
            }
        }
    }

    private suspend fun buildService(container: SyncContainer): AccountService {
        container.start()
        val client = container.client ?: error("the sync client is not built")
        val database = container.database ?: error("the database is not open")
        val preferences = container.preferences ?: error("preferences are not open")
        val auth: AuthGateway = SupabaseAuthGateway(client)
        val store = LocalAccountStore(database)
        val keys =
            KeyService(
                crypto = CryptoService(),
                secureStorage = secureStorage,
                preferences = preferences,
                api = SupabaseKeyApi(client),
            )
        val created =
            AccountService(
                auth = auth,
                keys = keys,
                devices =
                    DeviceRegistrar(
                        auth = auth,
                        api = SupabaseDeviceApi(client),
                        preferences = preferences,
                        store = store,
                    ),
                preferences = preferences,
                store = store,
                statusApi = SupabaseAccountStatusApi(client),
            )
        service = created
        return created
    }
}
