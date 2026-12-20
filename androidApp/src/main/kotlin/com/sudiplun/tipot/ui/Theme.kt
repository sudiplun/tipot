package com.sudiplun.tipot.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.sudiplun.tipot.R

object AppColors {
    val SeedCyan = Color(0xFF00BCD4)
    val SubtitleGrey = Color(0xFF9E9E9E)
    val PlanBadgeRed = Color(0xFFF44336)

    val LightColorScheme =
        lightColorScheme(
            primary = Color(0xFF006874),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFF9EEFFD),
            onPrimaryContainer = Color(0xFF001F24),
            secondary = Color(0xFF4A6267),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFCDE7EC),
            onSecondaryContainer = Color(0xFF051F23),
            tertiary = Color(0xFF525E7D),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFDAE2FF),
            onTertiaryContainer = Color(0xFF0E1B37),
            error = Color(0xFFBA1A1A),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
            background = Color(0xFFF5FAFB),
            onBackground = Color(0xFF171D1E),
            surface = Color(0xFFF5FAFB),
            onSurface = Color(0xFF171D1E),
            surfaceVariant = Color(0xFFDBE4E6),
            onSurfaceVariant = Color(0xFF3F484A),
            outline = Color(0xFF6F797A),
            outlineVariant = Color(0xFFBFC8CA),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFEFF5F6),
            surfaceContainer = Color(0xFFE9EFF0),
            surfaceContainerHigh = Color(0xFFE3E9EA),
            surfaceContainerHighest = Color(0xFFDEE3E5),
        )

    val DarkColorScheme =
        darkColorScheme(
            primary = Color(0xFF82D3E0),
            onPrimary = Color(0xFF00363D),
            primaryContainer = Color(0xFF004F58),
            onPrimaryContainer = Color(0xFF9EEFFD),
            secondary = Color(0xFFB1CBD0),
            onSecondary = Color(0xFF1C3438),
            secondaryContainer = Color(0xFF334B4F),
            onSecondaryContainer = Color(0xFFCDE7EC),
            tertiary = Color(0xFFBAC6EA),
            onTertiary = Color(0xFF24304D),
            tertiaryContainer = Color(0xFF3B4664),
            onTertiaryContainer = Color(0xFFDAE2FF),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
            background = Color(0xFF0E1415),
            onBackground = Color(0xFFDEE3E5),
            surface = Color(0xFF0E1415),
            onSurface = Color(0xFFDEE3E5),
            surfaceVariant = Color(0xFF3F484A),
            onSurfaceVariant = Color(0xFFBFC8CA),
            outline = Color(0xFF899294),
            outlineVariant = Color(0xFF3F484A),
            surfaceContainerLowest = Color(0xFF090F10),
            surfaceContainerLow = Color(0xFF171D1E),
            surfaceContainer = Color(0xFF1B2122),
            surfaceContainerHigh = Color(0xFF252B2C),
            surfaceContainerHighest = Color(0xFF303637),
        )

    val AmoledColorScheme =
        DarkColorScheme.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainer = Color(0xFF121212),
            surfaceContainerHigh = Color(0xFF1A1A1A),
            surfaceContainerHighest = Color(0xFF222222),
        )
}

object AppDimens {
    const val AppBarTitleFontSize = 18f
    const val EmptyStateOuterPadding = 8
    const val EmptyStateInnerPadding = 12
    const val ListTileContentStartPadding = 16
    const val ListTileContentEndPadding = 24
    const val ListTileMinVerticalPadding = 8
    const val ListTileHorizontalTitleGap = 20
    const val GroupDotPadding = 10
    const val GroupDotSize = 14
    const val CategoryIconPadding = 5
    const val AvatarColorAlpha = 0.8f
    const val RowTitleFontSize = 15f
    const val RowSubtitleFontSize = 12f
    const val CategoryGroupsTopPadding = 12
    const val CategoryEditIconPadding = 8
    const val DateHeaderVerticalMargin = 10
    const val DateHeaderPadding = 8
    const val DateHeaderRadius = 18
    const val DateHeaderAlpha = 0.3f
    const val DateHeaderFontSize = 12f
    const val NoteBubbleMarginHorizontal = 10
    const val NoteBubbleMarginVertical = 5
    const val NoteBubblePadding = 8
    const val NoteBubbleRadius = 20
    const val NoteTextStartGap = 4
    const val NoteMetaIconSize = 12
    const val NoteMetaIconGap = 2
    const val NoteMetaTimeGap = 4
    const val NoteMetaTimeFontSize = 10f
    const val NoteMetaAlpha = 0.6f
    const val BottomInputBarPadding = 8
    const val BottomInputMinHeight = 55
    const val BottomInputRadius = 25
    const val BottomInputBorderWidth = 0.5f
    const val BottomInputPaddingHorizontal = 15
    const val BottomInputPaddingVertical = 10
    const val BottomActionOuterPadding = 4
    const val BottomActionButtonSize = 44
}

private val InterFontFamily =
    FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
        Font(R.font.inter_bold, FontWeight.Bold),
    )

private fun interTypography(): Typography {
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = InterFontFamily),
        displayMedium = base.displayMedium.copy(fontFamily = InterFontFamily),
        displaySmall = base.displaySmall.copy(fontFamily = InterFontFamily),
        headlineLarge = base.headlineLarge.copy(fontFamily = InterFontFamily),
        headlineMedium = base.headlineMedium.copy(fontFamily = InterFontFamily),
        headlineSmall = base.headlineSmall.copy(fontFamily = InterFontFamily),
        titleLarge = base.titleLarge.copy(fontFamily = InterFontFamily),
        titleMedium = base.titleMedium.copy(fontFamily = InterFontFamily),
        titleSmall = base.titleSmall.copy(fontFamily = InterFontFamily),
        bodyLarge = base.bodyLarge.copy(fontFamily = InterFontFamily),
        bodyMedium = base.bodyMedium.copy(fontFamily = InterFontFamily),
        bodySmall = base.bodySmall.copy(fontFamily = InterFontFamily),
        labelLarge = base.labelLarge.copy(fontFamily = InterFontFamily),
        labelMedium = base.labelMedium.copy(fontFamily = InterFontFamily),
        labelSmall = base.labelSmall.copy(fontFamily = InterFontFamily),
    )
}

@Composable
fun TipotTheme(darkMode: Boolean, amoled: Boolean, content: @Composable () -> Unit) {
    val colors =
        when {
            !darkMode -> AppColors.LightColorScheme
            amoled -> AppColors.AmoledColorScheme
            else -> AppColors.DarkColorScheme
        }
    MaterialTheme(colorScheme = colors, typography = interTypography(), content = content)
}
