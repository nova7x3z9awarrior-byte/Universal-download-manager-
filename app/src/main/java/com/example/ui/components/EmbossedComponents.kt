package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalUdmColors

/**
 * Clean, flat 1DM-inspired surface without unnecessary borders or boxed strokes.
 * A subtle border is only applied when explicitly requested (e.g., active selection state).
 */
@Composable
fun EmbossedSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
    shape: Shape = RoundedCornerShape(cornerRadius),
    backgroundColor: Color = LocalUdmColors.current.surfaceRaised,
    borderColor: Color? = null,
    highlightColor: Color = Color.Transparent,
    shadowColor: Color = Color.Transparent,
    elevation: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val withBorder = if (borderColor != null && borderColor != Color.Transparent) {
        Modifier.border(width = 1.dp, color = borderColor, shape = shape)
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .then(withBorder),
        content = content
    )
}

/**
 * Flat inset container for URL bar, inputs, and search fields.
 */
@Composable
fun RecessedSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
    shape: Shape = RoundedCornerShape(cornerRadius),
    backgroundColor: Color = LocalUdmColors.current.surfaceRecessed,
    borderColor: Color? = null,
    accentBorder: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val resolvedBorder = borderColor ?: accentBorder
    val withBorder = if (resolvedBorder != null && resolvedBorder != Color.Transparent) {
        Modifier.border(width = 1.dp, color = resolvedBorder, shape = shape)
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .then(withBorder),
        content = content
    )
}

/**
 * Clean, flat action button aligned with active accent color.
 */
@Composable
fun EmbossedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isAccent: Boolean = false,
    shape: Shape = RoundedCornerShape(8.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit
) {
    val colors = LocalUdmColors.current
    val bg = when {
        !enabled -> colors.surfaceRecessed
        isAccent -> colors.accent
        else -> colors.surfaceElevated
    }
    Surface(
        color = bg,
        shape = shape,
        shadowElevation = 0.dp,
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            content = content
        )
    }
}

/**
 * UDM geometric brand mark adapting cleanly to light/dark background & user accent color.
 */
@Composable
fun UdmBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    val colors = LocalUdmColors.current
    val tileBg = if (colors.isDark) colors.surfaceElevated else colors.bgSecondary
    val cradleColor = colors.textPrimary
    val accent = colors.accent

    Canvas(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
    ) {
        val w = this.size.width
        val s = w / 108f

        drawRect(color = tileBg)

        val cradle = Path().apply {
            moveTo(31f * s, 34f * s)
            lineTo(39f * s, 34f * s)
            lineTo(39f * s, 63f * s)
            lineTo(45f * s, 69f * s)
            lineTo(63f * s, 69f * s)
            lineTo(69f * s, 63f * s)
            lineTo(69f * s, 34f * s)
            lineTo(77f * s, 34f * s)
            lineTo(77f * s, 67f * s)
            lineTo(67f * s, 77f * s)
            lineTo(41f * s, 77f * s)
            lineTo(31f * s, 67f * s)
            close()
        }
        drawPath(cradle, color = cradleColor)

        val topChevron = Path().apply {
            moveTo(54f * s, 25f * s)
            lineTo(64f * s, 35f * s)
            lineTo(59f * s, 40f * s)
            lineTo(54f * s, 35f * s)
            lineTo(49f * s, 40f * s)
            lineTo(44f * s, 35f * s)
            close()
        }
        drawPath(topChevron, color = accent)

        val corePrism = Path().apply {
            moveTo(54f * s, 39f * s)
            lineTo(65f * s, 50f * s)
            lineTo(54f * s, 61f * s)
            lineTo(43f * s, 50f * s)
            close()
        }
        drawPath(corePrism, color = accent)
    }
}
