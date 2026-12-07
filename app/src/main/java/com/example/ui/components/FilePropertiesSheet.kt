package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.files.FileManagerRepository
import com.example.files.FilePropertiesDetail
import com.example.ui.player.UdmMediaPlayerDialog
import com.example.ui.player.isPlayableMediaFile
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.EmbossedBorder
import com.example.ui.theme.EmbossedDivider
import com.example.ui.theme.EmbossedRaised
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.SecondaryBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.util.UrlValidator
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun FilePropertiesSheetContent(
    detail: FilePropertiesDetail,
    fileManager: FileManagerRepository,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onMoveToSubfolder: (String) -> Unit,
    onCopyToSubfolder: (String) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val item = detail.file
    val task = item.sourceTask
    val media = detail.mediaInspection
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    var showRenameDialog by remember { mutableStateOf(false) }
    var showFolderAction by remember { mutableStateOf<String?>(null) }
    var showInlinePlayer by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SecondaryBackground)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "File Properties",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Outlined.Close, contentDescription = "Close", tint = TextSecondary)
            }
        }

        HorizontalDivider(color = EmbossedDivider, modifier = Modifier.padding(vertical = 8.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PropertyRow("File Name", item.name)
            PropertyRow("Extension", item.extension.ifBlank { "None" }.uppercase())
            PropertyRow("MIME Type", item.mimeType)
            PropertyRow("File Size", "${UrlValidator.formatBytes(item.sizeBytes)} (${item.sizeBytes} bytes)")
            PropertyRow("Storage", if (item.isHiddenVault) "Private UDM Vault" else "Downloads")
            PropertyRow("Location", item.path, mono = true)
            PropertyRow("Modified Date", dateFormat.format(Date(item.lastModified)))
            if (!detail.md5Checksum.isNullOrBlank()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        PropertyRow("MD5 Checksum", detail.md5Checksum, mono = true)
                    }
                    IconButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("MD5", detail.md5Checksum))
                        Toast.makeText(context, "MD5 copied.", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Outlined.ContentCopy, "Copy MD5", tint = AmberPrimary, modifier = Modifier.size(18.dp))
                    }
                }
            }
            if (task != null) {
                PropertyRow("Created Date", dateFormat.format(Date(task.createdAt)))
                PropertyRow("Source", task.platform)
                PropertyRow("Original URL", task.url, mono = true)
                task.completedAt?.let {
                    PropertyRow("Download Date", dateFormat.format(Date(it)))
                }
                task.subtitleLanguage?.let {
                    PropertyRow("Subtitles", it.uppercase())
                }
            }
            val resolution = media?.resolutionLabel ?: task?.resolution
            if (!resolution.isNullOrBlank()) {
                PropertyRow("Resolution", resolution)
            }
            val duration = media?.durationMs?.takeIf { it > 0 } ?: task?.durationMs ?: 0L
            if (duration > 0L) {
                PropertyRow("Duration", UrlValidator.formatDuration(duration))
            }
            if (media != null && (media.hasAudio || media.hasVideo)) {
                val trackSummary = buildList {
                    media.videoCodec?.let { add("Video: $it") }
                    media.audioCodec?.let { add("Audio: $it (${media.audioTrackCount} track)") }
                }.joinToString(" • ")
                if (trackSummary.isNotBlank()) {
                    PropertyRow("Media Tracks", trackSummary)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = EmbossedDivider)
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    val file = File(item.path)
                    if (!file.exists()) {
                        Toast.makeText(context, "File not found on storage.", Toast.LENGTH_SHORT).show()
                    } else if (isPlayableMediaFile(item.name, item.mimeType)) {
                        showInlinePlayer = true
                    } else {
                        runCatching {
                            context.startActivity(fileManager.buildOpenIntent(file, item.mimeType))
                        }.onFailure {
                            Toast.makeText(context, "No app installed to open ${item.mimeType}", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = Color.Black),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(46.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Open")
            }

            OutlinedButton(
                onClick = {
                    val file = File(item.path)
                    if (file.exists()) {
                        val shareIntent = fileManager.buildShareIntent(listOf(file), item.mimeType)
                        context.startActivity(Intent.createChooser(shareIntent, "Share ${item.name}"))
                    }
                },
                border = BorderStroke(1.dp, EmbossedBorder),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(46.dp)
            ) {
                Icon(Icons.Outlined.Share, null, Modifier.size(18.dp), tint = TextPrimary)
                Spacer(Modifier.width(6.dp))
                Text("Share", color = TextPrimary)
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = { showRenameDialog = true }) {
                Icon(Icons.Outlined.DriveFileRenameOutline, null, Modifier.size(16.dp), tint = TextSecondary)
                Spacer(Modifier.width(4.dp))
                Text("Rename", color = TextPrimary)
            }
            TextButton(onClick = { showFolderAction = "move" }) {
                Icon(Icons.Outlined.DriveFileMove, null, Modifier.size(16.dp), tint = TextSecondary)
                Spacer(Modifier.width(4.dp))
                Text("Move", color = TextPrimary)
            }
            TextButton(onClick = { showFolderAction = "copy" }) {
                Icon(Icons.Outlined.ContentCopy, null, Modifier.size(16.dp), tint = TextSecondary)
                Spacer(Modifier.width(4.dp))
                Text("Copy", color = TextPrimary)
            }
            TextButton(onClick = onDelete) {
                Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(16.dp), tint = ErrorRed)
                Spacer(Modifier.width(4.dp))
                Text("Delete", color = ErrorRed)
            }
        }
    }

    if (showInlinePlayer) {
        val file = File(item.path)
        UdmMediaPlayerDialog(
            title = item.name,
            mediaUrl = Uri.fromFile(file).toString(),
            mimeType = item.mimeType,
            isStreamMode = false,
            onExternalOpen = {
                runCatching {
                    context.startActivity(fileManager.buildOpenIntent(file, item.mimeType))
                }.onFailure {
                    Toast.makeText(context, "No app installed to open ${item.mimeType}", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showInlinePlayer = false }
        )
    }

    if (showRenameDialog) {
        var newName by remember { mutableStateOf(item.name) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = EmbossedRaised,
            title = { Text("Rename File", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text("File name") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            onRename(newName.trim())
                            showRenameDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = Color.Black)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    showFolderAction?.let { action ->
        var folderName by remember { mutableStateOf("Archive") }
        AlertDialog(
            onDismissRequest = { showFolderAction = null },
            containerColor = EmbossedRaised,
            title = {
                Text(
                    text = if (action == "move") "Move to Subfolder" else "Copy to Subfolder",
                    color = TextPrimary
                )
            },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    singleLine = true,
                    label = { Text("Subfolder name inside Downloads") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (folderName.isNotBlank()) {
                            if (action == "move") onMoveToSubfolder(folderName.trim())
                            else onCopyToSubfolder(folderName.trim())
                            showFolderAction = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = Color.Black)
                ) {
                    Text(if (action == "move") "Move" else "Copy")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFolderAction = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun PropertyRow(label: String, value: String, mono: Boolean = false) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = TextTertiary
        )
        Text(
            text = value,
            style = if (mono) MonoLabelStyle else MaterialTheme.typography.bodyMedium,
            color = TextPrimary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}
