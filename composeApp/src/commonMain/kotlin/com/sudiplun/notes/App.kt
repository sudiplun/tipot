package com.sudiplun.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.seedCategoryTasks
import com.sudiplun.notes.resources.seedGroupFitness
import com.sudiplun.notes.resources.seedGroupNotes
import com.sudiplun.notes.resources.seedItemMeditation
import com.sudiplun.notes.resources.seedItemMorningWorkout
import com.sudiplun.notes.resources.seedItemSteps
import com.sudiplun.notes.resources.seedItemWater
import com.sudiplun.notes.resources.seedItemWelcome
import com.sudiplun.notes.theme.NoteSafeTheme
import org.jetbrains.compose.resources.stringResource

@Composable
private fun SeedDefaults(services: AppServices) {
    val notesGroupTitle = stringResource(Res.string.seedGroupNotes)
    val welcomeText = stringResource(Res.string.seedItemWelcome)
    val tasksCategoryTitle = stringResource(Res.string.seedCategoryTasks)
    val fitnessGroupTitle = stringResource(Res.string.seedGroupFitness)
    val tasks =
        listOf(
            stringResource(Res.string.seedItemMorningWorkout),
            stringResource(Res.string.seedItemMeditation),
            stringResource(Res.string.seedItemWater),
            stringResource(Res.string.seedItemSteps),
        )
    LaunchedEffect(services.sync) {
        val container = services.sync ?: return@LaunchedEffect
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

@Composable
private fun StartupScreen() {
    Box(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
fun App(services: AppServices) {
    val settings = remember(services) { AppSettings() }
    // Compose the home screen only once the stored settings are loaded: rendering it with the
    // defaults first made the font size and theme visibly jump a moment after launch.
    var ready by remember(services) { mutableStateOf(false) }
    LaunchedEffect(services) { services.start() }
    LaunchedEffect(services) {
        val container = services.sync
        if (container != null) {
            runCatching { container.start() }
            settings.load(container.settings)
        }
        if (settings.loggingEnabled) {
            services.logFile?.appendLine("NoteSafe [App] [INFO] App started")
        }
        ready = true
    }

    val dark = settings.darkMode ?: isSystemInDarkTheme()
    val density = LocalDensity.current

    CompositionLocalProvider(
        LocalAppServices provides services,
        LocalDensity provides Density(density.density, settings.fontScale.toFloat()),
    ) {
        AppLocale(settings.locale) {
            NoteSafeTheme(darkTheme = dark, amoledDark = settings.amoledDark) {
                if (!ready) {
                    StartupScreen()
                } else {
                    val account = services.account
                    if (account != null) {
                        LaunchedEffect(account) { account.start() }
                    }
                    SeedDefaults(services)
                    HomeScreen(
                        services,
                        onSignOut = account?.let { it::signOut },
                        settings = settings,
                    )
                }
            }
        }
    }
}
