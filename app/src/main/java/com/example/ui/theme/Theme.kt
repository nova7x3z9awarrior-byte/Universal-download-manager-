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

private val UdmAmoledColorScheme = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = TextPrimary,
    primaryContainer = ElectricBlueContainer,
    onPrimaryContainer = ElectricBlueMuted,
    secondary = ElectricBlueMuted,
    onSecondary = UdmBgMain,
    secondaryContainer = UdmSurfaceElevated,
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
    surfaceContainerLowest = UdmBgMain,
    surfaceContainerLow = UdmBgSecondary,
    surfaceContainer = UdmSurfaceRaised,
    surfaceContainerHigh = UdmSurfaceElevated,
    surfaceContainerHighest = UdmSurfaceElevated,
    outline = HairlineBorder,
    outlineVariant = SubtleDivider,
    error = ErrorRed,
    onError = TextPrimary,
    errorContainer = ErrorContainer,
    onErrorContainer = ErrorRed
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(16.dp)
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
        colorScheme = UdmAmoledColorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
