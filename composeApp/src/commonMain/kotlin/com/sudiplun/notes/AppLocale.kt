package com.sudiplun.notes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

expect object LocalAppLocale {
    val current: String
        @Composable get

    @Composable infix fun provides(value: String?): ProvidedValue<*>
}

@Composable
fun AppLocale(language: String?, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalAppLocale provides language,
        LocalLayoutDirection provides
            when {
                language == null -> LocalLayoutDirection.current
                language in RTL_LANGUAGES -> LayoutDirection.Rtl
                else -> LayoutDirection.Ltr
            },
    ) {
        key(language) { content() }
    }
}

private val RTL_LANGUAGES = setOf("ar", "fa", "he")
