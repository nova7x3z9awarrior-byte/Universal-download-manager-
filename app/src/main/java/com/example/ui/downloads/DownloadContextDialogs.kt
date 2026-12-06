package com.example.ui.downloads

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.entity.DownloadTaskEntity
import com.example.download.DownloadEngine
import com.example.download.RedownloadOptions
import com.example.download.TaskSettingsUpdate
import com.example.ui.components.EmbossedSurface
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.EmbossedBorder
import com.example.ui.theme.EmbossedDivider
import com.example.ui.theme.EmbossedRaised
import com.example.ui.theme.EmbossedRecessed
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.SecondaryBackground
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import java.io.File

@Composable
fun CompletedDownloadThreeDotMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onOpenFolder: () -> Unit,
    onRedownload: () -> Unit,
    onRedownloadWithOptions: () -> Unit,
    onRemove: () -> Unit,
    onCopyDownloadLink: () -> Unit,
    onCopyMoveRename: () -> Unit,
    onProperties: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = CharcoalElevated,
        modifier = Modifier.testTag("completed_download_menu")
    ) {
        CompletedMenuItem(
            label = "Open",
            icon = Icons.AutoMirrored.Outlined.OpenInNew,
            tag = "completed_menu_open",
            onClick = { onDismiss(); onOpen() }
        )
        CompletedMenuItem(
            label = "Share",
            icon = Icons.Outlined.Share,
            tag = "completed_menu_share",
            onClick = { onDismiss(); onShare() }
        )
        CompletedMenuItem(
            label = "Open folder",
            icon = Icons.Outlined.FolderOpen,
            tag = "completed_menu_open_folder",
            onClick = { onDismiss(); onOpenFolder() }
        )
        CompletedMenuItem(
            label = "Redownload",
            icon = Icons.Outlined.RestartAlt,
            tag = "completed_menu_redownload",
            onClick = { onDismiss(); onRedownload() }
        )
        CompletedMenuItem(
            label = "Redownload with additional options",
            icon = Icons.Outlined.Tune,
            tag = "completed_menu_redownload_options",
            onClick = { onDismiss(); onRedownloadWithOptions() }
        )
        CompletedMenuItem(
            label = "Remove",
            icon = Icons.Outlined.DeleteOutline,
            tint = ErrorRed,
            tag = "completed_menu_remove",
            onClick = { onDismiss(); onRemove() }
        )
        CompletedMenuItem(
            label = "Copy download link",
            icon = Icons.Outlined.ContentCopy,
            tag = "completed_menu_copy_link",
            onClick = { onDismiss(); onCopyDownloadLink() }
        )
        CompletedMenuItem(
            label = "Copy/Move/Rename file(s)",
            icon = Icons.AutoMirrored.Outlined.DriveFileMove,
            tag = "completed_menu_copy_move_rename",
            onClick = { onDismiss(); onCopyMoveRename() }
        )
        CompletedMenuItem(
            label = "Properties",
            icon = Icons.Outlined.Info,
            tag = "completed_menu_properties",
            onClick = { onDismiss(); onProperties() }
        )
    }
}

@Composable
private fun CompletedMenuItem(
    label: String,
    icon: ImageVector,
    tag: String,
    tint: Color = TextPrimary,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = { Text(label, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(icon, null, tint = if (tint == ErrorRed) ErrorRed else TextSecondary) },
        onClick = onClick,
        modifier = Modifier.testTag(tag)
    )
}

private data class IncompleteMenuEntry(
    val label: String,
    val icon: ImageVector,
    val tag: String,
    val accent: Boolean = false,
    val onClick: () -> Unit
)

