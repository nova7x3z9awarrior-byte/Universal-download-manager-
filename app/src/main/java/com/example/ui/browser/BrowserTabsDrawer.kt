package com.example.ui.browser

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.components.RecessedSurface
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.OnAccent
import com.example.ui.theme.PrimaryBackground
import com.example.ui.theme.ScrimOverlayColor
import com.example.ui.theme.SecondaryBackground
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.UdmSurfaceElevated
import com.example.ui.theme.UdmSurfaceRaised
import com.example.ui.theme.UdmSurfaceRecessed
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun BrowserTabsDrawerOverlay(
    visible: Boolean,
    externalDragFraction: Float? = null,
    tabs: List<BrowserTabState>,
    activeTabId: String,
    activeTabCanGoBack: Boolean,
    activeTabCanGoForward: Boolean,
    onDismiss: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onMoveTab: (Int, Int) -> Unit,
    onExitBrowser: () -> Unit,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onForward: () -> Unit,
    onNewTab: () -> Unit,
    onCloseCurrentTab: () -> Unit,
    onCloseOtherTabs: () -> Unit,
    onCloseAllTabs: () -> Unit,
    onCloseAllAndExit: () -> Unit,
    onRememberTabsAndExit: () -> Unit,
    onReloadAllTabs: () -> Unit,
    onLoadAllLazyTabs: () -> Unit,
    getActiveUrlStack: () -> List<String>
) {
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var reorderMode by remember { mutableStateOf(false) }
    var showActionPopup by remember { mutableStateOf(false) }
    var urlStackToShow by remember { mutableStateOf<List<String>?>(null) }

    val openFraction = remember { Animatable(0f) }
    var internalDragFraction by remember { mutableStateOf<Float?>(null) }
    var keepComposed by remember { mutableStateOf(visible) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    LaunchedEffect(externalDragFraction) {
        if (externalDragFraction != null) {
            keepComposed = true
            internalDragFraction = externalDragFraction.coerceIn(0f, 1f)
        } else if (!visible && internalDragFraction != null) {
            internalDragFraction = null
        }
    }

    LaunchedEffect(visible, externalDragFraction == null) {
        if (externalDragFraction != null) return@LaunchedEffect
        if (visible) {
            keepComposed = true
            internalDragFraction?.let { openFraction.snapTo(it) }
            internalDragFraction = null
            openFraction.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
            )
        } else {
            reorderMode = false
            internalDragFraction?.let { openFraction.snapTo(it) }
            internalDragFraction = null
            if (openFraction.value > 0f) {
                openFraction.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing)
                )
            }
            keepComposed = false
        }
    }

    if (keepComposed || visible || externalDragFraction != null) {
        BackHandler(enabled = visible && !showActionPopup && urlStackToShow == null) {
            onDismiss()
        }

        val activeFraction = (externalDragFraction ?: internalDragFraction ?: openFraction.value).coerceIn(0f, 1f)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val drawerWidth = (maxWidth * 0.80f).coerceIn(256.dp, 420.dp)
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
                shape = RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp),
                shadowElevation = 0.dp,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(drawerWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        translationX = -(1f - activeFraction) * drawerWidthPx
                    }
                    .pointerInput(drawerWidthPx) {
                        val velocityTracker = VelocityTracker()
                        detectHorizontalDragGestures(
                            onDragStart = {
                                velocityTracker.resetTracking()
                                internalDragFraction = openFraction.value
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val base = internalDragFraction ?: openFraction.value
                                internalDragFraction = (base + (dragAmount / drawerWidthPx)).coerceIn(0f, 1f)
                            },
                            onDragEnd = {
                                val vx = velocityTracker.calculateVelocity().x
                                val fraction = internalDragFraction ?: openFraction.value
                                val shouldDismiss = vx < -320f || fraction < 0.82f
                                scope.launch {
                                    openFraction.snapTo(fraction)
                                    internalDragFraction = null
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
                                val fraction = internalDragFraction ?: openFraction.value
                                scope.launch {
                                    openFraction.snapTo(fraction)
                                    internalDragFraction = null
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
                    .testTag("tabs_drawer")
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SecondaryBackground)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(
                            onClick = { showActionPopup = true },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("tabs_action_button")
                        ) {
                            Icon(Icons.Outlined.Menu, "Tab Actions", tint = TextPrimary)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Tabs (${tabs.size})",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary
                            )
                            if (reorderMode) {
                                Text(
                                    text = "Reorder mode • Tap Done",
                                    style = MonoLabelStyle,
                                    color = AmberPrimary,
                                    modifier = Modifier.clickable { reorderMode = false }
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                showSearch = !showSearch
                                if (!showSearch) searchQuery = ""
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("tabs_search_button")
                        ) {
                            Icon(Icons.Outlined.Search, "Search Tabs", tint = if (showSearch) AmberPrimary else TextPrimary)
                        }
                    }

                    HorizontalDivider(color = SubtleDivider)

                    if (showSearch) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Filter open tabs...", color = TextTertiary) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AmberPrimary,
                                unfocusedBorderColor = HairlineBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }

                    val visibleTabs = remember(tabs, searchQuery) {
                        if (searchQuery.isBlank()) tabs
                        else tabs.filter {
                            it.title.contains(searchQuery, ignoreCase = true) ||
                                it.url.contains(searchQuery, ignoreCase = true)
                        }
                    }

                    // Flat borderless 1DM-style tab list
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        itemsIndexed(visibleTabs, key = { _, tab -> tab.id }) { idx, tab ->
                            val isCurrent = tab.id == activeTabId
                            var dragDelta by remember(tab.id) { mutableFloatStateOf(0f) }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isCurrent) AmberContainer else PrimaryBackground)
                                    .pointerInput(tabs.size, searchQuery) {
                                        if (searchQuery.isNotBlank()) return@pointerInput
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = { reorderMode = true },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                dragDelta += dragAmount.y
                                                if (dragDelta > 70f && idx < tabs.lastIndex) {
                                                    onMoveTab(idx, idx + 1)
                                                    dragDelta = 0f
                                                } else if (dragDelta < -70f && idx > 0) {
                                                    onMoveTab(idx, idx - 1)
                                                    dragDelta = 0f
                                                }
                                            },
                                            onDragEnd = { dragDelta = 0f },
                                            onDragCancel = { dragDelta = 0f }
                                        )
                                    }
                                    .combinedClickable(
                                        onClick = {
                                            onSelectTab(tab.id)
                                            onDismiss()
                                        },
                                        onLongClick = { reorderMode = !reorderMode }
                                    )
                                    .testTag("tab_row_${tab.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(if (isCurrent) AmberPrimary else UdmSurfaceRecessed),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MonoLabelStyle.copy(fontWeight = FontWeight.Bold),
                                            color = if (isCurrent) OnAccent else TextPrimary
                                        )
                                    }

                                    Icon(
                                        imageVector = if (tab.isPrivate) Icons.Outlined.VisibilityOff else Icons.Outlined.Public,
                                        contentDescription = null,
                                        tint = when {
                                            tab.isPrivate -> AmberPrimary
                                            !tab.isLoaded -> TextTertiary
                                            else -> TextSecondary
                                        },
                                        modifier = Modifier.size(16.dp)
                                    )

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tab.title.ifBlank { tab.url },
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (isCurrent) AmberPrimary else TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (!tab.isLoaded) "Lazy tab • tap to load" else tab.url,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextTertiary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (reorderMode && searchQuery.isBlank()) {
                                        IconButton(
                                            onClick = { if (idx > 0) onMoveTab(idx, idx - 1) },
                                            enabled = idx > 0,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Outlined.ArrowUpward, "Move up", tint = if (idx > 0) AmberPrimary else TextTertiary, modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(
                                            onClick = { if (idx < tabs.lastIndex) onMoveTab(idx, idx + 1) },
                                            enabled = idx < tabs.lastIndex,
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(Icons.Outlined.ArrowDownward, "Move down", tint = if (idx < tabs.lastIndex) AmberPrimary else TextTertiary, modifier = Modifier.size(16.dp))
                                        }
                                    }

                                    IconButton(
                                        onClick = { onCloseTab(tab.id) },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .testTag("close_tab_${tab.id}")
                                    ) {
                                        Icon(Icons.Outlined.Close, "Close tab", tint = TextSecondary, modifier = Modifier.size(17.dp))
                                    }
                                }
                                HorizontalDivider(color = SubtleDivider)
                            }
                        }
                    }

                    HorizontalDivider(color = SubtleDivider)

                    // Persistent 5-button bottom toolbar: Power, Back, Home, Forward, Plus
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SecondaryBackground)
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onExitBrowser,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("drawer_power_exit_button")
                        ) {
                            Icon(Icons.Outlined.PowerSettingsNew, "Exit Browser", tint = TextPrimary)
                        }
                        IconButton(
                            onClick = onBack,
                            enabled = activeTabCanGoBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("drawer_back_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                "Back",
                                tint = if (activeTabCanGoBack) TextPrimary else TextTertiary
                            )
                        }
                        IconButton(
                            onClick = {
                                onHome()
                                onDismiss()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("drawer_home_button")
                        ) {
                            Icon(Icons.Outlined.Home, "Home", tint = TextPrimary)
                        }
                        IconButton(
                            onClick = onForward,
                            enabled = activeTabCanGoForward,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("drawer_forward_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowForward,
                                "Forward",
                                tint = if (activeTabCanGoForward) TextPrimary else TextTertiary
                            )
                        }
                        IconButton(
                            onClick = {
                                onNewTab()
                                onDismiss()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("drawer_new_tab_button")
                        ) {
                            Icon(Icons.Outlined.Add, "New Tab", tint = AmberPrimary)
                        }
                    }
                }
            }
        }
    }

    // Centered Action! Popup over the tab list
    if (showActionPopup) {
        TabsActionPopupDialog(
            onDismiss = { showActionPopup = false },
            onCloseCurrentTab = {
                showActionPopup = false
                onCloseCurrentTab()
            },
            onCloseOtherTabs = {
                showActionPopup = false
                onCloseOtherTabs()
            },
            onCloseAllTabs = {
                showActionPopup = false
                onCloseAllTabs()
            },
            onCloseAllAndExit = {
                showActionPopup = false
                onDismiss()
                onCloseAllAndExit()
            },
            onRememberTabsAndExit = {
                showActionPopup = false
                onDismiss()
                onRememberTabsAndExit()
            },
            onReloadAllTabs = {
                showActionPopup = false
                onReloadAllTabs()
            },
            onLoadAllLazyTabs = {
                showActionPopup = false
                onLoadAllLazyTabs()
            },
            onShowUrlStack = {
                showActionPopup = false
                urlStackToShow = getActiveUrlStack()
            }
        )
    }

    // URL Stack Modal
    urlStackToShow?.let { stack ->
        AlertDialog(
            onDismissRequest = { urlStackToShow = null },
            containerColor = UdmSurfaceRaised,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Tab URL Stack") },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(stack) { i, url ->
                        RecessedSurface(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("Step ${i + 1}", style = MaterialTheme.typography.labelSmall, color = AmberPrimary)
                                Text(url, style = MonoLabelStyle, color = TextPrimary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { urlStackToShow = null }) {
                    Text("Close", color = AmberPrimary)
                }
            }
        )
    }
}

