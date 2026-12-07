package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.domain.model.AccentColorOption

@Immutable
data class UdmColors(
    val isDark: Boolean,
    val bgMain: Color,
    val bgSecondary: Color,
    val surfaceRaised: Color,
    val surfaceRecessed: Color,
    val surfaceElevated: Color,
    val hairlineBorder: Color,
    val subtleDivider: Color,
    val accent: Color,
    val accentPressed: Color,
    val accentMuted: Color,
    val accentContainer: Color,
    val accentSubtleTint: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val successGreen: Color,
    val successContainer: Color,
    val errorRed: Color,
    val errorContainer: Color,
    val warningOrange: Color,
    val dialogWarningNoteBg: Color,
    val scrimColor: Color
)

fun accentColorValue(option: AccentColorOption): Color = Color(option.primaryHex)

fun buildUdmColors(isDark: Boolean, accentOption: AccentColorOption): UdmColors {
    val accent = Color(accentOption.primaryHex)
    val accentPressed = Color(accentOption.pressedHex)

    return if (isDark) {
        val accentContainer = when (accentOption) {
            AccentColorOption.BLUE -> Color(0xFF0B2540)
            AccentColorOption.TEAL -> Color(0xFF0A2B28)
            AccentColorOption.EMERALD -> Color(0xFF0A2E20)
            AccentColorOption.INDIGO -> Color(0xFF141B3E)
            AccentColorOption.ORANGE -> Color(0xFF331D08)
            AccentColorOption.CRIMSON -> Color(0xFF381014)
        }
        val accentSubtle = accent.copy(alpha = 0.12f)
        val accentMuted = accent.copy(alpha = 0.85f)
        UdmColors(
            isDark = true,
            bgMain = Color(0xFF000000),
            bgSecondary = Color(0xFF0B0C0F),
            surfaceRaised = Color(0xFF121418),
            surfaceRecessed = Color(0xFF16181E),
            surfaceElevated = Color(0xFF1C1F26),
            hairlineBorder = Color(0xFF272B35),
            subtleDivider = Color(0xFF1F232B),
            accent = accent,
            accentPressed = accentPressed,
            accentMuted = accentMuted,
            accentContainer = accentContainer,
            accentSubtleTint = accentSubtle,
            onAccent = Color.White,
            textPrimary = Color(0xFFF5F7FA),
            textSecondary = Color(0xFFAAB2BF),
            textTertiary = Color(0xFF707887),
            successGreen = Color(0xFF2FBF71),
            successContainer = Color(0xFF0E2C1C),
            errorRed = Color(0xFFEF5350),
            errorContainer = Color(0xFF311214),
            warningOrange = Color(0xFFFF9800),
            dialogWarningNoteBg = Color(0xFF1E1405),
            scrimColor = Color.Black.copy(alpha = 0.65f)
        )
    } else {
        val accentContainer = accent.copy(alpha = 0.12f)
        val accentSubtle = accent.copy(alpha = 0.08f)
        val accentMuted = accentPressed
        UdmColors(
            isDark = false,
            bgMain = Color(0xFFFFFFFF),
            bgSecondary = Color(0xFFF4F6F9),
            surfaceRaised = Color(0xFFFFFFFF),
            surfaceRecessed = Color(0xFFF0F2F6),
            surfaceElevated = Color(0xFFF6F8FB),
            hairlineBorder = Color(0xFFDCE1EA),
            subtleDivider = Color(0xFFE6EAF0),
            accent = accent,
            accentPressed = accentPressed,
            accentMuted = accentMuted,
            accentContainer = accentContainer,
            accentSubtleTint = accentSubtle,
            onAccent = Color.White,
            textPrimary = Color(0xFF12151C),
            textSecondary = Color(0xFF5A6270),
            textTertiary = Color(0xFF8B93A1),
            successGreen = Color(0xFF1E9E58),
            successContainer = Color(0xFFE7F6EE),
            errorRed = Color(0xFFD32F2F),
            errorContainer = Color(0xFFFDECEA),
            warningOrange = Color(0xFFE65100),
            dialogWarningNoteBg = Color(0xFFFFF4E5),
            scrimColor = Color.Black.copy(alpha = 0.42f)
        )
    }
}

val LocalUdmColors = staticCompositionLocalOf {
    buildUdmColors(isDark = false, accentOption = AccentColorOption.BLUE)
}

// Dynamic theme-aware color tokens read cleanly across all composables
val UdmBgMain: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.bgMain
val UdmBgSecondary: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.bgSecondary
val UdmSurfaceRaised: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.surfaceRaised
val UdmSurfaceRecessed: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.surfaceRecessed
val UdmSurfaceElevated: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.surfaceElevated

val HairlineBorder: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.hairlineBorder
val SubtleDivider: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.subtleDivider

val PrimaryBackground: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.bgMain
val SecondaryBackground: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.bgSecondary
val EmbossedRaised: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.surfaceRaised
val EmbossedRecessed: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.surfaceRecessed
val RecessedBackground: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.surfaceRecessed
val EmbossedHighlight: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.hairlineBorder
val EmbossedBorder: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.hairlineBorder
val EmbossedDivider: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.subtleDivider

val AmoledBlack: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.bgMain
val CharcoalDark: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.bgSecondary
val GraphiteSurface: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.surfaceRaised
val CharcoalElevated: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.surfaceElevated

val ElectricBlue: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.accent
val ElectricBluePressed: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.accentPressed
val ElectricBlueMuted: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.accentMuted
val ElectricBlueContainer: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.accentContainer
val ElectricBlueSubtleTint: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.accentSubtleTint

val AmberPrimary: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.accent
val AmberPressed: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.accentPressed
val AmberMuted: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.accentMuted
val AmberContainer: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.accentContainer
val AmberSubtleTint: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.accentSubtleTint
val OnAccent: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.onAccent

val TextPrimary: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.textPrimary
val TextSecondary: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.textSecondary
val TextTertiary: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.textTertiary
val TextDisabled: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.textTertiary

val SuccessGreen: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.successGreen
val SuccessContainer: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.successContainer
val ErrorRed: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.errorRed
val ErrorContainer: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.errorContainer
val WarningOrange: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.warningOrange
val DialogWarningOrange: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.warningOrange
val DialogAmberNoteBg: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.dialogWarningNoteBg
val ScrimOverlayColor: Color
    @Composable @ReadOnlyComposable get() = LocalUdmColors.current.scrimColor
