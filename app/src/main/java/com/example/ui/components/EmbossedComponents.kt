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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBluePressed
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.UdmBgMain
import com.example.ui.theme.UdmBgSecondary
import com.example.ui.theme.UdmSurfaceElevated
import com.example.ui.theme.UdmSurfaceRaised

/**
 * Clean solid AMOLED surface with subtle 1.dp divider border (no glass, blur, bevel gradients, or heavy shadows).
 */
@Composable
fun EmbossedSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    shape: Shape = RoundedCornerShape(cornerRadius),
    backgroundColor: Color = UdmSurfaceRaised,
    borderColor: Color? = null,
    highlightColor: Color = HairlineBorder,
    shadowColor: Color = HairlineBorder,
    elevation: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val resolvedBorder = borderColor ?: HairlineBorder
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(width = 1.dp, color = resolvedBorder, shape = shape),
        content = content
    )
}

/**
 * Clean inset surface for input fields, address bar, and selected containers.
 */
@Composable
fun RecessedSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
    shape: Shape = RoundedCornerShape(cornerRadius),
    backgroundColor: Color = UdmBgSecondary,
    borderColor: Color? = null,
    accentBorder: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val resolvedBorder = borderColor ?: accentBorder ?: HairlineBorder
    Box(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(width = 1.dp, color = resolvedBorder, shape = shape),
        content = content
    )
}

/**
 * Clean solid action button with high contrast on AMOLED Black.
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
    val bg = when {
        !enabled -> UdmBgSecondary
        isAccent -> ElectricBlue
        else -> UdmSurfaceElevated
    }
    val border = if (isAccent && enabled) {
        BorderStroke(1.dp, ElectricBluePressed)
    } else {
        BorderStroke(1.dp, HairlineBorder)
    }
    Surface(
        color = bg,
        shape = shape,
        border = border,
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
 * Original UDM geometric brand mark matching the AMOLED Black & Electric Blue launcher icon.
 */
@Composable
fun UdmBrandMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val s = w / 108f

        // Pure AMOLED base circle/tile frame
        drawRect(color = UdmBgMain)

        // Geometric white U-cradle centered inside safe zone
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
        drawPath(cradle, color = TextPrimary)

        // Upper electric blue flux chevron
        val topChevron = Path().apply {
            moveTo(54f * s, 25f * s)
            lineTo(64f * s, 35f * s)
            lineTo(59f * s, 40f * s)
            lineTo(54f * s, 35f * s)
            lineTo(49f * s, 40f * s)
            lineTo(44f * s, 35f * s)
            close()
        }
        drawPath(topChevron, color = ElectricBlue)

        // Central electric blue interlocking diamond prism
        val corePrism = Path().apply {
            moveTo(54f * s, 39f * s)
            lineTo(65f * s, 50f * s)
            lineTo(54f * s, 61f * s)
            lineTo(43f * s, 50f * s)
            close()
        }
        drawPath(corePrism, color = ElectricBlue)
    }
}
