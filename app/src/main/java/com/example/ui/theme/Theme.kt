package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val AmoledColorScheme = darkColorScheme(
    primary = AmberPrimary,
    onPrimary = AmoledBlack,
    primaryContainer = AmberContainer,
    onPrimaryContainer = AmberPrimary,
    secondary = AmberMuted,
    onSecondary = AmoledBlack,
    secondaryContainer = CharcoalElevated,
    onSecondaryContainer = TextPrimary,
    tertiary = SuccessGreen,
    onTertiary = AmoledBlack,
    tertiaryContainer = SuccessContainer,
    onTertiaryContainer = SuccessGreen,
    background = AmoledBlack,
    onBackground = TextPrimary,
    surface = GraphiteSurface,
    onSurface = TextPrimary,
    surfaceVariant = CharcoalElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = AmoledBlack,
    surfaceContainerLow = CharcoalDark,
    surfaceContainer = GraphiteSurface,
    surfaceContainerHigh = CharcoalElevated,
    surfaceContainerHighest = CharcoalSubtle,
    outline = HairlineBorder,
    outlineVariant = SubtleDivider,
    error = ErrorRed,
    onError = TextPrimary,
    errorContainer = ErrorContainer,
    onErrorContainer = ErrorRed
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun UniversalDownloaderTheme(
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = false
                    isAppearanceLightNavigationBars = false
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = AmoledColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
