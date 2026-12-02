package com.sudiplun.notes

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.sudiplun.notes.account.AccountFlow
import com.sudiplun.notes.account.AccountUiState

/**
 * Shell for the Compose Multiplatform rewrite.
 *
 * Without [AppServices.account] the app runs offline-only and goes straight to
 * the home screen. With it, the sign-in, device-registration and key-setup
 * screens run first, and the home screen appears once the sync session is
 * filled. The remaining pages of the Flutter app (note editing, media, search,
 * archive, settings) are the rest of Phase 5.
 */
@Composable
fun App(services: AppServices) {
    LaunchedEffect(services) { services.start() }
    CompositionLocalProvider(LocalAppServices provides services) {
        MaterialTheme {
            val account = services.account
            if (account == null) {
                HomeScreen(services.sync?.notes)
            } else {
                LaunchedEffect(account) { account.start() }
                val state by account.state.collectAsState()
                if (state is AccountUiState.Ready) {
                    HomeScreen(services.sync?.notes, onSignOut = account::signOut)
                } else {
                    AccountFlow(account)
                }
            }
        }
    }
}