@Composable
fun IncompleteDownloadContextMenuDialog(
    task: DownloadTaskEntity,
    onDismiss: () -> Unit,
    onOpenFolder: () -> Unit,
    onForceStart: () -> Unit,
    onRefreshLink: () -> Unit,
    onRefreshLinkInBrowser: () -> Unit,
    onUpdateLinks: () -> Unit,
    onRemoveFromScheduler: () -> Unit,
    onChangeSettings: () -> Unit,
    onRedownload: () -> Unit,
    onRedownloadWithOptions: () -> Unit,
    onCopyDownloadLink: () -> Unit,
    onCopyDownloadLinkAndFileName: () -> Unit,
    onExportDownload: () -> Unit,
    onRenameFile: () -> Unit
) {
    val entries = remember(task.id) {
        listOf(
            IncompleteMenuEntry("Open folder", Icons.Outlined.FolderOpen, "incomplete_menu_1", onClick = onOpenFolder),
            IncompleteMenuEntry("Force start", Icons.Outlined.PlayArrow, "incomplete_menu_2", accent = true, onClick = onForceStart),
            IncompleteMenuEntry("Refresh link", Icons.Outlined.Refresh, "incomplete_menu_3", onClick = onRefreshLink),
            IncompleteMenuEntry("Refresh link in browser", Icons.Outlined.Link, "incomplete_menu_4", onClick = onRefreshLinkInBrowser),
            IncompleteMenuEntry("Update Download/Referer page link", Icons.Outlined.EditNote, "incomplete_menu_5", onClick = onUpdateLinks),
            IncompleteMenuEntry("Remove from scheduler", Icons.Outlined.EventBusy, "incomplete_menu_6", onClick = onRemoveFromScheduler),
            IncompleteMenuEntry("Change settings", Icons.Outlined.Settings, "incomplete_menu_7", onClick = onChangeSettings),
            IncompleteMenuEntry("Redownload", Icons.Outlined.RestartAlt, "incomplete_menu_8", onClick = onRedownload),
            IncompleteMenuEntry("Redownload with additional options", Icons.Outlined.Tune, "incomplete_menu_9", onClick = onRedownloadWithOptions),
            IncompleteMenuEntry("Copy download link", Icons.Outlined.ContentCopy, "incomplete_menu_10", onClick = onCopyDownloadLink),
            IncompleteMenuEntry("Copy download link + File name", Icons.Outlined.ContentCopy, "incomplete_menu_11", onClick = onCopyDownloadLinkAndFileName),
            IncompleteMenuEntry("Export download", Icons.Outlined.Share, "incomplete_menu_12", onClick = onExportDownload),
            IncompleteMenuEntry("Rename file", Icons.Outlined.DriveFileRenameOutline, "incomplete_menu_13", onClick = onRenameFile)
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        EmbossedSurface(
            backgroundColor = SecondaryBackground,
            borderColor = EmbossedBorder,
            cornerRadius = 16.dp,
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 460.dp)
                .heightIn(max = 580.dp)
                .testTag("incomplete_context_menu")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EmbossedRaised)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = task.fileName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${task.status.name.lowercase().replaceFirstChar { it.uppercase() }} • ${task.platform}",
                            style = MonoLabelStyle,
                            color = AmberPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Outlined.Close, "Close menu", tint = TextSecondary)
                    }
                }

                HorizontalDivider(color = EmbossedDivider)

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("incomplete_context_menu_list"),
                    contentPadding = PaddingValues(vertical = 6.dp)
                ) {
                    itemsIndexed(entries, key = { _, item -> item.tag }) { _, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable {
                                    onDismiss()
                                    item.onClick()
                                }
                                .padding(horizontal = 16.dp, vertical = 11.dp)
                                .testTag(item.tag),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = if (item.accent) AmberPrimary else TextSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (item.accent) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (item.accent) AmberPrimary else TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RemoveDownloadConfirmDialog(
    task: DownloadTaskEntity,
    onDismiss: () -> Unit,
    onConfirm: (alsoDeleteFile: Boolean) -> Unit
) {
    // Explicitly unchecked by default as required for safe completed download removal
    var alsoDeleteFile by remember(task.id) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CharcoalElevated,
        title = { Text("Remove Download", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Remove \"${task.fileName}\" from your downloads list?",
                    color = TextSecondary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { alsoDeleteFile = !alsoDeleteFile }
                        .padding(vertical = 4.dp)
                        .testTag("remove_also_delete_row")
                ) {
                    Checkbox(
                        checked = alsoDeleteFile,
                        onCheckedChange = { alsoDeleteFile = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = AmberPrimary,
                            checkmarkColor = Color.Black,
                            uncheckedColor = TextSecondary
                        ),
                        modifier = Modifier.testTag("remove_also_delete_checkbox")
                    )
                    Text("Also delete file from storage", color = TextPrimary)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(alsoDeleteFile) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (alsoDeleteFile) ErrorRed else AmberPrimary,
                    contentColor = if (alsoDeleteFile) TextPrimary else Color.Black
                ),
                modifier = Modifier.testTag("remove_confirm_button")
            ) {
                Text("Remove")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}

@Composable
fun UpdateDownloadLinksDialog(
    task: DownloadTaskEntity,
    onDismiss: () -> Unit,
    onSave: (sourcePageUrl: String, resolvedUrl: String, refererUrl: String?) -> Unit
) {
    var sourcePageUrl by remember(task.id) { mutableStateOf(task.sourcePageUrl.ifBlank { task.url }) }
    var resolvedUrl by remember(task.id) { mutableStateOf(task.resolvedUrl) }
    var refererUrl by remember(task.id) { mutableStateOf(task.refererUrl.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CharcoalElevated,
        title = { Text("Update Download / Referer Link", color = TextPrimary) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = sourcePageUrl,
                    onValueChange = { sourcePageUrl = it },
                    label = { Text("Download / Source Page URL") },
                    singleLine = true,
                    colors = darkFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("update_links_source_input")
                )
                OutlinedTextField(
                    value = resolvedUrl,
                    onValueChange = { resolvedUrl = it },
                    label = { Text("Direct File / Stream URL") },
                    singleLine = true,
                    colors = darkFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("update_links_resolved_input")
                )
                OutlinedTextField(
                    value = refererUrl,
                    onValueChange = { refererUrl = it },
                    label = { Text("Referer URL (optional)") },
                    singleLine = true,
                    colors = darkFieldColors(),
                    modifier = Modifier.fillMaxWidth().testTag("update_links_referer_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (resolvedUrl.isNotBlank() || sourcePageUrl.isNotBlank()) {
                        onSave(
                            sourcePageUrl.trim(),
                            resolvedUrl.trim().ifBlank { sourcePageUrl.trim() },
                            refererUrl.trim().takeIf { it.isNotBlank() }
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = Color.Black),
                modifier = Modifier.testTag("update_links_save_button")
            ) {
                Text("Save Links")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}

@Composable
fun TaskSettingsAndRedownloadDialog(
    title: String,
    confirmLabel: String,
    task: DownloadTaskEntity,
    defaultDownloadsDir: File,
    defaultSegments: Int,
    onDismiss: () -> Unit,
    onConfirmRedownload: ((RedownloadOptions) -> Unit)? = null,
    onConfirmSettings: ((TaskSettingsUpdate) -> Unit)? = null
) {
    var fileName by remember(task.id) { mutableStateOf(task.fileName) }
    var useVault by remember(task.id) { mutableStateOf(task.isHiddenVault) }
    val initialSubfolder = remember(task.id) {
        val parent = File(task.destinationPath).parentFile
        if (!task.isHiddenVault && parent != null && parent.absolutePath != defaultDownloadsDir.absolutePath) {
            parent.name
        } else {
            ""
        }
    }
    var subfolderName by remember(task.id) { mutableStateOf(initialSubfolder) }
    var priority by remember(task.id) { mutableIntStateOf(task.priority) }
    var segments by remember(task.id) { mutableIntStateOf(task.parallelSegmentsOverride ?: defaultSegments) }
    var maxRetries by remember(task.id) { mutableIntStateOf(task.maxRetriesOverride ?: 2) }
    var refererUrl by remember(task.id) { mutableStateOf(task.refererUrl.orEmpty()) }
    var customHeaders by remember(task.id) { mutableStateOf(formatHeadersForEditor(task.customHeadersJson)) }
    var authUser by remember(task.id) { mutableStateOf("") }
    var authPass by remember(task.id) { mutableStateOf("") }
    var convertTsToMp4 by remember(task.id) { mutableStateOf(task.convertTsToMp4Aac) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        EmbossedSurface(
            backgroundColor = CharcoalElevated,
            borderColor = EmbossedBorder,
            cornerRadius = 16.dp,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 500.dp)
                .heightIn(max = 620.dp)
                .testTag("task_options_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EmbossedRaised)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Outlined.Close, "Close", tint = TextSecondary)
                    }
                }

                HorizontalDivider(color = EmbossedDivider)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = { Text("File name") },
                        singleLine = true,
                        colors = darkFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("options_filename_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Save to Hidden Vault", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                            Text("Keep private inside .udm_vault", color = TextSecondary, style = MonoLabelStyle)
                        }
                        Switch(
                            checked = useVault,
                            onCheckedChange = { useVault = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = AmberPrimary
                            )
                        )
                    }

                    if (!useVault) {
                        OutlinedTextField(
                            value = subfolderName,
                            onValueChange = { subfolderName = it },
                            label = { Text("Subfolder under Downloads (optional)") },
                            placeholder = { Text("e.g. Videos or Courses") },
                            singleLine = true,
                            colors = darkFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Priority selector
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Priority", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(-1 to "Low", 0 to "Normal", 10 to "High").forEach { (pVal, pLabel) ->
                                FilterChip(
                                    selected = (pVal == -1 && priority < 0) ||
                                        (pVal == 0 && priority in 0..4) ||
                                        (pVal == 10 && priority >= 5),
                                    onClick = { priority = pVal },
                                    label = { Text(pLabel) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = AmberContainer,
                                        selectedLabelColor = AmberPrimary,
                                        containerColor = EmbossedRecessed,
                                        labelColor = TextSecondary
                                    )
                                )
                            }
                        }
                    }

                    // Segments & Retries
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Segments: $segments", style = MonoLabelStyle, color = TextPrimary)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(1, 2, 4, 8).forEach { seg ->
                                    FilterChip(
                                        selected = segments == seg,
                                        onClick = { segments = seg },
                                        label = { Text("$seg") },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = AmberContainer,
                                            selectedLabelColor = AmberPrimary,
                                            containerColor = EmbossedRecessed,
                                            labelColor = TextSecondary
                                        )
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Retries: $maxRetries", style = MonoLabelStyle, color = TextPrimary)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(0, 2, 5).forEach { retry ->
                                    FilterChip(
                                        selected = maxRetries == retry,
                                        onClick = { maxRetries = retry },
                                        label = { Text("$retry") },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = AmberContainer,
                                            selectedLabelColor = AmberPrimary,
                                            containerColor = EmbossedRecessed,
                                            labelColor = TextSecondary
                                        )
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = refererUrl,
                        onValueChange = { refererUrl = it },
                        label = { Text("Referer header URL (optional)") },
                        singleLine = true,
                        colors = darkFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = customHeaders,
                        onValueChange = { customHeaders = it },
                        label = { Text("Custom headers (Key: Value per line)") },
                        minLines = 2,
                        maxLines = 4,
                        colors = darkFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = authUser,
                            onValueChange = { authUser = it },
                            label = { Text("Auth user") },
                            singleLine = true,
                            colors = darkFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = authPass,
                            onValueChange = { authPass = it },
                            label = { Text("Auth pass") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            colors = darkFieldColors(),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Convert TS / HLS to MP4", color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = convertTsToMp4,
                            onCheckedChange = { convertTsToMp4 = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = AmberPrimary
                            )
                        )
                    }
                }

                HorizontalDivider(color = EmbossedDivider)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = TextSecondary)
                    }
                    Spacer(Modifier.size(8.dp))
                    Button(
                        onClick = {
                            val cleanName = fileName.trim().ifBlank { task.fileName }
                            val destDirPath = when {
                                useVault -> null
                                subfolderName.isNotBlank() -> File(defaultDownloadsDir, subfolderName.trim()).absolutePath
                                else -> defaultDownloadsDir.absolutePath
                            }
                            val authHeader = if (authUser.isNotBlank() || authPass.isNotBlank()) {
                                DownloadEngine.buildBasicAuthHeader(authUser, authPass)
                            } else {
                                task.basicAuthHeader
                            }
                            val cleanReferer = refererUrl.trim().takeIf { it.isNotBlank() }
                            val cleanHeaders = customHeaders.trim().takeIf { it.isNotBlank() }

                            onConfirmRedownload?.invoke(
                                RedownloadOptions(
                                    fileName = cleanName,
                                    destinationDir = destDirPath,
                                    isHiddenVault = useVault,
                                    priority = priority,
                                    parallelSegmentsOverride = segments,
                                    maxRetriesOverride = maxRetries,
                                    refererUrl = cleanReferer,
                                    customHeadersJson = cleanHeaders,
                                    basicAuthHeader = authHeader,
                                    convertTsToMp4Aac = convertTsToMp4
                                )
                            )
                            onConfirmSettings?.invoke(
                                TaskSettingsUpdate(
                                    fileName = cleanName,
                                    isHiddenVault = useVault,
                                    destinationDir = destDirPath,
                                    priority = priority,
                                    parallelSegmentsOverride = segments,
                                    maxRetriesOverride = maxRetries,
                                    refererUrl = cleanReferer,
                                    customHeadersJson = cleanHeaders,
                                    basicAuthHeader = authHeader,
                                    convertTsToMp4Aac = convertTsToMp4
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = Color.Black),
                        modifier = Modifier.testTag("options_confirm_button")
                    ) {
                        Text(confirmLabel)
                    }
                }
            }
        }
    }
}

