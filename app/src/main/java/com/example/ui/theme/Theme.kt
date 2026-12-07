package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.domain.model.AccentColorOption
import com.example.domain.model.ThemeMode

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp)
)

@Composable
fun UdmTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    accentColor: AccentColorOption = AccentColorOption.BLUE,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val palette = buildUdmColors(isDark = isDark, accentOption = accentColor)

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accentContainer,
            onPrimaryContainer = palette.accent,
            secondary = palette.accentMuted,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.surfaceElevated,
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.successGreen,
            onTertiary = palette.bgMain,
            tertiaryContainer = palette.successContainer,
            onTertiaryContainer = palette.successGreen,
            background = palette.bgMain,
            onBackground = palette.textPrimary,
            surface = palette.surfaceRaised,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            surfaceContainerLowest = palette.bgMain,
            surfaceContainerLow = palette.bgSecondary,
            surfaceContainer = palette.surfaceRaised,
            surfaceContainerHigh = palette.surfaceElevated,
            surfaceContainerHighest = palette.surfaceElevated,
            outline = palette.hairlineBorder,
            outlineVariant = palette.subtleDivider,
            error = palette.errorRed,
            onError = palette.onAccent,
            errorContainer = palette.errorContainer,
            onErrorContainer = palette.errorRed
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            primaryContainer = palette.accentContainer,
            onPrimaryContainer = palette.accentPressed,
            secondary = palette.accentMuted,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.surfaceElevated,
            onSecondaryContainer = palette.textPrimary,
            tertiary = palette.successGreen,
            onTertiary = palette.bgMain,
            tertiaryContainer = palette.successContainer,
            onTertiaryContainer = palette.successGreen,
            background = palette.bgMain,
            onBackground = palette.textPrimary,
            surface = palette.surfaceRaised,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            surfaceContainerLowest = palette.bgMain,
            surfaceContainerLow = palette.bgSecondary,
            surfaceContainer = palette.surfaceRaised,
            surfaceContainerHigh = palette.surfaceElevated,
            surfaceContainerHighest = palette.surfaceElevated,
            outline = palette.hairlineBorder,
            outlineVariant = palette.subtleDivider,
            error = palette.errorRed,
            onError = palette.onAccent,
            errorContainer = palette.errorContainer,
            onErrorContainer = palette.errorRed
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !isDark
                    isAppearanceLightNavigationBars = !isDark
                }
            }
        }
    }

    CompositionLocalProvider(LocalUdmColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
