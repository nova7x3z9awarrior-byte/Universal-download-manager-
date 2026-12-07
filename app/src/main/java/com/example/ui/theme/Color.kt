package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// UDM AMOLED Black Color Palette
val UdmBgMain = Color(0xFF000000)
val UdmBgSecondary = Color(0xFF080808)
val UdmSurfaceRaised = Color(0xFF111111)
val UdmSurfaceRecessed = Color(0xFF080808)
val UdmSurfaceElevated = Color(0xFF181818)

// Crisp solid hairline dividers and borders
val EmbossHighlight = Color(0xFF252525)
val EmbossShadow = Color(0xFF252525)
val EmbossRecessHighlight = Color(0xFF252525)

val HairlineBorder = Color(0xFF252525)
val SubtleDivider = Color(0xFF252525)

// Compatibility surface aliases mapped cleanly to AMOLED solid surfaces
val PrimaryBackground = UdmBgMain
val SecondaryBackground = UdmBgSecondary
val EmbossedRaised = UdmSurfaceRaised
val EmbossedRecessed = UdmSurfaceRecessed
val RecessedBackground = UdmSurfaceRecessed
val EmbossedHighlight = HairlineBorder
val EmbossedBorder = HairlineBorder
val EmbossedDivider = SubtleDivider

val AmoledBlack = UdmBgMain
val CharcoalDark = UdmBgSecondary
val GraphiteSurface = UdmSurfaceRaised
val CharcoalElevated = UdmSurfaceElevated
val CharcoalSubtle = Color(0xFF181818)

// Selective Electric Blue Primary Accent (#2196F3)
val ElectricBlue = Color(0xFF2196F3)
val ElectricBluePressed = Color(0xFF1976D2)
val ElectricBlueMuted = Color(0xFF42A5F5)
val ElectricBlueContainer = Color(0xFF0B2239)
val ElectricBlueSubtleTint = Color(0xFF071624)

// Preserve legacy accent identifiers mapped cleanly to Electric Blue
val AmberPrimary = ElectricBlue
val AmberPressed = ElectricBluePressed
val AmberMuted = ElectricBlueMuted
val AmberContainer = ElectricBlueContainer
val AmberSubtleTint = ElectricBlueSubtleTint

val TextPrimary = Color(0xFFFFFFFF)
val TextSecondary = Color(0xFFB3B3B3)
val TextTertiary = Color(0xFF666666)
val TextDisabled = Color(0xFF666666)

val SuccessGreen = Color(0xFF2FBF71)
val SuccessContainer = Color(0xFF0E2C1C)
val ErrorRed = Color(0xFFE05260)
val ErrorContainer = Color(0xFF2E1216)
val WarningOrange = Color(0xFFFF9800)

// AMOLED Dialog tokens + explicit orange warning note color
val DialogLightSurface = UdmSurfaceRaised
val DialogLightElevated = UdmSurfaceElevated
val DialogLightCard = UdmSurfaceElevated
val DialogLightBorder = HairlineBorder
val DialogLightInk = TextPrimary
val DialogLightText = TextPrimary
val DialogLightSubInk = TextSecondary
val DialogLightSubtext = TextSecondary
val DialogAmberNoteBg = Color(0xFF1A1104)
val DialogAmberNoteInk = WarningOrange
val DialogWarningOrange = WarningOrange
