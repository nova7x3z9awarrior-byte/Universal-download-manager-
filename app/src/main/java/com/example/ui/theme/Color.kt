package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// UDM Embossed UI Color Palette
val UdmBgMain = Color(0xFF080808)
val UdmBgSecondary = Color(0xFF101010)
val UdmSurfaceRaised = Color(0xFF181818)
val UdmSurfaceRecessed = Color(0xFF090909)
val UdmSurfaceElevated = Color(0xFF202022)

// Tactile embossed edge highlights and shadows
val EmbossHighlight = Color(0xFF323236)
val EmbossShadow = Color(0xFF020203)
val EmbossRecessHighlight = Color(0xFF2A2A2E)

val HairlineBorder = Color(0xFF292929)
val SubtleDivider = Color(0xFF292929)

// Compatibility aliases mapped cleanly to UDM solid surfaces
val PrimaryBackground = UdmBgMain
val SecondaryBackground = UdmBgSecondary
val EmbossedRaised = UdmSurfaceRaised
val EmbossedRecessed = UdmSurfaceRecessed
val RecessedBackground = UdmSurfaceRecessed
val EmbossedHighlight = EmbossHighlight
val EmbossedBorder = HairlineBorder
val EmbossedDivider = SubtleDivider

val AmoledBlack = UdmBgMain
val CharcoalDark = UdmBgSecondary
val GraphiteSurface = UdmSurfaceRaised
val CharcoalElevated = UdmSurfaceElevated
val CharcoalSubtle = Color(0xFF242428)

val AmberPrimary = Color(0xFFFFB020)
val AmberPressed = Color(0xFFE09612)
val AmberMuted = Color(0xFFC68616)
val AmberContainer = Color(0xFF2B1E06)
val AmberSubtleTint = Color(0xFF1B1407)

val TextPrimary = Color(0xFFFFFFFF)
val TextSecondary = Color(0xFFB8B8B8)
val TextTertiary = Color(0xFF777777)

val SuccessGreen = Color(0xFF2FBF71)
val SuccessContainer = Color(0xFF0E2C1C)
val ErrorRed = Color(0xFFE05260)
val ErrorContainer = Color(0xFF2E1216)
val WarningOrange = Color(0xFFE58F24)

// High-contrast contrasting light surface for File(s) detected! dialog
val DialogLightSurface = Color(0xFFF6F6F8)
val DialogLightElevated = Color(0xFFFFFFFF)
val DialogLightCard = DialogLightElevated
val DialogLightBorder = Color(0xFFD6D6DC)
val DialogLightInk = Color(0xFF121214)
val DialogLightText = DialogLightInk
val DialogLightSubInk = Color(0xFF55555C)
val DialogLightSubtext = DialogLightSubInk
val DialogAmberNoteBg = Color(0xFFFFF4E0)
val DialogAmberNoteInk = Color(0xFFC25E00)
val DialogWarningOrange = DialogAmberNoteInk
