package com.sudiplun.notes.account

import com.sudiplun.notes.auth.AccountService
import com.sudiplun.notes.auth.AuthGateway
import com.sudiplun.notes.auth.AuthOutcome
import com.sudiplun.notes.auth.DeviceInfo
import com.sudiplun.notes.auth.DeviceRegistrar
import com.sudiplun.notes.auth.KeyService
import com.sudiplun.notes.auth.LocalAccountStore
import com.sudiplun.notes.auth.OnboardingStep
import com.sudiplun.notes.auth.PasswordRules
import com.sudiplun.notes.auth.RegisterOutcome
import com.sudiplun.notes.auth.ServerKeys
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

/** The screen the account flow shows. */
sealed interface AccountUiState {
    /** Reading the persisted session. */
    data object Loading : AccountUiState

    /** No Supabase config: the app runs offline-only. */
    data object Offline : AccountUiState

    data object SignedOut : AccountUiState
    data object RegisterDevice : AccountUiState

    /** No `keys` row yet: generate one, or type a password instead. */
    data object ChooseKeyType : AccountUiState

    /** The selected password flow (`page_password_key_create.dart`). */
    data object CreatePassword : AccountUiState

    /** The notice before the 24 words are generated. */
    data object NoticeAccessKey : AccountUiState

    data class UnlockPassword(val keys: ServerKeys) : AccountUiState
    data class UnlockAccessKey(val keys: ServerKeys) : AccountUiState

    /** The 24 words; the flow is ready once they are acknowledged. */
    data class ShowAccessKey(val words: String) : AccountUiState

    /** The session is filled: sync can run. */
    data object Ready : AccountUiState
}

/** Validation and server failures, mapped to strings by the screens. */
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

/**
 * The account flow behind the Compose shell: sign-in, device registration and
 * master-key setup, ending with [AccountUiState.Ready] when the sync session
 * is filled.
 *
 * Ports the page flow `page_signin` → `page_user_task` → `page_select_key_type`
 * → `page_password_key_*` / `page_access_key_*`. The screens only render
 * [state] and call the methods here; validation and server work stay in the
 * shared account module.
 */
