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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sudiplun.notes.core.model.Category
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.selectGroupToViewNotes
import org.jetbrains.compose.resources.stringResource

/**
 * Shell for the Compose Multiplatform rewrite. Phase 5 replaces this with the
 * ported pages (auth, home, categories, groups, items, media, settings).
 *
 * Platform services are constructed by the entry point (`MainActivity` or
 * `main.kt`) and published to screens through [LocalAppServices]; [App] only
 * arms background sync once the shell enters composition.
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
            Scaffold(
                topBar = { TopAppBar(title = { Text("Note Safe") }) },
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
    }
}

private fun previewCategories(): List<Category> = listOf(
    Category(id = "1", title = "Notes", color = "#6C5CE7", position = 0),
    Category(id = "2", title = "Tasks", color = "#00B894", position = 1000),
)
