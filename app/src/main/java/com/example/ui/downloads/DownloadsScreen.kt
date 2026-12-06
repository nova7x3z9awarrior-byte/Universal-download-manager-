package com.example.ui.downloads

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.example.AppContainer
import com.example.data.local.entity.DownloadTaskEntity
import com.example.domain.model.DownloadStatus
import com.example.files.FilePropertiesDetail
import com.example.ui.components.FilePropertiesSheetContent
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.util.UrlValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class DownloadFilterTab(val label: String) {
    ALL("All"),
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    FAILED("Failed")
}

enum class DownloadSortOption(val label: String) {
    NEWEST("Newest"),
    NAME("Name"),
    SIZE("Size"),
    STATUS("Status")
}

class DownloadsViewModel(val container: AppContainer) : ViewModel() {

    private val _selectedTab = MutableStateFlow(DownloadFilterTab.ALL)
    val selectedTab: StateFlow<DownloadFilterTab> = _selectedTab

    private val _sortOption = MutableStateFlow(DownloadSortOption.NEWEST)
    val sortOption: StateFlow<DownloadSortOption> = _sortOption

    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedIds: StateFlow<Set<String>> = _selectedIds

    val tasks: StateFlow<List<DownloadTaskEntity>> = combine(
        container.downloadEngine.observeTasks(),
        _selectedTab,
        _sortOption
    ) { all, tab, sort ->
        val filtered = when (tab) {
            DownloadFilterTab.ALL -> all
            DownloadFilterTab.DOWNLOADING -> all.filter {
                it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.ANALYZING ||
                    it.status == DownloadStatus.PROCESSING
            }
            DownloadFilterTab.PAUSED -> all.filter { it.status == DownloadStatus.PAUSED }
            DownloadFilterTab.COMPLETED -> all.filter { it.status == DownloadStatus.COMPLETED }
            DownloadFilterTab.FAILED -> all.filter {
                it.status == DownloadStatus.FAILED || it.status == DownloadStatus.CANCELED
            }
        }
        when (sort) {
            DownloadSortOption.NEWEST -> filtered.sortedByDescending { it.createdAt }
            DownloadSortOption.NAME -> filtered.sortedBy { it.fileName.lowercase() }
            DownloadSortOption.SIZE -> filtered.sortedByDescending { it.totalBytes }
            DownloadSortOption.STATUS -> filtered.sortedBy { it.status.ordinal }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectTab(tab: DownloadFilterTab) {
        _selectedTab.value = tab
    }

    fun setSort(sort: DownloadSortOption) {
        _sortOption.value = sort
    }

    fun toggleSelection(id: String) {
        val current = _selectedIds.value
        _selectedIds.value = if (id in current) current - id else current + id
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun pause(id: String) = viewModelScope.launch { container.downloadEngine.pause(id) }
    fun resume(id: String) = viewModelScope.launch { container.downloadEngine.resume(id) }
    fun cancel(id: String) = viewModelScope.launch { container.downloadEngine.cancel(id) }
    fun retry(id: String) = viewModelScope.launch { container.downloadEngine.retry(id) }
    fun restart(id: String) = viewModelScope.launch { container.downloadEngine.restart(id) }
    fun refreshLink(id: String) = viewModelScope.launch { container.downloadEngine.refreshExpiredSource(id) }
    fun rename(id: String, name: String) = viewModelScope.launch { container.downloadEngine.renameTask(id, name) }
    fun delete(id: String, deleteFile: Boolean) = viewModelScope.launch {
        container.downloadEngine.deleteTask(id, deleteFile)
    }

    fun bulkPause() = viewModelScope.launch {
        _selectedIds.value.forEach { container.downloadEngine.pause(it) }
        clearSelection()
    }

    fun bulkResume() = viewModelScope.launch {
        _selectedIds.value.forEach { container.downloadEngine.resume(it) }
        clearSelection()
    }

    fun bulkDelete(deleteFiles: Boolean) = viewModelScope.launch {
        _selectedIds.value.forEach { container.downloadEngine.deleteTask(it, deleteFiles) }
        clearSelection()
    }

    suspend fun inspectProperties(task: DownloadTaskEntity): FilePropertiesDetail? {
        return container.fileManagerRepository.getFileProperties(task.destinationPath)
            ?: FilePropertiesDetail(
                file = com.example.files.ManagedFileItem(
                    path = task.destinationPath,
                    name = task.fileName,
                    extension = task.fileName.substringAfterLast('.', ""),
                    mimeType = task.mimeType,
                    sizeBytes = task.totalBytes.coerceAtLeast(task.downloadedBytes),
                    lastModified = task.updatedAt,
                    category = com.example.files.FileCategory.DOWNLOADS,
                    isDirectory = false,
                    sourceTask = task
                ),
                mediaInspection = null
            )
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = DownloadsViewModel(container) as T
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    modifier: Modifier = Modifier
) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSortMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var propertiesDetail by remember { mutableStateOf<FilePropertiesDetail?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AmoledBlack)
    ) {
        // Header or Bulk Selection Bar
        if (selectedIds.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GraphiteSurface)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = viewModel::clearSelection) {
                        Icon(Icons.Outlined.Close, "Clear selection", tint = TextPrimary)
                    }
                    Text(
                        text = "${selectedIds.size} selected",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                Row {
                    IconButton(onClick = viewModel::bulkPause) {
                        Icon(Icons.Outlined.Pause, "Pause selected", tint = AmberPrimary)
                    }
                    IconButton(onClick = viewModel::bulkResume) {
                        Icon(Icons.Outlined.PlayArrow, "Resume selected", tint = AmberPrimary)
                    }
                    IconButton(onClick = { viewModel.bulkDelete(deleteFiles = true) }) {
                        Icon(Icons.Outlined.DeleteOutline, "Delete selected", tint = ErrorRed)
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Downloads",
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                Box {
                    IconButton(
                        onClick = { showSortMenu = true },
                        modifier = Modifier.testTag("downloads_sort_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Sort,
                            contentDescription = "Sort downloads",
                            tint = TextSecondary
                        )
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false },
                        containerColor = CharcoalElevated
                    ) {
                        DownloadSortOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option.label,
                                        color = if (sortOption == option) AmberPrimary else TextPrimary
                                    )
                                },
                                onClick = {
                                    viewModel.setSort(option)
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }
            }
        }

        // Category Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 10.dp)
        ) {
            items(DownloadFilterTab.entries, key = { it.name }) { tab ->
                val isSelected = selectedTab == tab
                FilterChip(
                    selected = isSelected,
                    onClick = { viewModel.selectTab(tab) },
                    label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AmberContainer,
                        selectedLabelColor = AmberPrimary,
                        containerColor = GraphiteSurface,
                        labelColor = TextSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = HairlineBorder,
                        selectedBorderColor = AmberPrimary.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.testTag("downloads_tab_${tab.name.lowercase()}")
                )
            }
        }

        HorizontalDivider(color = SubtleDivider)

        if (tasks.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "No downloads in ${selectedTab.label.lowercase()}",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                    Text(
                        text = "Paste a link on Home or browse media in the Built-in Browser.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(tasks, key = { it.id }) { task ->
                    DownloadItemCard(
                        task = task,
                        selected = task.id in selectedIds,
                        inSelectionMode = selectedIds.isNotEmpty(),
                        onTap = {
                            if (selectedIds.isNotEmpty()) {
                                viewModel.toggleSelection(task.id)
                            } else if (task.status == DownloadStatus.COMPLETED) {
                                val f = File(task.destinationPath)
                                if (f.exists()) {
                                    runCatching {
                                        context.startActivity(
                                            viewModel.container.fileManagerRepository.buildOpenIntent(f, task.mimeType)
                                        )
                                    }.onFailure {
                                        Toast.makeText(context, "No viewer available for ${task.mimeType}", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else {
                                scope.launch {
                                    propertiesDetail = viewModel.inspectProperties(task)
                                }
                            }
                        },
                        onLongPress = { viewModel.toggleSelection(task.id) },
                        onPause = { viewModel.pause(task.id) },
                        onResume = { viewModel.resume(task.id) },
                        onRetry = { viewModel.retry(task.id) },
                        onRestart = { viewModel.restart(task.id) },
                        onCancel = { viewModel.cancel(task.id) },
                        onRefreshLink = { viewModel.refreshLink(task.id) },
                        onRename = { renameTarget = task },
                        onDelete = { deleteTarget = task },
                        onShare = {
                            val f = File(task.destinationPath)
                            if (f.exists()) {
                                val intent = viewModel.container.fileManagerRepository.buildShareIntent(listOf(f), task.mimeType)
                                context.startActivity(Intent.createChooser(intent, "Share ${task.fileName}"))
                            }
                        },
                        onOpen = {
                            val f = File(task.destinationPath)
                            if (f.exists()) {
                                runCatching {
                                    context.startActivity(
                                        viewModel.container.fileManagerRepository.buildOpenIntent(f, task.mimeType)
                                    )
                                }.onFailure {
                                    Toast.makeText(context, "No viewer available for ${task.mimeType}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onProperties = {
                            scope.launch {
                                propertiesDetail = viewModel.inspectProperties(task)
                            }
                        }
                    )
                }
            }
        }
    }

    renameTarget?.let { task ->
        var newName by remember(task.id) { mutableStateOf(task.fileName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = CharcoalElevated,
            title = { Text("Rename Download", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text("Filename") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotBlank()) {
                            viewModel.rename(task.id, newName.trim())
                            renameTarget = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmoledBlack)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }

    deleteTarget?.let { task ->
        var alsoDeleteFile by remember(task.id) { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = CharcoalElevated,
            title = { Text("Delete Download", color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Remove \"${task.fileName}\" from downloads?", color = TextSecondary)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = alsoDeleteFile, onCheckedChange = { alsoDeleteFile = it })
                        Text("Also delete file from storage", color = TextPrimary)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.delete(task.id, alsoDeleteFile)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ErrorRed, contentColor = TextPrimary)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    propertiesDetail?.let { detail ->
        ModalBottomSheet(
            onDismissRequest = { propertiesDetail = null },
            sheetState = sheetState,
            containerColor = GraphiteSurface,
            contentColor = TextPrimary
        ) {
            FilePropertiesSheetContent(
                detail = detail,
                fileManager = viewModel.container.fileManagerRepository,
                onDismiss = { propertiesDetail = null },
                onRename = { newName ->
                    scope.launch {
                        viewModel.container.fileManagerRepository.renameFile(detail.file.path, newName)
                        propertiesDetail = null
                    }
                },
                onMoveToSubfolder = { folderName ->
                    scope.launch {
                        val destDir = File(viewModel.container.fileManagerRepository.getRootDirectory(), folderName)
                        viewModel.container.fileManagerRepository.moveFile(detail.file.path, destDir)
                        propertiesDetail = null
                    }
                },
                onCopyToSubfolder = { folderName ->
                    scope.launch {
                        val destDir = File(viewModel.container.fileManagerRepository.getRootDirectory(), folderName)
                        viewModel.container.fileManagerRepository.copyFile(detail.file.path, destDir)
                        propertiesDetail = null
                    }
                },
                onDelete = {
                    val taskId = detail.file.sourceTask?.id
                    if (taskId != null) {
                        viewModel.delete(taskId, deleteFile = true)
                    } else {
                        scope.launch { viewModel.container.fileManagerRepository.deleteFiles(listOf(detail.file.path)) }
                    }
                    propertiesDetail = null
                }
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun DownloadItemCard(
    task: DownloadTaskEntity,
    selected: Boolean,
    inSelectionMode: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onRestart: () -> Unit,
    onCancel: () -> Unit,
    onRefreshLink: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onOpen: () -> Unit,
    onProperties: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    val progressFraction = if (task.totalBytes > 0) {
        (task.downloadedBytes.toFloat() / task.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else if (task.status == DownloadStatus.COMPLETED) 1f else 0f

    val animatedProgress by animateFloatAsState(
        targetValue = progressFraction,
        label = "download_progress"
    )

    val typeIcon = when {
        task.mimeType.startsWith("video/") -> Icons.Outlined.Movie
        task.mimeType.startsWith("audio/") -> Icons.Outlined.AudioFile
        else -> Icons.Outlined.InsertDriveFile
    }

    val statusColor = when (task.status) {
        DownloadStatus.COMPLETED -> SuccessGreen
        DownloadStatus.FAILED, DownloadStatus.CANCELED -> ErrorRed
        DownloadStatus.DOWNLOADING, DownloadStatus.PROCESSING -> AmberPrimary
        else -> TextSecondary
    }

    Surface(
        color = if (selected) AmberContainer else GraphiteSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) AmberPrimary else HairlineBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress
            )
            .testTag("download_item_${task.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CharcoalElevated),
                    contentAlignment = Alignment.Center
                ) {
                    if (!task.thumbnailUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = task.thumbnailUrl,
                            contentDescription = task.fileName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.matchParentSize()
                        )
                    } else {
                        Icon(
                            imageVector = typeIcon,
                            contentDescription = null,
                            tint = if (task.status == DownloadStatus.COMPLETED) SuccessGreen else AmberPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = task.fileName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    val sizeLine = buildString {
                        if (task.totalBytes > 0) {
                            append(UrlValidator.formatBytes(task.downloadedBytes))
                            append(" / ")
                            append(UrlValidator.formatBytes(task.totalBytes))
                        } else if (task.downloadedBytes > 0) {
                            append(UrlValidator.formatBytes(task.downloadedBytes))
                        } else {
                            append(task.platform)
                        }
                        if (task.status == DownloadStatus.DOWNLOADING && task.speedBytesPerSec > 0) {
                            append(" • ")
                            append(UrlValidator.formatSpeed(task.speedBytesPerSec))
                        }
                        if (task.status == DownloadStatus.DOWNLOADING && task.etaSeconds > 0) {
                            append(" • ETA ")
                            append(UrlValidator.formatEta(task.etaSeconds))
                        }
                    }

                    Text(
                        text = sizeLine,
                        style = MonoLabelStyle,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (!inSelectionMode) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        when (task.status) {
                            DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED, DownloadStatus.ANALYZING -> {
                                IconButton(onClick = onPause) {
                                    Icon(Icons.Outlined.Pause, "Pause", tint = AmberPrimary)
                                }
                            }
                            DownloadStatus.PAUSED -> {
                                IconButton(onClick = onResume) {
                                    Icon(Icons.Outlined.PlayArrow, "Resume", tint = AmberPrimary)
                                }
                            }
                            DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
                                IconButton(onClick = onRetry) {
                                    Icon(Icons.Outlined.Refresh, "Retry", tint = AmberPrimary)
                                }
                            }
                            DownloadStatus.COMPLETED -> {
                                IconButton(onClick = onOpen) {
                                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open", tint = SuccessGreen)
                                }
                            }
                            DownloadStatus.PROCESSING -> Unit
                        }

                        Box {
                            IconButton(onClick = { menuExpanded = true }) {
                                Icon(Icons.Outlined.MoreVert, "More actions", tint = TextSecondary)
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                                containerColor = CharcoalElevated
                            ) {
                                if (task.status == DownloadStatus.COMPLETED) {
                                    DropdownMenuItem(
                                        text = { Text("Open", color = TextPrimary) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = TextSecondary) },
                                        onClick = { menuExpanded = false; onOpen() }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Share", color = TextPrimary) },
                                        leadingIcon = { Icon(Icons.Outlined.Share, null, tint = TextSecondary) },
                                        onClick = { menuExpanded = false; onShare() }
                                    )
                                }
                                if (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.QUEUED) {
                                    DropdownMenuItem(
                                        text = { Text("Cancel", color = TextPrimary) },
                                        leadingIcon = { Icon(Icons.Outlined.Close, null, tint = TextSecondary) },
                                        onClick = { menuExpanded = false; onCancel() }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Restart", color = TextPrimary) },
                                    leadingIcon = { Icon(Icons.Outlined.RestartAlt, null, tint = TextSecondary) },
                                    onClick = { menuExpanded = false; onRestart() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Refresh Expired Link", color = TextPrimary) },
                                    leadingIcon = { Icon(Icons.Outlined.Refresh, null, tint = TextSecondary) },
                                    onClick = { menuExpanded = false; onRefreshLink() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Rename", color = TextPrimary) },
                                    leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null, tint = TextSecondary) },
                                    onClick = { menuExpanded = false; onRename() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Properties", color = TextPrimary) },
                                    leadingIcon = { Icon(Icons.Outlined.Info, null, tint = TextSecondary) },
                                    onClick = { menuExpanded = false; onProperties() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete", color = ErrorRed) },
                                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = ErrorRed) },
                                    onClick = { menuExpanded = false; onDelete() }
                                )
                            }
                        }
                    }
                }
            }

            if (task.status != DownloadStatus.COMPLETED) {
                if (task.totalBytes <= 0 && (task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.PROCESSING || task.status == DownloadStatus.ANALYZING)) {
                    LinearProgressIndicator(
                        color = AmberPrimary,
                        trackColor = CharcoalElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        color = statusColor,
                        trackColor = CharcoalElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (task.status == DownloadStatus.COMPLETED) {
                        Icon(Icons.Outlined.CheckCircle, null, tint = SuccessGreen, modifier = Modifier.size(14.dp))
                    } else if (task.status == DownloadStatus.FAILED) {
                        Icon(Icons.Outlined.ErrorOutline, null, tint = ErrorRed, modifier = Modifier.size(14.dp))
                    }
                    Text(
                        text = task.errorMessage?.takeIf { task.status == DownloadStatus.FAILED }
                            ?: "${task.status.name.lowercase().replaceFirstChar { it.uppercase() }} • ${task.platform}",
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (task.totalBytes > 0 && task.status != DownloadStatus.COMPLETED) {
                    Text(
                        text = "${(progressFraction * 100).toInt()}%",
                        style = MonoLabelStyle,
                        color = TextSecondary
                    )
                }
            }
        }
    }
}
