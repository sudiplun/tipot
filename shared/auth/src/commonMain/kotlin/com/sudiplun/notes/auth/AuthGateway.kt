package com.sudiplun.notes.auth

import com.sudiplun.notes.core.SecureStorage
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.serialization.json.Json

/** Email/password auth over supabase-kt, with the Flutter app's error mapping. */
interface AuthGateway {
    /** Waits for the persisted session to be restored. */
    suspend fun ready()

    suspend fun userId(): String?
    suspend fun email(): String?

    suspend fun signIn(email: String, password: String): AuthOutcome
    suspend fun signUp(email: String, password: String): AuthOutcome
    suspend fun signOut()
}

/**
 * Port of `page_signin.dart`: email/password sign-in and sign-up.
 *
 * Error strings are matched case-insensitively because supabase-kt surfaces
 * GoTrue's message (`invalid login credentials`, `User already registered`, …)
 * without a typed error enum.
 */
class SupabaseAuthGateway(private val supabase: SupabaseClient) : AuthGateway {

    override suspend fun ready() {
        supabase.auth.awaitInitialization()
    }

    override suspend fun userId(): String? = supabase.auth.currentUserOrNull()?.id

    override suspend fun email(): String? = supabase.auth.currentUserOrNull()?.email

    override suspend fun signIn(email: String, password: String): AuthOutcome = try {
        supabase.auth.signInWith(Email) {
            this.email = email
            this.password = password
        }
        if (userId() == null) AuthOutcome.Failed("no session") else AuthOutcome.Success
    } catch (t: Throwable) {
        mapError(t, creatingAccount = false)
    }

    override suspend fun signUp(email: String, password: String): AuthOutcome = try {
        supabase.auth.signUpWith(Email) {
            this.email = email
            this.password = password
        }
        // With "Confirm email" on, GoTrue returns a user but no session.
        if (userId() == null) AuthOutcome.ConfirmationRequired else AuthOutcome.Success
    } catch (t: Throwable) {
        mapError(t, creatingAccount = true)
    }

    override suspend fun signOut() {
        supabase.auth.signOut()
    }

    private fun mapError(t: Throwable, creatingAccount: Boolean): AuthOutcome {
        val message = (t.message ?: "").lowercase()
        return when {
            message.contains("already registered") ||
                message.contains("user_already_exists") -> AuthOutcome.EmailInUse
            message.contains("weak_password") ||
                message.contains("password should be") -> AuthOutcome.WeakPassword
            message.contains("invalid login credentials") -> AuthOutcome.InvalidCredentials
            message.contains("rate limit") ||
                message.contains("too many requests") -> AuthOutcome.TooManyAttempts
            else -> AuthOutcome.Failed(
                t.message ?: if (creatingAccount) "sign up failed" else "sign in failed",
            )
        }
    }
}

/**
 * Session persistence in the app's secure storage.
 *
 * supabase-kt's default manager expects a platform `Settings` store; keeping
 * the session JSON in [SecureStorage] gives desktop and Android the same
 * encrypted-at-rest behaviour as the Flutter app's `flutter_secure_storage`
 * and avoids a second storage backend.
 */
class SecureStorageSessionManager(
    private val secureStorage: SecureStorage,
) : SessionManager {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun saveSession(session: UserSession) {
        secureStorage.write(KEY, json.encodeToString(UserSession.serializer(), session))
    }

    // supabase-kt 3.9 split this into a non-null `loadSession` and a
    // nullable `loadSessionOrNull`; the absent-session case must stay null.
    override suspend fun loadSession(): UserSession =
        loadSessionOrNull() ?: error("No stored Supabase session")

    override suspend fun loadSessionOrNull(): UserSession? {
        val stored = secureStorage.read(KEY) ?: return null
        return runCatching {
            json.decodeFromString(UserSession.serializer(), stored)
        }.getOrNull()
    }

    override suspend fun deleteSession() {
        secureStorage.delete(KEY)
    }

    private companion object {
        const val KEY = "supabase_session"
    }
}
