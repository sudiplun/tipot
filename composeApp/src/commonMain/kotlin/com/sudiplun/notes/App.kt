package com.sudiplun.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sudiplun.notes.account.AccountFlow
import com.sudiplun.notes.account.AccountUiState
import com.sudiplun.notes.core.model.Category
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.selectGroupToViewNotes
import com.sudiplun.notes.resources.signOutButtonLabel
import org.jetbrains.compose.resources.stringResource

/**
 * Shell for the Compose Multiplatform rewrite.
 *
 * Until the app has a Supabase configuration it runs offline-only and shows the
 * preview list. With [AppServices.account] the sign-in, device-registration and
 * key-setup screens run first, and the shell appears once the sync session is
 * filled. Phase 5 replaces the list with the ported pages (home, categories,
 * groups, items, media, settings).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(
    services: AppServices,
    categories: List<Category> = previewCategories(),
) {
    LaunchedEffect(services) { services.start() }
    CompositionLocalProvider(LocalAppServices provides services) {
        MaterialTheme {
            val account = services.account
            if (account == null) {
                HomeShell(categories)
            } else {
                LaunchedEffect(account) { account.start() }
                val state by account.state.collectAsState()
                if (state is AccountUiState.Ready) {
                    HomeShell(categories, onSignOut = account::signOut)
                } else {
                    AccountFlow(account)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeShell(
    categories: List<Category>,
    onSignOut: (() -> Unit)? = null,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Note Safe") },
                actions = {
                    if (onSignOut != null) {
                        TextButton(onClick = onSignOut) {
                            Text(stringResource(Res.string.signOutButtonLabel))
                        }
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text(
                    stringResource(Res.string.selectGroupToViewNotes),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            items(categories) { category ->
                Card {
                    Column(Modifier.padding(16.dp)) {
                        Text(category.title, style = MaterialTheme.typography.titleMedium)
                        Text(category.color, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

private fun previewCategories(): List<Category> = listOf(
    Category(id = "1", title = "Notes", color = "#6C5CE7", position = 0),
    Category(id = "2", title = "Tasks", color = "#00B894", position = 1000),
)