class AccountController(
    private val container: SyncContainer?,
    private val secureStorage: SecureStorage,
    private val deviceInfo: DeviceInfo,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<AccountUiState>(
        if (container == null) AccountUiState.Offline else AccountUiState.Loading,
    )
    val state: StateFlow<AccountUiState> = _state.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<AccountError?>(null)
    val error: StateFlow<AccountError?> = _error.asStateFlow()

    /** Built on the first action, so a restored session is read first. */
    private var service: AccountService? = null

    fun start() {
        if (container == null) return
        refresh()
    }

    fun dismissError() {
        _error.value = null
    }

    /** Re-reads the server and secure-storage state (`checkCloudSync`). */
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
            _error.value = AccountError.InvalidEmail
            return
        }
        // page_signin: the account password is at least 8 characters.
        if (trimmedPassword.length < 8) {
            _error.value = AccountError.PasswordTooShort
            return
        }
        if (createAccount && confirmPassword != password) {
            _error.value = AccountError.PasswordsDoNotMatch
            return
        }
        withService { service ->
            val outcome = if (createAccount) {
                service.signUp(trimmedEmail, trimmedPassword)
            } else {
                service.signIn(trimmedEmail, trimmedPassword)
            }
            when (outcome) {
                AuthOutcome.Success -> showStep(service.step())
                AuthOutcome.EmailInUse -> _error.value = AccountError.AccountExists
                AuthOutcome.WeakPassword -> _error.value = AccountError.PasswordTooShort
                AuthOutcome.InvalidCredentials ->
                    _error.value = AccountError.InvalidCredentials
                AuthOutcome.TooManyAttempts -> _error.value = AccountError.TooManyAttempts
                AuthOutcome.ConfirmationRequired ->
                    _error.value = AccountError.ConfirmationRequired
                is AuthOutcome.Failed -> _error.value = AccountError.SomethingWentWrong
            }
        }
    }

    /** `registerDevice`: the device title is the platform's own name. */
    fun registerDevice() {
        withService { service ->
            when (service.registerDevice(deviceInfo.title())) {
                RegisterOutcome.Success -> showStep(service.step())
                RegisterOutcome.DeviceLimitExceeded ->
                    _error.value = AccountError.DeviceLimitExceeded
                is RegisterOutcome.Failed -> _error.value = AccountError.SomethingWentWrong
            }
        }
    }

    /** `page_select_key_type`: the password branch. */
    fun choosePasswordFlow(acceptedTerms: Boolean) {
        if (!acceptedTerms) {
            _error.value = AccountError.MustAcceptTerms
            return
        }
        _state.value = AccountUiState.CreatePassword
    }

    /** `page_select_key_type`: the generated-key branch. */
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

    /** `page_password_key_create.dart`: rules, then store the keys. */
    fun createPasswordKey(password: String, confirmPassword: String, examples: List<String>) {
        val check = PasswordRules.check(password)
        when {
            password.isEmpty() || !check.satisfiesRules ->
                _error.value = AccountError.RulesNotMet
            confirmPassword != password ->
                _error.value = AccountError.PasswordsDoNotMatch
            check.hasSequence -> _error.value = AccountError.SequenceNotAccepted
            password in examples -> _error.value = AccountError.ExamplePassword
            else -> withService { service ->
                if (service.createPasswordKey(password)) {
                    showStep(service.step())
                } else {
                    _error.value = AccountError.SomethingWentWrong
                }
            }
        }
    }

    /** `page_password_key_input.dart`: unlock with the account password. */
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

    /** `page_access_key_notice.dart`: generate the access key and store it. */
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

    /** `page_access_key_input.dart`: unlock with the 24 words. */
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

    /** The words are written down; the session is filled. */
    fun finishAccessKeySetup() {
        _state.value = AccountUiState.Ready
        container?.let { container ->
            scope.launch { runCatching { container.pushLocalContentThenSync() } }
        }
    }

    fun signOut() {
        withService { service ->
            if (service.signOut()) showStep(service.step())
        }
    }

    suspend fun signOutNow() {
        val container = container ?: return
        container.start()
        val accountService = service ?: buildService(container)
        try {
            accountService.signOut()
            showStep(accountService.step())
        } catch (t: Throwable) {
            _error.value = AccountError.SomethingWentWrong
        }
    }

    /** The device name from `getDeviceName`, shown on the registration page. */
    fun deviceTitle(): String = deviceInfo.title()

    private fun showStep(step: OnboardingStep) {
        when (step) {
            OnboardingStep.SignedOut -> _state.value = AccountUiState.SignedOut
            OnboardingStep.RegisterDevice -> _state.value = AccountUiState.RegisterDevice
            OnboardingStep.ChooseKeyType -> _state.value = AccountUiState.ChooseKeyType
            OnboardingStep.Ready -> {
                _state.value = AccountUiState.Ready
                // Neither the session nor Realtime survives a restart, so run a
                // cycle as soon as the keys are in place; rows created before
                // the key existed (the fresh-install seed) are queued once.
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

    /** Builds the account service on first use and reports busy while running. */
    private fun withService(block: suspend (AccountService) -> Unit) {
        val container = container ?: run {
            _state.value = AccountUiState.Offline
            return
        }
        _busy.value = true
        scope.launch {
            try {
                block(service ?: buildService(container))
            } catch (t: Throwable) {
                _error.value = AccountError.SomethingWentWrong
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
        val keys = KeyService(
            crypto = CryptoService(),
            secureStorage = secureStorage,
            preferences = preferences,
            api = SupabaseKeyApi(client),
        )
        val created = AccountService(
            auth = auth,
            keys = keys,
            devices = DeviceRegistrar(
                auth = auth,
                api = SupabaseDeviceApi(client),
                preferences = preferences,
                store = store,
            ),
            preferences = preferences,
            store = store,
        )
        service = created
        return created
    }
}
