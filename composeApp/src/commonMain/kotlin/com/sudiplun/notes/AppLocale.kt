package com.sudiplun.notes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * The app locale chosen in Settings, as a BCP 47 language tag, or null to
 * follow the device locale. Compose resources have no public runtime-locale
 * API yet, so each platform changes its own default locale instead, as the
 * Kotlin Multiplatform guide recommends.
 */
expect object LocalAppLocale {
    val current: String
        @Composable get

    @Composable
    infix fun provides(value: String?): ProvidedValue<*>
}

/**
 * Applies [language], the code chosen in Settings, to the platform locale
 * and recreates the subtree so every `stringResource` resolves again. A null
 * language restores the device locale; an RTL language also flips the layout
 * direction, like Flutter's `MaterialApp.locale`.
 */
@Composable
fun AppLocale(language: String?, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalAppLocale provides language,
        LocalLayoutDirection provides when {
            language == null -> LocalLayoutDirection.current
            language in RTL_LANGUAGES -> LayoutDirection.Rtl
            else -> LayoutDirection.Ltr
        },
    ) {
        key(language) { content() }
    }
}

/** The ARB languages written right-to-left. */
private val RTL_LANGUAGES = setOf("ar", "fa", "he")
