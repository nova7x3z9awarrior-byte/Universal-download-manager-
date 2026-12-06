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

private val UdmEmbossedColorScheme = darkColorScheme(
    primary = AmberPrimary,
    onPrimary = UdmBgMain,
    primaryContainer = AmberContainer,
    onPrimaryContainer = AmberPrimary,
    secondary = AmberMuted,
    onSecondary = UdmBgMain,
    secondaryContainer = UdmSurfaceRaised,
    onSecondaryContainer = TextPrimary,
    tertiary = SuccessGreen,
    onTertiary = UdmBgMain,
    tertiaryContainer = SuccessContainer,
    onTertiaryContainer = SuccessGreen,
    background = UdmBgMain,
    onBackground = TextPrimary,
    surface = UdmSurfaceRaised,
    onSurface = TextPrimary,
    surfaceVariant = UdmSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = UdmSurfaceRecessed,
    surfaceContainerLow = UdmBgSecondary,
    surfaceContainer = UdmSurfaceRaised,
    surfaceContainerHigh = UdmSurfaceElevated,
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
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp)
)

@Composable
fun UdmTheme(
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
        colorScheme = UdmEmbossedColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
