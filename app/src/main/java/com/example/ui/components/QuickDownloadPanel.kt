package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.domain.model.MediaFormatKind
import com.example.domain.model.MediaFormatOption
import com.example.domain.model.MediaInfo
import com.example.domain.model.SubtitleOption
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.ErrorContainer
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.util.UrlValidator

sealed interface QuickDownloadUiState {
    data object Loading : QuickDownloadUiState
    data class Ready(val mediaInfo: MediaInfo) : QuickDownloadUiState
    data class Error(val message: String, val url: String) : QuickDownloadUiState
}

@Composable
fun QuickDownloadPanelContent(
    state: QuickDownloadUiState,
    onDismiss: () -> Unit,
    onStartDownload: (MediaInfo, MediaFormatOption, SubtitleOption?) -> Unit,
    onOpenInBrowser: ((String) -> Unit)? = null,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(GraphiteSurface)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Quick Download",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("quick_download_close_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Close Quick Download",
                    tint = TextSecondary
                )
            }
        }

        HorizontalDivider(color = SubtleDivider, modifier = Modifier.padding(vertical = 8.dp))

        when (state) {
            is QuickDownloadUiState.Loading -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(
                        color = AmberPrimary,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(32.dp)
                    )
                    Text(
                        text = "Inspecting source and available formats...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            is QuickDownloadUiState.Error -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = ErrorRed
                        )
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRetry,
                            border = BorderStroke(1.dp, HairlineBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Retry", color = TextPrimary)
                        }
                        if (onOpenInBrowser != null) {
                            Button(
                                onClick = { onOpenInBrowser(state.url) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberPrimary,
                                    contentColor = AmoledBlack
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Outlined.OpenInBrowser, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Browser")
                            }
                        }
                    }
                }
            }

            is QuickDownloadUiState.Ready -> {
                val info = state.mediaInfo
                var selectedFormat by remember(info.id) {
                    mutableStateOf(info.formats.firstOrNull())
                }
                var selectedSubtitle by remember(info.id) {
                    mutableStateOf<SubtitleOption?>(null)
                }

                // Media summary header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(CharcoalElevated)
                            .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!info.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = info.thumbnailUrl,
                                contentDescription = info.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.InsertDriveFile,
                                contentDescription = null,
                                tint = AmberPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = info.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = AmberContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = info.platform,
                                    style = MonoLabelStyle,
                                    color = AmberPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            if (info.durationMs > 0) {
                                Text(
                                    text = UrlValidator.formatDuration(info.durationMs),
                                    style = MonoLabelStyle,
                                    color = TextSecondary
                                )
                            }
                            if (info.supportsRange) {
                                Text(
                                    text = "Resumable",
                                    style = MonoLabelStyle,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }

                if (!info.isAvailable || info.formats.isEmpty()) {
                    Surface(
                        color = ErrorContainer,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ErrorRed.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp)
                    ) {
                        Text(
                            text = info.unavailabilityReason ?: "No downloadable formats are exposed for this URL.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                    if (onOpenInBrowser != null) {
                        Button(
                            onClick = { onOpenInBrowser(info.sourceUrl) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = AmberPrimary,
                                contentColor = AmoledBlack
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("quick_download_open_browser_button")
                        ) {
                            Icon(Icons.Outlined.OpenInBrowser, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Open in Built-In Browser")
                        }
                    }
                } else {
                    Text(
                        text = "AVAILABLE FORMATS",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                        modifier = Modifier.padding(top = 10.dp, bottom = 6.dp)
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(info.formats, key = { it.id }) { format ->
                            val isSelected = selectedFormat?.id == format.id
                            FormatOptionRow(
                                option = format,
                                selected = isSelected,
                                onClick = { selectedFormat = format }
                            )
                        }
                    }

                    AnimatedVisibility(visible = info.subtitles.isNotEmpty()) {
                        Column(modifier = Modifier.padding(top = 12.dp)) {
                            Text(
                                text = "SUBTITLES",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextTertiary,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                            info.subtitles.forEach { sub ->
                                val isSubSelected = selectedSubtitle?.id == sub.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isSubSelected) AmberContainer else CharcoalElevated)
                                        .clickable {
                                            selectedSubtitle = if (isSubSelected) null else sub
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Subtitles,
                                            contentDescription = null,
                                            tint = if (isSubSelected) AmberPrimary else TextSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "${sub.languageLabel} (${sub.format})",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextPrimary
                                        )
                                    }
                                    if (isSubSelected) {
                                        Icon(
                                            imageVector = Icons.Outlined.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = AmberPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                            }
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Button(
                        onClick = {
                            selectedFormat?.let { fmt ->
                                onStartDownload(info, fmt, selectedSubtitle)
                            }
                        },
                        enabled = selectedFormat != null,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberPrimary,
                            contentColor = AmoledBlack
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("quick_download_start_button")
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Start Download",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FormatOptionRow(
    option: MediaFormatOption,
    selected: Boolean,
    onClick: () -> Unit
) {
    val icon = when (option.kind) {
        MediaFormatKind.VIDEO_WITH_AUDIO, MediaFormatKind.VIDEO_ONLY -> Icons.Outlined.Movie
        MediaFormatKind.AUDIO_ONLY -> Icons.Outlined.AudioFile
        else -> Icons.Outlined.InsertDriveFile
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) AmberContainer else CharcoalElevated)
            .border(
                width = 1.dp,
                color = if (selected) AmberPrimary.copy(alpha = 0.65f) else HairlineBorder,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) AmberPrimary else TextSecondary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.label,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = TextPrimary
            )
            val metaParts = buildList {
                add(option.mimeType)
                option.resolution?.let { add(it) }
                option.estimatedSizeBytes?.let { add(UrlValidator.formatBytes(it)) }
            }
            Text(
                text = metaParts.joinToString(" • "),
                style = MonoLabelStyle,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = AmberPrimary,
                unselectedColor = TextTertiary
            )
        )
    }
}