@Composable
private fun TabsActionPopupDialog(
    onDismiss: () -> Unit,
    onCloseCurrentTab: () -> Unit,
    onCloseOtherTabs: () -> Unit,
    onCloseAllTabs: () -> Unit,
    onCloseAllAndExit: () -> Unit,
    onRememberTabsAndExit: () -> Unit,
    onReloadAllTabs: () -> Unit,
    onLoadAllLazyTabs: () -> Unit,
    onShowUrlStack: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = UdmSurfaceRaised,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("action_popup")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Action!",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    CloudDownloadPlusBadge()
                }
                HorizontalDivider(color = SubtleDivider)

                ActionPopupRow("1. Close current tab", onClick = onCloseCurrentTab)
                ActionPopupRow("2. Close other tabs", onClick = onCloseOtherTabs)
                ActionPopupRow("3. Close all tabs", onClick = onCloseAllTabs)
                ActionPopupRow("4. Close all tabs and exit browser", onClick = onCloseAllAndExit)
                ActionPopupRow("5. Remember tabs & Exit Browser", onClick = onRememberTabsAndExit)
                ActionPopupRow("6. Reload all tabs", onClick = onReloadAllTabs)
                ActionPopupRow("7. Load all lazy tabs", onClick = onLoadAllLazyTabs)
                ActionPopupRow("8. Show url stack", highlighted = true, onClick = onShowUrlStack)
            }
        }
    }
}

@Composable
private fun ActionPopupRow(
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (highlighted) AmberContainer else UdmSurfaceRaised)
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (highlighted) AmberPrimary else TextPrimary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
        HorizontalDivider(color = SubtleDivider)
    }
}

@Composable
private fun CloudDownloadPlusBadge() {
    val accent = AmberPrimary
    val ink = TextPrimary
    Canvas(modifier = Modifier.size(28.dp)) {
        val w = size.width
        val h = size.height
        drawArc(
            color = accent,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.12f, h * 0.25f),
            size = androidx.compose.ui.geometry.Size(w * 0.5f, h * 0.4f),
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        )
        drawLine(
            color = accent,
            start = Offset(w * 0.14f, h * 0.65f),
            end = Offset(w * 0.65f, h * 0.65f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = ink,
            start = Offset(w * 0.78f, h * 0.22f),
            end = Offset(w * 0.78f, h * 0.46f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = ink,
            start = Offset(w * 0.66f, h * 0.34f),
            end = Offset(w * 0.90f, h * 0.34f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