@Composable
fun CopyMoveRenameDialog(
    task: DownloadTaskEntity,
    downloadsRootDir: File,
    vaultDir: File,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onCopyToFolder: (File) -> Unit,
    onMoveToFolder: (File, Boolean) -> Unit
) {
    var mode by remember(task.id) { mutableIntStateOf(0) } // 0 = Rename, 1 = Copy, 2 = Move
    var newName by remember(task.id) { mutableStateOf(task.fileName) }
    var targetFolderName by remember(task.id) { mutableStateOf("Videos") }
    var targetVault by remember(task.id) { mutableStateOf(false) }

    val quickFolders = listOf("Downloads Root", "Videos", "Music", "Documents", "Archives", "Hidden Vault")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CharcoalElevated,
        title = { Text("Copy / Move / Rename File", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Rename", "Copy", "Move").forEachIndexed { idx, label ->
                        FilterChip(
                            selected = mode == idx,
                            onClick = { mode = idx },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmberContainer,
                                selectedLabelColor = AmberPrimary,
                                containerColor = EmbossedRecessed,
                                labelColor = TextSecondary
                            )
                        )
                    }
                }

                if (mode == 0) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("New file name") },
                        singleLine = true,
                        colors = darkFieldColors(),
                        modifier = Modifier.fillMaxWidth().testTag("cmr_rename_input")
                    )
                } else {
                    Text(
                        text = "Quick destinations",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        quickFolders.chunked(3).forEach { rowItems ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowItems.forEach { preset ->
                                    val selected = (preset == "Hidden Vault" && targetVault) ||
                                        (preset == "Downloads Root" && !targetVault && targetFolderName.isBlank()) ||
                                        (!targetVault && targetFolderName.equals(preset, ignoreCase = true))
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            when (preset) {
                                                "Hidden Vault" -> targetVault = true
                                                "Downloads Root" -> {
                                                    targetVault = false
                                                    targetFolderName = ""
                                                }
                                                else -> {
                                                    targetVault = false
                                                    targetFolderName = preset
                                                }
                                            }
                                        },
                                        label = { Text(preset, style = MaterialTheme.typography.labelSmall) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = AmberContainer,
                                            selectedLabelColor = AmberPrimary,
                                            containerColor = EmbossedRecessed,
                                            labelColor = TextSecondary
                                        )
                                    )
                                }
                            }
                        }
                    }

                    if (!targetVault) {
                        OutlinedTextField(
                            value = targetFolderName,
                            onValueChange = { targetFolderName = it },
                            label = { Text("Folder name (blank = root)") },
                            singleLine = true,
                            colors = darkFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when (mode) {
                        0 -> if (newName.isNotBlank()) onRename(newName.trim())
                        1 -> {
                            val dir = when {
                                targetVault -> vaultDir
                                targetFolderName.isBlank() -> downloadsRootDir
                                else -> File(downloadsRootDir, targetFolderName.trim())
                            }
                            onCopyToFolder(dir)
                        }
                        2 -> {
                            val dir = when {
                                targetVault -> vaultDir
                                targetFolderName.isBlank() -> downloadsRootDir
                                else -> File(downloadsRootDir, targetFolderName.trim())
                            }
                            onMoveToFolder(dir, targetVault)
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = Color.Black),
                modifier = Modifier.testTag("cmr_confirm_button")
            ) {
                Text(when (mode) { 0 -> "Rename"; 1 -> "Copy"; else -> "Move" })
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}

@Composable
fun ExportDownloadDialog(
    task: DownloadTaskEntity,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val exportText = remember(task) { DownloadEngine.formatTaskExportText(task) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CharcoalElevated,
        title = { Text("Export Download", color = TextPrimary) },
        text = {
            Surface(
                color = EmbossedRecessed,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, EmbossedBorder)
            ) {
                Text(
                    text = exportText,
                    style = MonoLabelStyle,
                    color = TextPrimary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("UDM Download Export", exportText))
                        Toast.makeText(context, "Export details copied to clipboard.", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                ) {
                    Text("Copy", color = AmberPrimary)
                }
                Button(
                    onClick = {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "UDM Download: ${task.fileName}")
                            putExtra(Intent.EXTRA_TEXT, exportText)
                        }
                        context.startActivity(Intent.createChooser(share, "Export ${task.fileName}"))
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = Color.Black)
                ) {
                    Text("Share")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = TextSecondary) }
        }
    )
}

@Composable
private fun darkFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = TextPrimary,
    unfocusedTextColor = TextPrimary,
    focusedBorderColor = AmberPrimary,
    unfocusedBorderColor = EmbossedBorder,
    focusedLabelColor = AmberPrimary,
    unfocusedLabelColor = TextSecondary
)

private fun formatHeadersForEditor(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val parsed = DownloadEngine.parseCustomHeaders(raw)
    if (parsed.isEmpty()) return raw
    return parsed.entries.joinToString("\n") { (k, v) -> "$k: $v" }
}
