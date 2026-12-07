package com.example.ui.browser

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.BatchPrediction
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DragIndicator
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.model.BrowserMenuItemId
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.PrimaryBackground
import com.example.ui.theme.ScrimOverlayColor
import com.example.ui.theme.SecondaryBackground
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import kotlinx.coroutines.launch

@Composable
fun BrowserRightMenuDrawer(
    visible: Boolean,
    menuItems: List<BrowserMenuItemId>,
    isDesktopMode: Boolean,
    isAdBlockDisabledForSite: Boolean,
    onMoveItem: (Int, Int) -> Unit,
    onRestoreDefaults: () -> Unit,
    onSelectMenuItem: (BrowserMenuItemId) -> Unit,
    onDismiss: () -> Unit
) {
    var editOrderMode by remember { mutableStateOf(false) }
    val openFraction = remember { Animatable(0f) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var keepComposed by remember { mutableStateOf(visible) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    LaunchedEffect(visible) {
        if (visible) {
            keepComposed = true
            dragFraction?.let { openFraction.snapTo(it) }
            dragFraction = null
            openFraction.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
            )
        } else {
            editOrderMode = false
            dragFraction?.let { openFraction.snapTo(it) }
            dragFraction = null
            if (openFraction.value > 0f) {
                openFraction.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing)
                )
            }
            keepComposed = false
        }
    }

    if (!keepComposed && !visible) return

    BackHandler(enabled = visible) {
        onDismiss()
    }

    val activeFraction = (dragFraction ?: openFraction.value).coerceIn(0f, 1f)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // ~70% width leaving ~30% browser visible on the left
        val drawerWidth = (maxWidth * 0.70f).coerceIn(220.dp, 400.dp)
        val drawerWidthPx = with(density) { drawerWidth.toPx() }.coerceAtLeast(1f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ScrimOverlayColor.copy(alpha = ScrimOverlayColor.alpha * activeFraction))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        )

        Surface(
            color = PrimaryBackground,
            shape = RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp),
            shadowElevation = 0.dp,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(drawerWidth)
                .fillMaxHeight()
                .graphicsLayer {
                    translationX = (1f - activeFraction) * drawerWidthPx
                }
                .pointerInput(drawerWidthPx) {
                    val velocityTracker = VelocityTracker()
                    detectHorizontalDragGestures(
                        onDragStart = {
                            velocityTracker.resetTracking()
                            dragFraction = openFraction.value
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            velocityTracker.addPosition(change.uptimeMillis, change.position)
                            val base = dragFraction ?: openFraction.value
                            dragFraction = (base - (dragAmount / drawerWidthPx)).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            val vx = velocityTracker.calculateVelocity().x
                            val fraction = dragFraction ?: openFraction.value
                            val shouldDismiss = vx > 320f || fraction < 0.82f
                            scope.launch {
                                openFraction.snapTo(fraction)
                                dragFraction = null
                                if (shouldDismiss) {
                                    openFraction.animateTo(
                                        0f,
                                        tween(durationMillis = 160, easing = FastOutSlowInEasing)
                                    )
                                    onDismiss()
                                } else {
                                    openFraction.animateTo(
                                        1f,
                                        tween(durationMillis = 160, easing = FastOutSlowInEasing)
                                    )
                                }
                            }
                        },
                        onDragCancel = {
                            val fraction = dragFraction ?: openFraction.value
                            scope.launch {
                                openFraction.snapTo(fraction)
                                dragFraction = null
                                openFraction.animateTo(
                                    1f,
                                    tween(durationMillis = 160, easing = FastOutSlowInEasing)
                                )
                            }
                        }
                    )
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("browser_menu_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(SecondaryBackground)
                        .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (editOrderMode) "Edit Menu Order" else "UDM Menu",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (editOrderMode) "Drag or tap arrows" else "Swipe right to close",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = { editOrderMode = !editOrderMode },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("browser_menu_edit_button")
                    ) {
                        Icon(
                            Icons.Outlined.Edit,
                            contentDescription = "Edit menu order",
                            tint = if (editOrderMode) AmberPrimary else TextSecondary
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("browser_menu_close_button")
                    ) {
                        Icon(Icons.Outlined.Close, "Close menu", tint = TextSecondary)
                    }
                }

                HorizontalDivider(color = SubtleDivider)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    itemsIndexed(menuItems, key = { _, item -> item.name }) { idx, item ->
                        var dragDelta by remember(item.name) { mutableFloatStateOf(0f) }

                        val dynamicLabel = when (item) {
                            BrowserMenuItemId.DESKTOP_MODE ->
                                if (isDesktopMode) "Mobile mode" else "Desktop mode"
                            BrowserMenuItemId.DISABLE_AD_BLOCK_SITE ->
                                if (isAdBlockDisabledForSite) "Enable ad blocking for current website"
                                else "Disable ad blocking for current website"
                            else -> item.defaultLabel
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (idx < 2 && !editOrderMode) AmberContainer else PrimaryBackground)
                                .pointerInput(menuItems.size) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { editOrderMode = true },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragDelta += amount.y
                                            if (dragDelta > 64f && idx < menuItems.lastIndex) {
                                                onMoveItem(idx, idx + 1)
                                                dragDelta = 0f
                                            } else if (dragDelta < -64f && idx > 0) {
                                                onMoveItem(idx, idx - 1)
                                                dragDelta = 0f
                                            }
                                        },
                                        onDragEnd = { dragDelta = 0f },
                                        onDragCancel = { dragDelta = 0f }
                                    )
                                }
                                .clickable(enabled = !editOrderMode) {
                                    onDismiss()
                                    onSelectMenuItem(item)
                                }
                                .testTag("browser_menu_item_${item.name}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (editOrderMode) {
                                    Icon(Icons.Outlined.DragIndicator, null, tint = AmberPrimary, modifier = Modifier.size(18.dp))
                                } else {
                                    Icon(
                                        imageVector = iconForMenuItem(item),
                                        contentDescription = null,
                                        tint = if (item == BrowserMenuItemId.CLEAR_BROWSING_DATA) ErrorRed
                                        else if (idx < 2) AmberPrimary else TextSecondary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Text(
                                    text = dynamicLabel,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (idx < 2) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (item == BrowserMenuItemId.CLEAR_BROWSING_DATA) ErrorRed else TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (editOrderMode) {
                                    IconButton(
                                        onClick = { if (idx > 0) onMoveItem(idx, idx - 1) },
                                        enabled = idx > 0,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("menu_move_up_${item.name}")
                                    ) {
                                        Icon(Icons.Outlined.ArrowUpward, "Move up", tint = if (idx > 0) AmberPrimary else TextTertiary, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = { if (idx < menuItems.lastIndex) onMoveItem(idx, idx + 1) },
                                        enabled = idx < menuItems.lastIndex,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("menu_move_down_${item.name}")
                                    ) {
                                        Icon(Icons.Outlined.ArrowDownward, "Move down", tint = if (idx < menuItems.lastIndex) AmberPrimary else TextTertiary, modifier = Modifier.size(16.dp))
                                    }
                                } else {
                                    Text(
                                        text = "#${idx + 1}",
                                        style = MonoLabelStyle,
                                        color = TextTertiary
                                    )
                                }
                            }
                            HorizontalDivider(color = SubtleDivider)
                        }
                    }
                }

                if (editOrderMode) {
                    HorizontalDivider(color = SubtleDivider)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SecondaryBackground)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onRestoreDefaults,
                            modifier = Modifier.testTag("browser_menu_restore_default")
                        ) {
                            Icon(Icons.Outlined.Restore, null, tint = AmberPrimary, modifier = Modifier.size(16.dp))
                            Text(" Restore Default", color = AmberPrimary)
                        }
                        TextButton(onClick = { editOrderMode = false }) {
                            Text("Done", color = TextPrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun iconForMenuItem(id: BrowserMenuItemId): ImageVector = when (id) {
    BrowserMenuItemId.NEW_TAB -> Icons.Outlined.Add
    BrowserMenuItemId.INCOGNITO -> Icons.Outlined.VisibilityOff
    BrowserMenuItemId.BOOKMARKS -> Icons.Outlined.Bookmarks
    BrowserMenuItemId.HISTORY -> Icons.Outlined.History
    BrowserMenuItemId.DOWNLOADS -> Icons.Outlined.Download
    BrowserMenuItemId.PAGE_RESOURCES -> Icons.Outlined.Movie
    BrowserMenuItemId.CAPTURE_MEDIA -> Icons.Outlined.Movie
    BrowserMenuItemId.AD_BLOCKING -> Icons.Outlined.Shield
    BrowserMenuItemId.DISABLE_AD_BLOCK_SITE -> Icons.Outlined.Shield
    BrowserMenuItemId.POPUP_SETTINGS -> Icons.Outlined.NotificationsOff
    BrowserMenuItemId.WEBSITE_GRABBER -> Icons.Outlined.Language
    BrowserMenuItemId.BATCH_DOWNLOADING -> Icons.Outlined.BatchPrediction
    BrowserMenuItemId.DESKTOP_MODE -> Icons.Outlined.DesktopWindows
    BrowserMenuItemId.RELOAD -> Icons.Outlined.Refresh
    BrowserMenuItemId.PRIVACY_SETTINGS -> Icons.Outlined.Lock
    BrowserMenuItemId.CLEAR_BROWSING_DATA -> Icons.Outlined.DeleteSweep
    BrowserMenuItemId.SETTINGS -> Icons.Outlined.Settings
}
