package com.example.ui.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Visibility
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.browser.BrowserMediaDetector
import com.example.domain.model.DetectedBrowserMedia
import com.example.domain.model.DetectedMediaState
import com.example.domain.model.MediaDetectionFilter
import com.example.domain.model.MediaFormatKind
import com.example.domain.model.MediaSortMode
import com.example.ui.player.UdmMediaPlayerDialog
import com.example.ui.theme.DialogWarningOrange
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricBlueContainer
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.OnAccent
import com.example.ui.theme.ScrimOverlayColor
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextDisabled
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.UdmSurfaceElevated
import com.example.ui.theme.UdmSurfaceRaised
import com.example.ui.theme.UdmSurfaceRecessed
import com.example.util.UrlValidator

@Composable
fun DetectedFilesDialog(
    mediaList: List<DetectedBrowserMedia>,
    detectionState: DetectedMediaState,
    defaultConvertTsToMp4Aac: Boolean,
    onDownloadItem: (DetectedBrowserMedia, Boolean, Boolean) -> Unit,
    onDownloadSelected: (List<DetectedBrowserMedia>, Boolean) -> Unit,
    onRemoveItem: (String) -> Unit,
    onClearAll: () -> Unit,
    onRescanDom: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var activeFilter by remember { mutableStateOf(MediaDetectionFilter.ALL) }
    var sortMode by remember { mutableStateOf(MediaSortMode.SIZE_DESC) }
    var convertTsToMp4Aac by remember(defaultConvertTsToMp4Aac) {
        mutableStateOf(defaultConvertTsToMp4Aac)
    }
    var multiSelectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var showFilterMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var previewMedia by remember { mutableStateOf<Pair<DetectedBrowserMedia, Boolean>?>(null) }
    var inspectUrlMedia by remember { mutableStateOf<DetectedBrowserMedia?>(null) }
    var downloadConfirmMedia by remember { mutableStateOf<DetectedBrowserMedia?>(null) }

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
        BrowserMediaDetector.sortMediaList(filtered, sortMode)
    }

    val allSelected = filteredAndSorted.isNotEmpty() && filteredAndSorted.all { it.id in selectedIds }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ScrimOverlayColor)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = UdmSurfaceRaised,
                contentColor = TextPrimary,
                shape = RoundedCornerShape(10.dp),
                shadowElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth(0.95f)
                    .widthIn(max = 560.dp)
                    .heightIn(min = 360.dp, max = 680.dp)
                    .testTag("detected_files_dialog")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 1. Fixed Header Block
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "File(s) detected!",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Box {
                                IconButton(
                                    onClick = { showFilterMenu = true },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("detected_filter_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.FilterList,
                                        contentDescription = "Filter detected files",
                                        tint = if (activeFilter != MediaDetectionFilter.ALL) ElectricBlue else TextSecondary
                                    )
                                }
                                DropdownMenu(
                                    expanded = showFilterMenu,
                                    onDismissRequest = { showFilterMenu = false },
                                    containerColor = UdmSurfaceElevated
                                ) {
                                    MediaDetectionFilter.entries.forEach { f ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = f.label,
                                                    color = if (activeFilter == f) ElectricBlue else TextPrimary
                                                )
                                            },
                                            onClick = {
                                                activeFilter = f
                                                showFilterMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Select any file to download",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (selectedIds.isNotEmpty()) {
                                    Button(
                                        onClick = {
                                            val chosen = filteredAndSorted.filter { it.id in selectedIds }
                                            if (chosen.isNotEmpty()) {
                                                onDownloadSelected(chosen, convertTsToMp4Aac)
                                                onClose()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = ElectricBlue,
                                            contentColor = OnAccent
                                        ),
                                        shape = RoundedCornerShape(6.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "Download (${selectedIds.size})",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                        )
                                    }
                                }
                                Button(
                                    onClick = {
                                        activeFilter = MediaDetectionFilter.ALL
                                        sortMode = MediaSortMode.SIZE_DESC
                                        selectedIds = emptySet()
                                        multiSelectMode = false
                                        onRescanDom()
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricBlue,
                                        contentColor = OnAccent
                                    ),
                                    shape = RoundedCornerShape(6.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("detected_reset_button")
                                ) {
                                    Text(
                                        text = "RESET",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { convertTsToMp4Aac = !convertTsToMp4Aac }
                        ) {
                            Checkbox(
                                checked = convertTsToMp4Aac,
                                onCheckedChange = { convertTsToMp4Aac = it },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = ElectricBlue,
                                    uncheckedColor = TextSecondary,
                                    checkmarkColor = OnAccent
                                ),
                                modifier = Modifier.testTag("convert_ts_checkbox")
                            )
                            Text(
                                text = "Convert ts files to mp4 (video) and aac (audio) (Note: If you enable file conversion external subtitles might get out of sync in some cases)",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable {
                                    multiSelectMode = !multiSelectMode
                                    if (!multiSelectMode) selectedIds = emptySet()
                                }
                            ) {
                                Checkbox(
                                    checked = multiSelectMode || selectedIds.isNotEmpty(),
                                    onCheckedChange = { checked ->
                                        multiSelectMode = checked
                                        if (!checked) selectedIds = emptySet()
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = ElectricBlue,
                                        uncheckedColor = TextSecondary,
                                        checkmarkColor = OnAccent
                                    )
                                )
                                Text(
                                    text = "Select files to download",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                            }

                            val hasItems = filteredAndSorted.isNotEmpty()
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable(enabled = hasItems) {
                                    if (allSelected) {
                                        selectedIds = emptySet()
                                    } else {
                                        multiSelectMode = true
                                        selectedIds = filteredAndSorted.map { it.id }.toSet()
                                    }
                                }
                            ) {
                                Checkbox(
                                    checked = allSelected,
                                    enabled = hasItems,
                                    onCheckedChange = { checked ->
                                        if (checked) {
                                            multiSelectMode = true
                                            selectedIds = filteredAndSorted.map { it.id }.toSet()
                                        } else {
                                            selectedIds = emptySet()
                                        }
                                    },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = ElectricBlue,
                                        uncheckedColor = TextSecondary,
                                        disabledUncheckedColor = TextDisabled,
                                        checkmarkColor = OnAccent
                                    )
                                )
                                Text(
                                    text = "Select all",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (hasItems) TextPrimary else TextDisabled
                                )
                            }
                        }

                        Text(
                            text = buildAnnotatedString {
                                append("Note: Always preview link using the ")
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Stream") }
                                append(" or ")
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Preview") }
                                append(" option from the 3 dot menu before downloading to avoid any issue (like no sound, blank screen etc) after download")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = DialogWarningOrange,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    HorizontalDivider(color = SubtleDivider)

                    if (filteredAndSorted.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (detectionState == DetectedMediaState.DETECTING) {
                                    "Scanning page requests and HTML5 media tags..."
                                } else {
                                    "No downloadable media detected for this filter."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .testTag("detected_media_list")
                        ) {
                            items(filteredAndSorted, key = { it.id }) { item ->
                                var selectedVariantIdx by remember(item.id, item.variants.size) {
                                    mutableIntStateOf(0)
                                }
                                val chosenVariant = item.variants.getOrNull(selectedVariantIdx)
                                val effectiveItem = if (chosenVariant != null) {
                                    item.copy(
                                        url = chosenVariant.url,
                                        resolution = chosenVariant.resolution ?: item.resolution,
                                        mimeType = chosenVariant.mimeType ?: item.mimeType,
                                        audioTrackUrl = chosenVariant.audioTrackUrl ?: item.audioTrackUrl
                                    )
                                } else item

                                DetectedMediaRowItem(
                                    item = effectiveItem,
                                    selectedVariantIdx = selectedVariantIdx,
                                    onSelectVariant = { selectedVariantIdx = it },
                                    showCheckbox = multiSelectMode || selectedIds.isNotEmpty(),
                                    selected = item.id in selectedIds,
                                    onToggleSelect = {
                                        multiSelectMode = true
                                        selectedIds = if (item.id in selectedIds) {
                                            selectedIds - item.id
                                        } else {
                                            selectedIds + item.id
                                        }
                                    },
                                    onStream = { previewMedia = effectiveItem to true },
                                    onPreview = { previewMedia = effectiveItem to false },
                                    onOpenDownloadPopup = { downloadConfirmMedia = effectiveItem },
                                    onDownloadDirect = {
                                        onDownloadItem(effectiveItem, convertTsToMp4Aac, false)
                                        onClose()
                                    },
                                    onRemove = {
                                        selectedIds = selectedIds - item.id
                                        onRemoveItem(item.id)
                                    },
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
                                HorizontalDivider(color = SubtleDivider)
                            }
                        }
                    }

                    HorizontalDivider(color = SubtleDivider)

                    // Fixed Footer Action Bar: CLEAR ALL | SORT | CLOSE
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                selectedIds = emptySet()
                                multiSelectMode = false
                                onClearAll()
                            },
                            modifier = Modifier.testTag("detected_clear_all_button")
                        ) {
                            Text(
                                text = "CLEAR ALL",
                                color = ElectricBlue,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box {
                                TextButton(
                                    onClick = { showSortMenu = true },
                                    modifier = Modifier.testTag("detected_sort_button")
                                ) {
                                    Text(
                                        text = "SORT: ${sortMode.label.uppercase()}",
                                        color = ElectricBlue,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                DropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false },
                                    containerColor = UdmSurfaceElevated
                                ) {
                                    MediaSortMode.entries.forEach { mode ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = mode.label,
                                                    color = if (sortMode == mode) ElectricBlue else TextPrimary
                                                )
                                            },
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
                                Text(
                                    text = "CLOSE",
                                    color = ElectricBlue,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }

            // Detected Media Item Download Popup (strictly bound to the tapped item)
            downloadConfirmMedia?.let { selectedItem ->
                DetectedMediaDownloadPopup(
                    item = selectedItem,
                    initialConvertTs = convertTsToMp4Aac,
                    onPreview = { configured ->
                        previewMedia = configured to true
                    },
                    onConfirmDownload = { configuredItem, convertTs, saveToVault ->
                        downloadConfirmMedia = null
                        onDownloadItem(configuredItem, convertTs, saveToVault)
                        onClose()
                    },
                    onDismiss = { downloadConfirmMedia = null }
                )
            }
        }
    }

    // Native Media3 ExoPlayer Stream / Preview Dialog
    previewMedia?.let { (item, isStreamMode) ->
        UdmMediaPlayerDialog(
            title = item.fileName,
            mediaUrl = item.url,
            mimeType = item.mimeType,
            audioTrackUrl = item.audioTrackUrl,
            customHeadersJson = item.requestHeadersJson,
            refererUrl = item.pageUrl,
            isStreamMode = isStreamMode,
            onDownload = if (item.isDownloadAvailable) {
                {
                    previewMedia = null
                    downloadConfirmMedia = item
                }
            } else null,
            onDismiss = { previewMedia = null }
        )
    }

    // Show full download link dialog
    inspectUrlMedia?.let { item ->
        AlertDialog(
            onDismissRequest = { inspectUrlMedia = null },
            containerColor = UdmSurfaceElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Download Link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.fileName, color = TextPrimary, style = MaterialTheme.typography.titleSmall)
                    Text(item.url, color = ElectricBlue, style = MonoLabelStyle)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    copyToClipboard(context, item.url)
                    Toast.makeText(context, "Copied URL", Toast.LENGTH_SHORT).show()
                    inspectUrlMedia = null
                }) {
                    Text("Copy", color = ElectricBlue)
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
private fun DetectedMediaDownloadPopup(
    item: DetectedBrowserMedia,
    initialConvertTs: Boolean,
    onPreview: (DetectedBrowserMedia) -> Unit,
    onConfirmDownload: (DetectedBrowserMedia, Boolean, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var editedFileName by remember(item.id, item.url) { mutableStateOf(item.fileName) }
    var convertTs by remember(item.id, initialConvertTs) { mutableStateOf(initialConvertTs) }
    var saveToVault by remember(item.id) { mutableStateOf(false) }
    var selectedVariantIdx by remember(item.id) {
        val matchIdx = item.variants.indexOfFirst { it.url == item.url }
        mutableIntStateOf(if (matchIdx >= 0) matchIdx else 0)
    }

    val chosenVariant = item.variants.getOrNull(selectedVariantIdx)
    val effectiveUrl = chosenVariant?.url ?: item.url
    val effectiveResolution = chosenVariant?.resolution ?: item.resolution
    val effectiveMime = chosenVariant?.mimeType ?: item.mimeType
    val effectiveAudioTrack = chosenVariant?.audioTrackUrl ?: item.audioTrackUrl

    val configuredItem = item.copy(
        fileName = editedFileName.trim().ifBlank { item.fileName },
        url = effectiveUrl,
        resolution = effectiveResolution,
        mimeType = effectiveMime,
        audioTrackUrl = effectiveAudioTrack
    )

    BackHandler { onDismiss() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimOverlayColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = UdmSurfaceRaised,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .testTag("detected_media_download_popup")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Download Media",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    Surface(
                        color = ElectricBlueContainer,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = item.sourceTypeLabel,
                            style = MonoLabelStyle.copy(fontWeight = FontWeight.Bold),
                            color = ElectricBlue,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                HorizontalDivider(color = SubtleDivider)

                OutlinedTextField(
                    value = editedFileName,
                    onValueChange = { editedFileName = it },
                    label = { Text("File name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricBlue,
                        unfocusedBorderColor = HairlineBorder,
                        focusedLabelColor = ElectricBlue,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("detected_download_filename_input")
                )

                // Exact item metadata summary
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(UdmSurfaceRecessed)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val sizeText = item.contentLengthBytes?.let { UrlValidator.formatBytes(it) } ?: "Unknown size"
                    val resText = effectiveResolution ?: "Auto"
                    val durText = item.durationMs?.takeIf { it > 0 }?.let { UrlValidator.formatDuration(it) }
                    Text(
                        text = buildString {
                            append(sizeText)
                            append(" • ")
                            append(resText)
                            if (durText != null) append(" • $durText")
                            item.segmentCount?.let { append(" • $it parts") }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = effectiveUrl,
                        style = MonoLabelStyle,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("detected_popup_url")
                    )
                }

                if (item.variants.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Quality / Variant",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            item.variants.forEachIndexed { vIdx, variant ->
                                val picked = vIdx == selectedVariantIdx
                                Surface(
                                    color = if (picked) ElectricBlue else UdmSurfaceRecessed,
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.clickable { selectedVariantIdx = vIdx }
                                ) {
                                    Text(
                                        text = variant.qualityLabel,
                                        style = MonoLabelStyle.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (picked) OnAccent else TextPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Destination selector (Downloads vs Hidden Vault)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = if (!saveToVault) ElectricBlueContainer else UdmSurfaceRecessed,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { saveToVault = false }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.Folder, null, tint = if (!saveToVault) ElectricBlue else TextSecondary, modifier = Modifier.size(16.dp))
                            Text(
                                "Downloads",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (!saveToVault) ElectricBlue else TextPrimary
                            )
                        }
                    }
                    Surface(
                        color = if (saveToVault) ElectricBlueContainer else UdmSurfaceRecessed,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { saveToVault = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.Lock, null, tint = if (saveToVault) ElectricBlue else TextSecondary, modifier = Modifier.size(16.dp))
                            Text(
                                "Hidden Vault",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (saveToVault) ElectricBlue else TextPrimary
                            )
                        }
                    }
                }

                if (item.isTsOrHls) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { convertTs = !convertTs }
                    ) {
                        Checkbox(
                            checked = convertTs,
                            onCheckedChange = { convertTs = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = ElectricBlue,
                                uncheckedColor = TextSecondary,
                                checkmarkColor = OnAccent
                            )
                        )
                        Text(
                            text = "Convert TS to MP4/AAC",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary
                        )
                    }
                }

                HorizontalDivider(color = SubtleDivider)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { onPreview(configuredItem) }) {
                        Icon(Icons.Outlined.PlayArrow, null, tint = ElectricBlue, modifier = Modifier.size(16.dp))
                        Text(" Preview", color = ElectricBlue)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = onDismiss) {
                            Text("Cancel", color = TextSecondary)
                        }
                        Button(
                            onClick = { onConfirmDownload(configuredItem, convertTs, saveToVault) },
                            enabled = item.isDownloadAvailable,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricBlue,
                                contentColor = OnAccent
                            ),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.testTag("detected_confirm_download_button")
                        ) {
                            Text("Download", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetectedMediaRowItem(
    item: DetectedBrowserMedia,
    selectedVariantIdx: Int,
    onSelectVariant: (Int) -> Unit,
    showCheckbox: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onStream: () -> Unit,
    onPreview: () -> Unit,
    onOpenDownloadPopup: () -> Unit,
    onDownloadDirect: () -> Unit,
    onRemove: () -> Unit,
    onCopyLink: () -> Unit,
    onShareLink: () -> Unit,
    onShowLink: () -> Unit
) {
    var showOverflow by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) ElectricBlueContainer else UdmSurfaceRaised)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("detected_item_${item.id}")
                .clickable(
                    onClick = {
                        if (showCheckbox) {
                            onToggleSelect()
                        } else if (item.isDownloadAvailable) {
                            onOpenDownloadPopup()
                        } else {
                            onStream()
                        }
                    }
                )
                .padding(start = 10.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (showCheckbox) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = ElectricBlue,
                        uncheckedColor = TextSecondary,
                        checkmarkColor = OnAccent
                    )
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.width(68.dp)
            ) {
                Icon(
                    imageVector = when (item.kind) {
                        MediaFormatKind.VIDEO_WITH_AUDIO, MediaFormatKind.VIDEO_ONLY -> Icons.Outlined.Movie
                        MediaFormatKind.AUDIO_ONLY -> Icons.Outlined.AudioFile
                        MediaFormatKind.SUBTITLE -> Icons.Outlined.Subtitles
                        else -> Icons.AutoMirrored.Outlined.InsertDriveFile
                    },
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(26.dp)
                )
                val sizeLabel = item.contentLengthBytes?.let { bytes ->
                    val prefix = if (item.segmentCount != null) "~" else ""
                    "$prefix${UrlValidator.formatBytes(bytes)}"
                } ?: "unknown"
                Text(
                    text = sizeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                item.segmentCount?.let { count ->
                    Text(
                        text = "$count parts",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.url,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.fileName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                item.resolution?.let { rawRes ->
                    val normalized = UrlValidator.normalizeResolutionLabel(rawRes) ?: rawRes
                    Text(
                        text = buildAnnotatedString {
                            append("Resolution: ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = TextPrimary)) {
                                append(normalized)
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                item.durationMs?.takeIf { it > 0L }?.let { dur ->
                    Text(
                        text = buildAnnotatedString {
                            append("Duration: ")
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = TextPrimary)) {
                                append(UrlValidator.formatDuration(dur))
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
                if (!item.audioTrackUrl.isNullOrBlank()) {
                    Text(
                        text = "${item.sourceTypeLabel} • Audio + Video",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricBlue,
                        maxLines = 1
                    )
                }
                if (!item.unavailabilityNote.isNullOrBlank()) {
                    Text(
                        text = item.unavailabilityNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = DialogWarningOrange,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { showOverflow = true },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("detected_item_overflow_${item.id}")
                ) {
                    Icon(Icons.Outlined.MoreVert, "Resource options", tint = TextSecondary)
                }
                DropdownMenu(
                    expanded = showOverflow,
                    onDismissRequest = { showOverflow = false },
                    containerColor = UdmSurfaceElevated
                ) {
                    DropdownMenuItem(
                        text = { Text("1. Stream", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.PlayArrow, null, tint = ElectricBlue) },
                        onClick = { showOverflow = false; onStream() }
                    )
                    DropdownMenuItem(
                        text = { Text("2. Preview", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Visibility, null, tint = ElectricBlue) },
                        onClick = { showOverflow = false; onPreview() }
                    )
                    DropdownMenuItem(
                        text = { Text("3. Download", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Download, null, tint = ElectricBlue) },
                        enabled = item.isDownloadAvailable,
                        onClick = { showOverflow = false; onDownloadDirect() }
                    )
                    DropdownMenuItem(
                        text = { Text("4. Remove link", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = TextSecondary) },
                        onClick = { showOverflow = false; onRemove() }
                    )
                    DropdownMenuItem(
                        text = { Text("5. Copy download link", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, tint = TextSecondary) },
                        onClick = { showOverflow = false; onCopyLink() }
                    )
                    DropdownMenuItem(
                        text = { Text("6. Share link", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Share, null, tint = TextSecondary) },
                        onClick = { showOverflow = false; onShareLink() }
                    )
                    DropdownMenuItem(
                        text = { Text("7. Show download link", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Link, null, tint = TextSecondary) },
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
                    .padding(start = 88.dp, end = 12.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item.variants.forEachIndexed { vIdx, variant ->
                    val isPicked = vIdx == selectedVariantIdx
                    Surface(
                        color = if (isPicked) ElectricBlue else UdmSurfaceRecessed,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.clickable { onSelectVariant(vIdx) }
                    ) {
                        Text(
                            text = variant.qualityLabel,
                            style = MonoLabelStyle.copy(
                                fontWeight = if (isPicked) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isPicked) OnAccent else TextPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("UDM Link", text))
}
