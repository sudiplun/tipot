package com.sudiplun.notes

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.sudiplun.notes.account.AccountFlow
import com.sudiplun.notes.account.AccountUiState
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.seedCategoryTasks
import com.sudiplun.notes.resources.seedGroupFitness
import com.sudiplun.notes.resources.seedGroupNotes
import com.sudiplun.notes.resources.seedItemMeditation
import com.sudiplun.notes.resources.seedItemMorningWorkout
import com.sudiplun.notes.resources.seedItemSteps
import com.sudiplun.notes.resources.seedItemWater
import com.sudiplun.notes.resources.seedItemWelcome
import org.jetbrains.compose.resources.stringResource

/**
 * Flutter's `createCategoryAndGroupsWithNotesOnFreshInstall`, run once the
 * container has opened the database. The seed strings are resolved here
 * through the composition (and so the app language) and passed down; the
 * store skips the seed when a marker or existing content says it already ran.
 */
@Composable
private fun SeedDefaults(services: AppServices) {
    // Resolved through the app language, so the seed content follows the
    // Settings language like every other string.
    val notesGroupTitle = stringResource(Res.string.seedGroupNotes)
    val welcomeText = stringResource(Res.string.seedItemWelcome)
    val tasksCategoryTitle = stringResource(Res.string.seedCategoryTasks)
    val fitnessGroupTitle = stringResource(Res.string.seedGroupFitness)
    val tasks = listOf(
        stringResource(Res.string.seedItemMorningWorkout),
        stringResource(Res.string.seedItemMeditation),
        stringResource(Res.string.seedItemWater),
        stringResource(Res.string.seedItemSteps),
    )
    LaunchedEffect(services.sync) {
        val container = services.sync ?: return@LaunchedEffect
        // start() is idempotent: it only opens the database once, and the
        // notes store exists only after it has.
        container.start()
        val notes = container.notes ?: return@LaunchedEffect
        notes.seedDefaults(
            notesGroupTitle = notesGroupTitle,
            welcomeText = welcomeText,
            tasksCategoryTitle = tasksCategoryTitle,
            fitnessGroupTitle = fitnessGroupTitle,
            tasks = tasks,
        )
    }
}

/**
 * Shell for the Compose Multiplatform rewrite.
 *
 * Without [AppServices.account] the app runs offline-only and goes straight to
 * the home screen. With it, the sign-in, device-registration and key-setup
 * screens run first, and the home screen appears once the sync session is
 * filled. The remaining pages of the Flutter app (note editing, media, search,
 * archive, settings) are the rest of Phase 5.
 *
 * Theme, font scale and language come from [AppSettings] (`ModelSetting`),
 * which the settings page writes, so the dark-mode switch, the 10% text
 * steps and the language choice take effect without a restart.
 */
@Composable
fun App(services: AppServices) {
    val settings = remember(services) { AppSettings() }
    LaunchedEffect(services) { services.start() }
    LaunchedEffect(services) {
        // start() is idempotent; awaiting it means the setting table is open.
        val container = services.sync ?: return@LaunchedEffect
        runCatching { container.start() }
        settings.load(container.settings)
    }

    val dark = settings.darkMode ?: isSystemInDarkTheme()
    val density = LocalDensity.current

    CompositionLocalProvider(
        LocalAppServices provides services,
        LocalDensity provides Density(density.density, settings.fontScale.toFloat()),
    ) {
        AppLocale(settings.locale) {
            MaterialTheme(
                colorScheme = if (dark) darkColorScheme() else lightColorScheme(),
            ) {
                val account = services.account
                if (account == null) {
                    HomeScreen(services, settings = settings)
                } else {
                    LaunchedEffect(account) { account.start() }
                    val state by account.state.collectAsState()
                    if (state is AccountUiState.Ready) {
                        SeedDefaults(services)
                        HomeScreen(
                            services,
                            onSignOut = account::signOut,
                            settings = settings,
                        )
                    } else {
                        AccountFlow(account)
                    }
                }
            }
        }
    }
}
