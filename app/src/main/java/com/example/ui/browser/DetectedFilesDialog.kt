package com.example.ui.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.domain.model.DetectedBrowserMedia
import com.example.domain.model.DetectedMediaState
import com.example.domain.model.MediaDetectionFilter
import com.example.domain.model.MediaFormatKind
import com.example.domain.model.MediaSortMode
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.DialogLightBorder
import com.example.ui.theme.DialogLightCard
import com.example.ui.theme.DialogLightSubtext
import com.example.ui.theme.DialogLightSurface
import com.example.ui.theme.DialogLightText
import com.example.ui.theme.DialogWarningOrange
import com.example.ui.theme.EmbossedRaised
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.PrimaryBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.UrlValidator

@Composable
fun DetectedFilesDialog(
    mediaList: List<DetectedBrowserMedia>,
    detectionState: DetectedMediaState,
    defaultConvertTsToMp4Aac: Boolean,
    onDownloadItem: (DetectedBrowserMedia, Boolean) -> Unit,
    onDownloadSelected: (List<DetectedBrowserMedia>, Boolean) -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearAll: () -> Unit,
    onRescanDom: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var activeFilter by remember { mutableStateOf(MediaDetectionFilter.ALL) }
    var sortMode by remember { mutableStateOf(MediaSortMode.DEFAULT) }
    var convertTsToMp4Aac by remember(defaultConvertTsToMp4Aac) {
        mutableStateOf(defaultConvertTsToMp4Aac)
    }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var showFilterMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var previewMedia by remember { mutableStateOf<Pair<DetectedBrowserMedia, Boolean>?>(null) } // item to isStreamMode
    var inspectUrlMedia by remember { mutableStateOf<DetectedBrowserMedia?>(null) }

    val filteredAndSorted = remember(mediaList, activeFilter, sortMode) {
        val filtered = mediaList.filter { item ->
            when (activeFilter) {
                MediaDetectionFilter.ALL -> true
                MediaDetectionFilter.VIDEO -> item.kind == MediaFormatKind.VIDEO_WITH_AUDIO || item.kind == MediaFormatKind.VIDEO_ONLY
                MediaDetectionFilter.AUDIO -> item.kind == MediaFormatKind.AUDIO_ONLY
                MediaDetectionFilter.SUBTITLES -> item.kind == MediaFormatKind.SUBTITLE
                MediaDetectionFilter.OTHER -> item.kind == MediaFormatKind.OTHER || item.kind == MediaFormatKind.DOCUMENT || item.kind == MediaFormatKind.ARCHIVE
            }
        }
        when (sortMode) {
            MediaSortMode.DEFAULT -> filtered
            MediaSortMode.FILENAME -> filtered.sortedBy { it.fileName.lowercase() }
            MediaSortMode.TYPE -> filtered.sortedBy { it.sourceTypeLabel }
            MediaSortMode.SIZE -> filtered.sortedByDescending { it.contentLengthBytes ?: -1L }
            MediaSortMode.RESOLUTION -> filtered.sortedByDescending {
                UrlValidator.extractHeightFromResolution(it.resolution)
            }
        }
    }

    val allSelected = filteredAndSorted.isNotEmpty() && filteredAndSorted.all { it.id in selectedIds }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.62f))
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = DialogLightSurface,
                contentColor = DialogLightText,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DialogLightBorder),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth(0.90f)
                    .widthIn(max = 520.dp)
                    .heightIn(max = 620.dp)
                    .testTag("detected_files_dialog")
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Header with title & top-right Filter button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "File(s) detected!",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = DialogLightText
                            )
                            Text(
                                text = "Select any file to download",
                                style = MaterialTheme.typography.bodySmall,
                                color = DialogLightSubtext
                            )
                        }
                        Box {
                            OutlinedButton(
                                onClick = { showFilterMenu = true },
                                border = BorderStroke(1.dp, DialogLightBorder),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("detected_filter_button")
                            ) {
                                Icon(Icons.Outlined.FilterList, null, tint = DialogLightText, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(activeFilter.label, color = DialogLightText, style = MaterialTheme.typography.labelMedium)
                            }
                            DropdownMenu(
                                expanded = showFilterMenu,
                                onDismissRequest = { showFilterMenu = false }
                            ) {
                                MediaDetectionFilter.entries.forEach { f ->
                                    DropdownMenuItem(
                                        text = { Text(f.label) },
                                        onClick = {
                                            activeFilter = f
                                            showFilterMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Action row: RESET & Rescan
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                activeFilter = MediaDetectionFilter.ALL
                                sortMode = MediaSortMode.DEFAULT
                                selectedIds = emptySet()
                                onRescanDom()
                            },
                            border = BorderStroke(1.dp, DialogLightBorder),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("detected_reset_button")
                        ) {
                            Text("RESET", color = DialogLightText, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                        }
                        Text(
                            text = "${filteredAndSorted.size} resource(s)",
                            style = MonoLabelStyle,
                            color = DialogLightSubtext,
                            modifier = Modifier.weight(1f)
                        )
                        if (selectedIds.isNotEmpty()) {
                            Button(
                                onClick = {
                                    val chosen = filteredAndSorted.filter { it.id in selectedIds }
                                    if (chosen.isNotEmpty()) {
                                        onDownloadSelected(chosen, convertTsToMp4Aac)
                                        onClose()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = Color.Black),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("Download (${selectedIds.size})", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                            }
                        }
                    }

                    // Convert ts files checkbox + sync warning
                    Surface(
                        color = DialogLightCard,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, DialogLightBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { convertTsToMp4Aac = !convertTsToMp4Aac }
                            ) {
                                Checkbox(
                                    checked = convertTsToMp4Aac,
                                    onCheckedChange = { convertTsToMp4Aac = it },
                                    colors = CheckboxDefaults.colors(checkedColor = AmberPrimary, checkmarkColor = Color.Black),
                                    modifier = Modifier.testTag("convert_ts_checkbox")
                                )
                                Text(
                                    text = "Convert ts files to mp4 (video) and aac (audio)",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = DialogLightText
                                )
                            }
                            Text(
                                text = "Some TS streams may lose A/V sync after container remuxing; raw TS remains available if disabled.",
                                style = MaterialTheme.typography.labelSmall,
                                color = DialogLightSubtext,
                                modifier = Modifier.padding(start = 12.dp, end = 8.dp, bottom = 4.dp)
                            )
                        }
                    }

                    // Select files row + Select all
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Select files to download",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = DialogLightText
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable {
                                selectedIds = if (allSelected) emptySet() else filteredAndSorted.map { it.id }.toSet()
                            }
                        ) {
                            Checkbox(
                                checked = allSelected,
                                onCheckedChange = { checked ->
                                    selectedIds = if (checked) filteredAndSorted.map { it.id }.toSet() else emptySet()
                                },
                                colors = CheckboxDefaults.colors(checkedColor = AmberPrimary, checkmarkColor = Color.Black)
                            )
                            Text("Select all", style = MaterialTheme.typography.labelMedium, color = DialogLightText)
                        }
                    }

                    // Orange instruction note
                    Surface(
                        color = Color(0xFFFFF4EC),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, DialogWarningOrange.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Outlined.WarningAmber, null, tint = DialogWarningOrange, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Note: Always preview link using the Stream or Preview option before downloading to verify playback and quality.",
                                style = MaterialTheme.typography.labelSmall,
                                color = DialogWarningOrange
                            )
                        }
                    }

                    // Scrollable resource list
                    if (filteredAndSorted.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .heightIn(min = 120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (detectionState == DetectedMediaState.DETECTING) {
                                    "Scanning page requests and HTML5 media tags..."
                                } else {
                                    "No downloadable media detected for this filter."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = DialogLightSubtext
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .heightIn(min = 120.dp, max = 270.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredAndSorted, key = { it.id }) { item ->
                                var selectedVariantIdx by remember(item.id, item.variants.size) {
                                    mutableStateOf(0)
                                }
                                val chosenVariant = item.variants.getOrNull(selectedVariantIdx)
                                val effectiveItem = if (chosenVariant != null) {
                                    item.copy(
                                        url = chosenVariant.url,
                                        resolution = chosenVariant.resolution ?: item.resolution,
                                        mimeType = chosenVariant.mimeType ?: item.mimeType
                                    )
                                } else item

                                DetectedMediaRowCard(
                                    item = effectiveItem,
                                    selectedVariantIdx = selectedVariantIdx,
                                    onSelectVariant = { selectedVariantIdx = it },
                                    selected = item.id in selectedIds,
                                    onToggleSelect = {
                                        selectedIds = if (item.id in selectedIds) {
                                            selectedIds - item.id
                                        } else {
                                            selectedIds + item.id
                                        }
                                    },
                                    onStream = { previewMedia = effectiveItem to true },
                                    onPreview = { previewMedia = effectiveItem to false },
                                    onDownload = {
                                        onDownloadItem(effectiveItem, convertTsToMp4Aac)
                                        onClose()
                                    },
                                    onRemove = { onRemoveItem(item.id) },
                                    onCopyLink = {
                                        copyToClipboard(context, effectiveItem.url)
                                        Toast.makeText(context, "Download link copied.", Toast.LENGTH_SHORT).show()
                                    },
                                    onShareLink = {
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, effectiveItem.url)
                                        }
                                        context.startActivity(Intent.createChooser(share, "Share Link"))
                                    },
                                    onShowLink = { inspectUrlMedia = effectiveItem }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = DialogLightBorder)

                    // Bottom bar: CLEAR ALL | SORT | CLOSE
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                selectedIds = emptySet()
                                onClearAll()
                            },
                            modifier = Modifier.testTag("detected_clear_all_button")
                        ) {
                            Text("CLEAR ALL", color = DialogWarningOrange, fontWeight = FontWeight.Bold)
                        }

                        Box {
                            TextButton(
                                onClick = { showSortMenu = true },
                                modifier = Modifier.testTag("detected_sort_button")
                            ) {
                                Text("SORT: ${sortMode.label}", color = DialogLightText, fontWeight = FontWeight.SemiBold)
                            }
                            DropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false }
                            ) {
                                MediaSortMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(mode.label) },
                                        onClick = {
                                            sortMode = mode
                                            showSortMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        TextButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("detected_close_button")
                        ) {
                            Text("CLOSE", color = DialogLightText, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    // Native Stream / Preview Dialog
    previewMedia?.let { (item, isStreamMode) ->
        MediaPreviewPlayerDialog(
            media = item,
            isStreamMode = isStreamMode,
            onDownload = {
                previewMedia = null
                onDownloadItem(item, convertTsToMp4Aac)
                onClose()
            },
            onDismiss = { previewMedia = null }
        )
    }

    // Show full download link dialog
    inspectUrlMedia?.let { item ->
        AlertDialog(
            onDismissRequest = { inspectUrlMedia = null },
            containerColor = EmbossedRaised,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Download Link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.fileName, color = TextPrimary, style = MaterialTheme.typography.titleSmall)
                    Text(item.url, color = AmberPrimary, style = MonoLabelStyle)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    copyToClipboard(context, item.url)
                    Toast.makeText(context, "Copied URL", Toast.LENGTH_SHORT).show()
                    inspectUrlMedia = null
                }) {
                    Text("Copy", color = AmberPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectUrlMedia = null }) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun DetectedMediaRowCard(
    item: DetectedBrowserMedia,
    selectedVariantIdx: Int,
    onSelectVariant: (Int) -> Unit,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onStream: () -> Unit,
    onPreview: () -> Unit,
    onDownload: () -> Unit,
    onRemove: () -> Unit,
    onCopyLink: () -> Unit,
    onShareLink: () -> Unit,
    onShowLink: () -> Unit
) {
    var showOverflow by remember { mutableStateOf(false) }

    Surface(
        color = DialogLightCard,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) AmberPrimary else DialogLightBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDownload)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(checkedColor = AmberPrimary, checkmarkColor = Color.Black)
                )
                Icon(
                    imageVector = when (item.kind) {
                        MediaFormatKind.VIDEO_WITH_AUDIO, MediaFormatKind.VIDEO_ONLY -> Icons.Outlined.Movie
                        MediaFormatKind.AUDIO_ONLY -> Icons.Outlined.AudioFile
                        MediaFormatKind.SUBTITLE -> Icons.Outlined.Subtitles
                        else -> Icons.Outlined.InsertDriveFile
                    },
                    contentDescription = null,
                    tint = DialogWarningOrange,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = DialogLightText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = item.url,
                        style = MonoLabelStyle,
                        color = DialogLightSubtext,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val sizeLabel = item.contentLengthBytes?.let { UrlValidator.formatBytes(it) } ?: "unknown"
                    val isVideoKind = item.kind == MediaFormatKind.VIDEO_WITH_AUDIO || item.kind == MediaFormatKind.VIDEO_ONLY
                    val displayResolution = item.resolution?.let {
                        UrlValidator.normalizeResolutionLabel(it) ?: it
                    } ?: if (isVideoKind) "Resolution unavailable" else null

                    val metaParts = buildList {
                        add(item.sourceTypeLabel)
                        add(sizeLabel)
                        item.segmentCount?.let { add("$it parts") }
                        displayResolution?.let { add(it) }
                        item.durationMs?.let { dur ->
                            UrlValidator.formatDuration(dur).takeIf { it.isNotBlank() }?.let { add(it) }
                        }
                    }
                    Text(
                        text = metaParts.joinToString(" • "),
                        style = MaterialTheme.typography.labelSmall,
                        color = DialogLightSubtext,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!item.unavailabilityNote.isNullOrBlank()) {
                        Text(
                            text = item.unavailabilityNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = DialogWarningOrange
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = { showOverflow = true },
                        modifier = Modifier.testTag("detected_item_overflow_${item.id}")
                    ) {
                        Icon(Icons.Outlined.MoreVert, "Resource options", tint = DialogLightText)
                    }
                    DropdownMenu(
                        expanded = showOverflow,
                        onDismissRequest = { showOverflow = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("1. Stream") },
                            leadingIcon = { Icon(Icons.Outlined.PlayArrow, null) },
                            onClick = { showOverflow = false; onStream() }
                        )
                        DropdownMenuItem(
                            text = { Text("2. Preview") },
                            leadingIcon = { Icon(Icons.Outlined.Visibility, null) },
                            onClick = { showOverflow = false; onPreview() }
                        )
                        DropdownMenuItem(
                            text = { Text("3. Download") },
                            leadingIcon = { Icon(Icons.Outlined.Download, null) },
                            enabled = item.isDownloadAvailable,
                            onClick = { showOverflow = false; onDownload() }
                        )
                        DropdownMenuItem(
                            text = { Text("4. Remove link") },
                            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) },
                            onClick = { showOverflow = false; onRemove() }
                        )
                        DropdownMenuItem(
                            text = { Text("5. Copy download link") },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) },
                            onClick = { showOverflow = false; onCopyLink() }
                        )
                        DropdownMenuItem(
                            text = { Text("6. Share link") },
                            leadingIcon = { Icon(Icons.Outlined.Share, null) },
                            onClick = { showOverflow = false; onShareLink() }
                        )
                        DropdownMenuItem(
                            text = { Text("7. Show download link") },
                            leadingIcon = { Icon(Icons.Outlined.Link, null) },
                            onClick = { showOverflow = false; onShowLink() }
                        )
                    }
                }
            }

            if (item.variants.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 46.dp, end = 10.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item.variants.forEachIndexed { vIdx, variant ->
                        val isPicked = vIdx == selectedVariantIdx
                        Surface(
                            color = if (isPicked) AmberPrimary else DialogLightSurface,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (isPicked) AmberPrimary else DialogLightBorder),
                            modifier = Modifier.clickable { onSelectVariant(vIdx) }
                        ) {
                            Text(
                                text = variant.qualityLabel,
                                style = MonoLabelStyle.copy(fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium),
                                color = if (isPicked) Color.Black else DialogLightText,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaPreviewPlayerDialog(
    media: DetectedBrowserMedia,
    isStreamMode: Boolean,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var audioPlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(media.url) {
        onDispose {
            runCatching { audioPlayer?.release() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PrimaryBackground,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = {
            Text(if (isStreamMode) "Stream Media" else "Preview Media")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = media.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (media.kind == MediaFormatKind.AUDIO_ONLY) {
                    Text(
                        text = "Audio stream preview: ${media.mimeType}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Button(
                        onClick = {
                            runCatching {
                                audioPlayer?.release()
                                audioPlayer = MediaPlayer().apply {
                                    setDataSource(media.url)
                                    prepareAsync()
                                    setOnPreparedListener { start() }
                                    setOnErrorListener { _, what, extra ->
                                        errorMessage = "Audio playback error ($what/$extra)."
                                        true
                                    }
                                }
                            }.onFailure {
                                errorMessage = it.message ?: "Unable to stream audio."
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = Color.Black)
                    ) {
                        Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Play Audio Stream")
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                VideoView(ctx).apply {
                                    val controller = MediaController(ctx)
                                    controller.setAnchorView(this)
                                    setMediaController(controller)
                                    setVideoURI(Uri.parse(media.url))
                                    setOnPreparedListener { mp ->
                                        mp.isLooping = !isStreamMode
                                        start()
                                    }
                                    setOnErrorListener { _, what, extra ->
                                        errorMessage = "Preview unavailable for this stream format ($what/$extra)."
                                        true
                                    }
                                }
                            }
                        )
                    }
                }
                errorMessage?.let { err ->
                    Text(err, style = MaterialTheme.typography.bodySmall, color = AmberPrimary)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDownload,
                colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = Color.Black)
            ) {
                Text("Download")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = TextSecondary)
            }
        }
    )
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("UDM Link", text))
}
