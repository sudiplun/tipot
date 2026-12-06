package com.sudiplun.notes

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import org.jetbrains.compose.resources.stringResource

@Composable
private fun SeedDefaults(services: AppServices) {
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
fun App(services: AppServices) {
    val settings = remember(services) { AppSettings() }
    LaunchedEffect(services) { services.start() }
    LaunchedEffect(services) {
        val container = services.sync ?: return@LaunchedEffect
        runCatching { container.start() }
        settings.load(container.settings)
        if (settings.loggingEnabled) {
            services.logFile?.appendLine("NoteSafe [App] [INFO] App started")
        }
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
