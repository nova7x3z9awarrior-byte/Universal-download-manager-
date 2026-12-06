package com.example.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.EmbossHighlight
import com.example.ui.theme.EmbossRecessHighlight
import com.example.ui.theme.EmbossShadow
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.UdmSurfaceRaised
import com.example.ui.theme.UdmSurfaceRecessed

/**
 * Tactile solid raised surface with subtle directional bevel (light top-left, dark bottom-right).
 */
@Composable
fun EmbossedSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
    shape: Shape = RoundedCornerShape(cornerRadius),
    backgroundColor: Color = UdmSurfaceRaised,
    borderColor: Color? = null,
    highlightColor: Color = EmbossHighlight,
    shadowColor: Color = EmbossShadow,
    elevation: Dp = 4.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val bevelBrush = if (borderColor != null) {
        Brush.linearGradient(colors = listOf(borderColor, borderColor))
    } else {
        Brush.linearGradient(
            colors = listOf(highlightColor, backgroundColor, shadowColor),
            start = Offset(0f, 0f),
            end = Offset(600f, 600f)
        )
    }
    Box(
        modifier = modifier
            .shadow(elevation = elevation, shape = shape, clip = false)
            .clip(shape)
            .background(backgroundColor)
            .border(width = 1.dp, brush = bevelBrush, shape = shape),
        content = content
    )
}

/**
 * Recessed inset surface for input fields, address bar, and active/selected wells.
 */
@Composable
fun RecessedSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    shape: Shape = RoundedCornerShape(cornerRadius),
    backgroundColor: Color = UdmSurfaceRecessed,
    borderColor: Color? = null,
    accentBorder: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val resolvedBorder = borderColor ?: accentBorder
    val bevelBrush = if (resolvedBorder != null) {
        Brush.linearGradient(colors = listOf(resolvedBorder, resolvedBorder))
    } else {
        Brush.linearGradient(
            colors = listOf(EmbossShadow, backgroundColor, EmbossRecessHighlight),
            start = Offset(0f, 0f),
            end = Offset(500f, 500f)
        )
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(width = 1.dp, brush = bevelBrush, shape = shape),
        content = content
    )
}

/**
 * Raised tactile action button without cut-off text or flat generic styling.
 */
@Composable
fun EmbossedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isAccent: Boolean = false,
    shape: Shape = RoundedCornerShape(10.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    content: @Composable RowScope.() -> Unit
) {
    val bg = when {
        !enabled -> UdmSurfaceRecessed
        isAccent -> AmberPrimary
        else -> UdmSurfaceRaised
    }
    val border = if (isAccent && enabled) {
        BorderStroke(1.dp, Color(0xFFFFD070))
    } else {
        BorderStroke(
            1.dp,
            Brush.linearGradient(listOf(EmbossHighlight, EmbossShadow))
        )
    }
    Surface(
        color = bg,
        shape = shape,
        border = border,
        shadowElevation = if (enabled) 4.dp else 0.dp,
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
 * Custom UDM chamfered embossed brand mark matching the adaptive launcher icon.
 */
@Composable
fun UdmBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = w / 108f

        // Chamfered slab
        val slab = Path().apply {
            moveTo(22f * s, 10f * s)
            lineTo(86f * s, 10f * s)
            lineTo(98f * s, 22f * s)
            lineTo(98f * s, 86f * s)
            lineTo(86f * s, 98f * s)
            lineTo(22f * s, 98f * s)
            lineTo(10f * s, 86f * s)
            lineTo(10f * s, 22f * s)
            close()
        }
        drawPath(slab, color = UdmSurfaceRaised)
        drawPath(
            slab,
            brush = Brush.linearGradient(listOf(EmbossHighlight, EmbossShadow)),
            style = Stroke(width = 2.2f * s)
        )

        // U-cradle
        val cradle = Path().apply {
            moveTo(28f * s, 32f * s)
            lineTo(39f * s, 32f * s)
            lineTo(39f * s, 66f * s)
            lineTo(44f * s, 72f * s)
            lineTo(64f * s, 72f * s)
            lineTo(69f * s, 66f * s)
            lineTo(69f * s, 32f * s)
            lineTo(80f * s, 32f * s)
            lineTo(80f * s, 70f * s)
            lineTo(68f * s, 82f * s)
            lineTo(40f * s, 82f * s)
            lineTo(28f * s, 70f * s)
            close()
        }
        drawPath(cradle, color = TextPrimary)

        // Amber velocity bolt
        val bolt = Path().apply {
            moveTo(49f * s, 22f * s)
            lineTo(59f * s, 22f * s)
            lineTo(59f * s, 46f * s)
            lineTo(67f * s, 38f * s)
            lineTo(73f * s, 44f * s)
            lineTo(54f * s, 63f * s)
            lineTo(35f * s, 44f * s)
            lineTo(41f * s, 38f * s)
            lineTo(49f * s, 46f * s)
            close()
        }
        drawPath(bolt, color = AmberPrimary)
    }
}
