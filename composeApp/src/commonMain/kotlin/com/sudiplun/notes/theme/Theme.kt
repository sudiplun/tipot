package com.sudiplun.notes.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.sudiplun.notes.resources.Res
import com.sudiplun.notes.resources.inter_bold
import com.sudiplun.notes.resources.inter_medium
import com.sudiplun.notes.resources.inter_regular
import com.sudiplun.notes.resources.inter_semibold
import org.jetbrains.compose.resources.Font

@Composable
fun interFontFamily(): FontFamily =
    FontFamily(
        Font(Res.font.inter_regular, FontWeight.Normal),
        Font(Res.font.inter_medium, FontWeight.Medium),
        Font(Res.font.inter_semibold, FontWeight.SemiBold),
        Font(Res.font.inter_bold, FontWeight.Bold),
    )

@Composable
fun noteSafeTypography(): Typography {
    val inter = interFontFamily()
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = inter),
        displayMedium = base.displayMedium.copy(fontFamily = inter),
        displaySmall = base.displaySmall.copy(fontFamily = inter),
        headlineLarge = base.headlineLarge.copy(fontFamily = inter),
        headlineMedium = base.headlineMedium.copy(fontFamily = inter),
        headlineSmall = base.headlineSmall.copy(fontFamily = inter),
        titleLarge = base.titleLarge.copy(fontFamily = inter),
        titleMedium = base.titleMedium.copy(fontFamily = inter),
        titleSmall = base.titleSmall.copy(fontFamily = inter),
        bodyLarge = base.bodyLarge.copy(fontFamily = inter),
        bodyMedium = base.bodyMedium.copy(fontFamily = inter),
        bodySmall = base.bodySmall.copy(fontFamily = inter),
        labelLarge = base.labelLarge.copy(fontFamily = inter),
        labelMedium = base.labelMedium.copy(fontFamily = inter),
        labelSmall = base.labelSmall.copy(fontFamily = inter),
    )
}

@Composable
fun NoteSafeTheme(
    darkTheme: Boolean,
    amoledDark: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme =
        when {
            !darkTheme -> AppColors.LightColorScheme
            amoledDark -> AppColors.AmoledColorScheme
            else -> AppColors.DarkColorScheme
        }
    MaterialTheme(colorScheme = colorScheme, typography = noteSafeTypography(), content = content)
}
