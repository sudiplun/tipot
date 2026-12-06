package com.sudiplun.notes.auth

import com.sudiplun.notes.core.SecureStorage
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.serialization.json.Json

interface AuthGateway {
    suspend fun ready()

    suspend fun userId(): String?

    suspend fun email(): String?

    suspend fun signIn(email: String, password: String): AuthOutcome

    suspend fun signUp(email: String, password: String): AuthOutcome

    suspend fun verifyOtp(email: String, token: String, purpose: OtpPurpose): AuthOutcome

    suspend fun resendSignUpOtp(email: String): AuthOutcome

    suspend fun sendPasswordResetOtp(email: String): AuthOutcome

    suspend fun updatePassword(newPassword: String): AuthOutcome

    suspend fun signOut()
}

class SupabaseAuthGateway(private val supabase: SupabaseClient) : AuthGateway {
    override suspend fun ready() {
        supabase.auth.awaitInitialization()
    }

    override suspend fun userId(): String? = supabase.auth.currentUserOrNull()?.id

    override suspend fun email(): String? = supabase.auth.currentUserOrNull()?.email

    override suspend fun signIn(email: String, password: String): AuthOutcome =
        try {
            supabase.auth.signInWith(Email) {
                this.email = email
                this.password = password
            }
            if (userId() == null) AuthOutcome.Failed("no session") else AuthOutcome.Success
        } catch (t: Throwable) {
            mapError(t, creatingAccount = false)
        }

    override suspend fun signUp(email: String, password: String): AuthOutcome =
        try {
            supabase.auth.signUpWith(Email) {
                this.email = email
                this.password = password
            }
            if (userId() == null) AuthOutcome.ConfirmationRequired else AuthOutcome.Success
        } catch (t: Throwable) {
            mapError(t, creatingAccount = true)
        }

    override suspend fun verifyOtp(email: String, token: String, purpose: OtpPurpose): AuthOutcome =
        try {
            val otpType =
                when (purpose) {
                    OtpPurpose.SIGN_UP -> OtpType.Email.SIGNUP
                    OtpPurpose.PASSWORD_RESET -> OtpType.Email.RECOVERY
                }
            supabase.auth.verifyEmailOtp(type = otpType, email = email, token = token)
            if (userId() == null) AuthOutcome.Failed("no session") else AuthOutcome.Success
        } catch (t: Throwable) {
            mapError(t, creatingAccount = false)
        }

    override suspend fun resendSignUpOtp(email: String): AuthOutcome =
        try {
            supabase.auth.resendEmail(type = OtpType.Email.SIGNUP, email = email)
            AuthOutcome.Success
        } catch (t: Throwable) {
            mapError(t, creatingAccount = true)
        }

    override suspend fun sendPasswordResetOtp(email: String): AuthOutcome =
        try {
            supabase.auth.resetPasswordForEmail(email = email)
            AuthOutcome.Success
        } catch (t: Throwable) {
            mapError(t, creatingAccount = false)
        }

    override suspend fun updatePassword(newPassword: String): AuthOutcome =
        try {
            supabase.auth.updateUser { password = newPassword }
            AuthOutcome.Success
        } catch (t: Throwable) {
            mapError(t, creatingAccount = false)
        }

    override suspend fun signOut() {
        supabase.auth.signOut()
    }

    private fun mapError(t: Throwable, creatingAccount: Boolean): AuthOutcome {
        val message = (t.message ?: "").lowercase()
        return when {
            message.contains("already registered") || message.contains("user_already_exists") ->
                AuthOutcome.EmailInUse
            message.contains("weak_password") || message.contains("password should be") ->
                AuthOutcome.WeakPassword
            message.contains("invalid login credentials") -> AuthOutcome.InvalidCredentials
            message.contains("rate limit") || message.contains("too many requests") ->
                AuthOutcome.TooManyAttempts
            else ->
                AuthOutcome.Failed(
                    t.message ?: if (creatingAccount) "sign up failed" else "sign in failed"
                )
        }
    }
}

class SecureStorageSessionManager(private val secureStorage: SecureStorage) : SessionManager {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun saveSession(session: UserSession) {
        secureStorage.write(KEY, json.encodeToString(UserSession.serializer(), session))
    }

    override suspend fun loadSession(): UserSession =
        loadSessionOrNull() ?: error("No stored Supabase session")

    override suspend fun loadSessionOrNull(): UserSession? {
        val stored = secureStorage.read(KEY) ?: return null
        return runCatching { json.decodeFromString(UserSession.serializer(), stored) }.getOrNull()
    }

    override suspend fun deleteSession() {
        secureStorage.delete(KEY)
    }

    private companion object {
        const val KEY = "supabase_session"
    }
}
