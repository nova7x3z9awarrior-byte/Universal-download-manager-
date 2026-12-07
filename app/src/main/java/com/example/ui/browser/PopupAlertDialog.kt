package com.example.ui.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.model.PopupAlertEvent
import com.example.ui.theme.DialogWarningOrange
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.OnAccent
import com.example.ui.theme.ScrimOverlayColor
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.UdmSurfaceElevated
import com.example.ui.theme.UdmSurfaceRaised
import com.example.ui.theme.UdmSurfaceRecessed
import kotlinx.coroutines.launch

@Composable
fun PopupAlertDialog(
    event: PopupAlertEvent,
    popupLog: List<PopupAlertEvent>,
    onOpenPopupSettings: () -> Unit,
    onReject: () -> Unit,
    onAllow: (openInBackground: Boolean, closeCurrentTab: Boolean) -> Unit
) {
    val context = LocalContext.current
    var openInBackground by remember(event.id) { mutableStateOf(false) }
    var closeCurrentTab by remember(event.id) { mutableStateOf(false) }
    var showPreviewUrl by remember(event.id) { mutableStateOf(false) }
    var showLogDialog by remember(event.id) { mutableStateOf(false) }

    val slideProgress = remember(event.id) { Animatable(0f) }
    var dragFraction by remember(event.id) { mutableStateOf<Float?>(null) }
    var sheetHeightPx by remember { mutableFloatStateOf(420f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(event.id) {
        dragFraction = null
        slideProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
        )
    }

    val dismissWithAnimation: () -> Unit = {
        scope.launch {
            dragFraction?.let { slideProgress.snapTo(it) }
            dragFraction = null
            slideProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
            )
            onReject()
        }
    }

    Dialog(
        onDismissRequest = dismissWithAnimation,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(enabled = !showPreviewUrl && !showLogDialog) {
            dismissWithAnimation()
        }

        val activeFraction = (dragFraction ?: slideProgress.value).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ScrimOverlayColor.copy(alpha = ScrimOverlayColor.alpha * activeFraction))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = dismissWithAnimation
                )
        ) {
            Surface(
                color = UdmSurfaceRaised,
                shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
                shadowElevation = 0.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .onSizeChanged { sheetHeightPx = it.height.toFloat().coerceAtLeast(240f) }
                    .graphicsLayer {
                        translationY = (1f - activeFraction) * sheetHeightPx
                    }
                    .pointerInput(sheetHeightPx) {
                        val velocityTracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = {
                                velocityTracker.resetTracking()
                                dragFraction = slideProgress.value
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val base = dragFraction ?: slideProgress.value
                                dragFraction = (base - (dragAmount / sheetHeightPx)).coerceIn(0f, 1f)
                            },
                            onDragEnd = {
                                val vy = velocityTracker.calculateVelocity().y
                                val fraction = dragFraction ?: slideProgress.value
                                if (vy > 320f || fraction < 0.82f) {
                                    dismissWithAnimation()
                                } else {
                                    scope.launch {
                                        slideProgress.snapTo(fraction)
                                        dragFraction = null
                                        slideProgress.animateTo(
                                            targetValue = 1f,
                                            animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                val fraction = dragFraction ?: slideProgress.value
                                scope.launch {
                                    slideProgress.snapTo(fraction)
                                    dragFraction = null
                                    slideProgress.animateTo(
                                        targetValue = 1f,
                                        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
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
                    .testTag("popup_alert_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(SubtleDivider)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.WarningAmber, null, tint = DialogWarningOrange, modifier = Modifier.size(22.dp))
                            Text(
                                text = "POPUP ALERT!",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            IconButton(
                                onClick = onOpenPopupSettings,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("popup_alert_settings_button")
                            ) {
                                Icon(Icons.Outlined.Settings, "Popup settings", tint = TextSecondary)
                            }
                            IconButton(
                                onClick = { showLogDialog = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("popup_alert_log_button")
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, "Popup log", tint = TextSecondary)
                            }
                        }
                    }

                    HorizontalDivider(color = SubtleDivider)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(UdmSurfaceRecessed)
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Current page:", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Text(
                            text = event.sourceUrl,
                            style = MonoLabelStyle,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        HorizontalDivider(color = SubtleDivider)
                        Text("Destination popup / redirect URL:", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = event.destinationUrl,
                                style = MonoLabelStyle,
                                color = ElectricBlue,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Popup URL", event.destinationUrl))
                                    Toast.makeText(context, "Destination URL copied.", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Icon(Icons.Outlined.ContentCopy, "Copy URL", tint = TextSecondary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openInBackground = !openInBackground }
                        ) {
                            Checkbox(
                                checked = openInBackground,
                                onCheckedChange = { openInBackground = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = ElectricBlue,
                                    uncheckedColor = TextSecondary,
                                    checkmarkColor = OnAccent
                                )
                            )
                            Text("Open in background tab", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { closeCurrentTab = !closeCurrentTab }
                        ) {
                            Checkbox(
                                checked = closeCurrentTab,
                                onCheckedChange = { closeCurrentTab = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = ElectricBlue,
                                    uncheckedColor = TextSecondary,
                                    checkmarkColor = OnAccent
                                )
                            )
                            Text("Close current tab after opening new tab", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        }
                    }

                    HorizontalDivider(color = SubtleDivider)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(
                            onClick = { showPreviewUrl = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("popup_alert_preview_button")
                        ) {
                            Text("PREVIEW", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(
                            onClick = dismissWithAnimation,
                            modifier = Modifier
                                .weight(0.8f)
                                .testTag("popup_alert_no_button")
                        ) {
                            Text("NO", color = ErrorRed, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                        }
                        Button(
                            onClick = { onAllow(openInBackground, closeCurrentTab) },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = OnAccent),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .weight(0.8f)
                                .testTag("popup_alert_yes_button")
                        ) {
                            Text("YES", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }

    if (showPreviewUrl) {
        AlertDialog(
            onDismissRequest = { showPreviewUrl = false },
            containerColor = UdmSurfaceElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Inspect Destination URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Full target address before navigating:", style = MaterialTheme.typography.bodySmall)
                    Text(event.destinationUrl, style = MonoLabelStyle, color = ElectricBlue)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPreviewUrl = false
                        onAllow(openInBackground, closeCurrentTab)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue, contentColor = OnAccent)
                ) {
                    Text("Open URL")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPreviewUrl = false }) {
                    Text("Back", color = TextSecondary)
                }
            }
        )
    }

    if (showLogDialog) {
        AlertDialog(
            onDismissRequest = { showLogDialog = false },
            containerColor = UdmSurfaceElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Popup & Redirect Log") },
            text = {
                if (popupLog.isEmpty()) {
                    Text("No prior popup events recorded yet.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(popupLog, key = { it.id }) { log ->
                            Column {
                                Text(log.actionTaken ?: "Blocked", style = MaterialTheme.typography.labelMedium, color = ElectricBlue)
                                Text(log.destinationUrl, style = MonoLabelStyle, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLogDialog = false }) {
                    Text("Close", color = ElectricBlue)
                }
            }
        )
    }
}
