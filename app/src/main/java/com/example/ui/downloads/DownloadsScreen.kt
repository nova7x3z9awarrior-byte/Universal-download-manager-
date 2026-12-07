package com.example.ui.downloads

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.data.preferences.AppSettings
import com.example.domain.model.DownloadStatus
import com.example.download.DownloadEngine
import com.example.download.DownloadLiveProgress
import com.example.download.RedownloadOptions
import com.example.download.TaskSettingsUpdate
import com.example.files.FilePropertiesDetail
import com.example.ui.components.EmbossedSurface
import com.example.ui.components.FilePropertiesSheetContent
import com.example.ui.player.UdmMediaPlayerDialog
import com.example.ui.player.isPlayableMediaFile
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.EmbossedRaised
import com.example.ui.theme.EmbossedRecessed
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.OnAccent
import com.example.ui.theme.PrimaryBackground
import com.example.ui.theme.SecondaryBackground
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.util.UrlValidationResult
import com.example.util.UrlValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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

    private val _isSelectionMode = MutableStateFlow(false)
    val isSelectionMode: StateFlow<Boolean> = _isSelectionMode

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
            DownloadFilterTab.PAUSED -> all.filter {
                it.status == DownloadStatus.PAUSED || it.status == DownloadStatus.INCOMPLETE
            }
            DownloadFilterTab.COMPLETED -> all.filter { it.status == DownloadStatus.COMPLETED }
            DownloadFilterTab.FAILED -> all.filter {
                it.status == DownloadStatus.FAILED ||
                    it.status == DownloadStatus.CANCELED ||
                    it.status == DownloadStatus.EXPIRED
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

    fun toggleSelectionMode() {
        val next = !_isSelectionMode.value
        _isSelectionMode.value = next
        if (!next) {
            _selectedIds.value = emptySet()
        }
    }

    fun toggleSelection(id: String) {
        val current = _selectedIds.value
        val next = if (id in current) current - id else current + id
        _selectedIds.value = next
        if (next.isEmpty()) {
            _isSelectionMode.value = false
        } else {
            _isSelectionMode.value = true
        }
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
        _isSelectionMode.value = false
    }

    fun pause(id: String) = viewModelScope.launch { container.downloadEngine.pause(id) }
    fun resume(id: String) = viewModelScope.launch { container.downloadEngine.resume(id) }
    fun forceStart(id: String) = viewModelScope.launch { container.downloadEngine.forceStart(id) }
    fun removeFromScheduler(id: String) = viewModelScope.launch { container.downloadEngine.removeFromScheduler(id) }
    fun cancel(id: String) = viewModelScope.launch { container.downloadEngine.cancel(id) }
    fun retry(id: String) = viewModelScope.launch { container.downloadEngine.retry(id) }
    fun restart(id: String) = viewModelScope.launch { container.downloadEngine.restart(id) }

    fun redownload(id: String, options: RedownloadOptions? = null) = viewModelScope.launch {
        container.downloadEngine.redownloadTask(id, options)
    }

    fun refreshLink(id: String, onResult: (Result<String>) -> Unit = {}) = viewModelScope.launch {
        val res = container.downloadEngine.refreshExpiredSource(id)
        onResult(res)
    }

    fun updateLinks(
        id: String,
        sourcePageUrl: String,
        resolvedUrl: String,
        refererUrl: String?,
        onResult: (Result<Unit>) -> Unit = {}
    ) = viewModelScope.launch {
        val res = container.downloadEngine.updateTaskLinks(id, sourcePageUrl, resolvedUrl, refererUrl)
        onResult(res)
    }

    fun updateSettings(
        id: String,
        update: TaskSettingsUpdate,
        onResult: (Result<Unit>) -> Unit = {}
    ) = viewModelScope.launch {
        val res = container.downloadEngine.updateTaskSettings(id, update)
        onResult(res)
    }

    fun rename(id: String, name: String, onResult: (Result<Unit>) -> Unit = {}) = viewModelScope.launch {
        val res = container.downloadEngine.renameTask(id, name)
        onResult(res)
    }

    fun copyFileTo(id: String, targetDir: File, onResult: (Result<File>) -> Unit = {}) = viewModelScope.launch {
        val res = container.downloadEngine.copyTaskFileTo(id, targetDir)
        onResult(res)
    }

    fun moveFileTo(
        id: String,
        targetDir: File,
        isVault: Boolean,
        onResult: (Result<File>) -> Unit = {}
    ) = viewModelScope.launch {
        val res = container.downloadEngine.moveTaskFileTo(id, targetDir, isVault)
        onResult(res)
    }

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
    onOpenFolder: (dirPath: String, isVault: Boolean) -> Unit = { _, _ -> },
    onRefreshInBrowser: (taskId: String, targetUrl: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val tasks by viewModel.tasks.collectAsStateWithLifecycle()
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val selectedIds by viewModel.selectedIds.collectAsStateWithLifecycle()
    val isSelectionMode by viewModel.isSelectionMode.collectAsStateWithLifecycle()
    val settings by viewModel.container.preferencesRepository.settings.collectAsStateWithLifecycle(
        initialValue = AppSettings()
    )

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSortMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var propertiesDetail by remember { mutableStateOf<FilePropertiesDetail?>(null) }
    var incompleteContextTarget by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var redownloadOptionsTarget by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var updateLinksTarget by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var settingsTarget by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var copyMoveRenameTarget by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var exportTarget by remember { mutableStateOf<DownloadTaskEntity?>(null) }
    var showBatchDialog by remember { mutableStateOf(false) }
    var batchInitialInput by remember { mutableStateOf("") }
    var showGrabberDialog by remember { mutableStateOf(false) }
    var detectedClipUrl by remember { mutableStateOf<String?>(null) }
    var dismissedClipUrl by remember { mutableStateOf<String?>(null) }
    var playerTask by remember { mutableStateOf<DownloadTaskEntity?>(null) }

    fun copyTextToClipboard(label: String, value: String, toastMessage: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
    }

    fun openTaskFolder(task: DownloadTaskEntity) {
        val parent = File(task.destinationPath).parentFile
            ?: viewModel.container.downloadEngine.getEffectiveDirectory(task.isHiddenVault)
        if (!parent.exists()) parent.mkdirs()
        onOpenFolder(parent.absolutePath, task.isHiddenVault)
    }

    fun openCompletedFile(task: DownloadTaskEntity) {
        val f = File(task.destinationPath)
        if (!f.exists()) {
            Toast.makeText(context, "File not found on storage.", Toast.LENGTH_SHORT).show()
            return
        }
        if (isPlayableMediaFile(task.fileName, task.mimeType)) {
            playerTask = task
        } else {
            runCatching {
                context.startActivity(
                    viewModel.container.fileManagerRepository.buildOpenIntent(f, task.mimeType)
                )
            }.onFailure {
                Toast.makeText(context, "No viewer available for ${task.mimeType}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun shareCompletedFile(task: DownloadTaskEntity) {
        val f = File(task.destinationPath)
        if (f.exists()) {
            val intent = viewModel.container.fileManagerRepository.buildShareIntent(listOf(f), task.mimeType)
            context.startActivity(Intent.createChooser(intent, "Share ${task.fileName}"))
        } else {
            Toast.makeText(context, "File not found on storage.", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(settings.clipboardDetectionEnabled) {
        if (!settings.clipboardDetectionEnabled) {
            detectedClipUrl = null
        } else {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = cm?.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
            val candidate = UrlValidator.extractFirstUrl(clipText)
            if (candidate != null && candidate != dismissedClipUrl) {
                if (UrlValidator.validateHttpUrl(candidate) is UrlValidationResult.Valid) {
                    detectedClipUrl = candidate
                }
            } else {
                detectedClipUrl = null
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PrimaryBackground)
    ) {
        // Header or Bulk Selection Bar
        if (isSelectionMode || selectedIds.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SecondaryBackground)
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
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Downloads",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = TextPrimary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            batchInitialInput = ""
                            showBatchDialog = true
                        },
                        modifier = Modifier.testTag("downloads_batch_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "Add or Batch download",
                            tint = AmberPrimary
                        )
                    }
                    IconButton(
                        onClick = { showGrabberDialog = true },
                        modifier = Modifier.testTag("downloads_grabber_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Language,
                            contentDescription = "Website Grabber",
                            tint = TextSecondary
                        )
                    }
                    IconButton(
                        onClick = {
                            val urls = tasks.map { it.url }.filter { it.isNotBlank() }
                            if (urls.isEmpty()) {
                                Toast.makeText(context, "No download links to export.", Toast.LENGTH_SHORT).show()
                            } else {
                                val exported = viewModel.container.fileManagerRepository.exportLinksToText(urls)
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("UDM Download Links", exported))
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, exported)
                                }
                                context.startActivity(Intent.createChooser(share, "Export ${urls.size} UDM link(s)"))
                            }
                        },
                        modifier = Modifier.testTag("downloads_export_links_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Share,
                            contentDescription = "Export download links",
                            tint = TextSecondary
                        )
                    }
                    IconButton(
                        onClick = viewModel::toggleSelectionMode,
                        modifier = Modifier.testTag("downloads_select_mode_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckBox,
                            contentDescription = "Select multiple downloads",
                            tint = TextSecondary
                        )
                    }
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
        }

        // Clipboard Link Detection Banner
        val activeClipUrl = detectedClipUrl
        if (activeClipUrl != null && !isSelectionMode && selectedIds.isEmpty()) {
            EmbossedSurface(
                backgroundColor = SecondaryBackground,
                cornerRadius = 8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("downloads_clipboard_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Outlined.ContentPaste, null, tint = AmberPrimary, modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Clipboard link detected",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TextPrimary
                        )
                        Text(
                            text = activeClipUrl,
                            style = MonoLabelStyle,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = {
                            batchInitialInput = activeClipUrl
                            showBatchDialog = true
                            dismissedClipUrl = activeClipUrl
                            detectedClipUrl = null
                        }
                    ) {
                        Text("Queue", color = AmberPrimary, fontWeight = FontWeight.Bold)
                    }
                    IconButton(
                        onClick = {
                            dismissedClipUrl = activeClipUrl
                            detectedClipUrl = null
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Outlined.Close, "Dismiss clipboard link", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Category Filter Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 10.dp)
        ) {
            items(DownloadFilterTab.entries, key = { it.name }) { tab ->
                val isSelected = selectedTab == tab
                FilterChip(
                    selected = isSelected,
                    onClick = { viewModel.selectTab(tab) },
                    label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                    shape = RoundedCornerShape(8.dp),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AmberContainer,
                        selectedLabelColor = AmberPrimary,
                        containerColor = SecondaryBackground,
                        labelColor = TextSecondary
                    ),
                    border = null,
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
                        text = "Tap + Batch, Grabber, or browse media in UDM Browser.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else {
            val liveProgressFlow = viewModel.container.downloadEngine.liveProgress
            LazyColumn(
                contentPadding = PaddingValues(vertical = 4.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(tasks, key = { it.id }) { task ->
                    DownloadItemCard(
                        task = task,
                        liveProgressFlow = liveProgressFlow,
                        selected = task.id in selectedIds,
                        inSelectionMode = isSelectionMode || selectedIds.isNotEmpty(),
                        onTap = {
                            if (isSelectionMode || selectedIds.isNotEmpty()) {
                                viewModel.toggleSelection(task.id)
                            } else if (task.status == DownloadStatus.COMPLETED) {
                                openCompletedFile(task)
                            } else {
                                scope.launch {
                                    propertiesDetail = viewModel.inspectProperties(task)
                                }
                            }
                        },
                        onLongPress = {
                            if (isSelectionMode) {
                                viewModel.toggleSelection(task.id)
                            } else if (task.status != DownloadStatus.COMPLETED) {
                                incompleteContextTarget = task
                            } else {
                                viewModel.toggleSelection(task.id)
                            }
                        },
                        onPause = { viewModel.pause(task.id) },
                        onResume = { viewModel.resume(task.id) },
                        onRetry = { viewModel.retry(task.id) },
                        onOpenIncompleteMenu = { incompleteContextTarget = task },
                        onOpen = { openCompletedFile(task) },
                        onShare = { shareCompletedFile(task) },
                        onOpenFolder = { openTaskFolder(task) },
                        onRedownload = {
                            viewModel.redownload(task.id)
                            Toast.makeText(context, "Redownloading ${task.fileName}", Toast.LENGTH_SHORT).show()
                        },
                        onRedownloadWithOptions = { redownloadOptionsTarget = task },
                        onRemove = { deleteTarget = task },
                        onCopyDownloadLink = {
                            copyTextToClipboard(
                                label = "UDM Download Link",
                                value = task.url.ifBlank { task.resolvedUrl },
                                toastMessage = "Download link copied."
                            )
                        },
                        onCopyMoveRename = { copyMoveRenameTarget = task },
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

    incompleteContextTarget?.let { task ->
        IncompleteDownloadContextMenuDialog(
            task = task,
            onDismiss = { incompleteContextTarget = null },
            onOpenFolder = { openTaskFolder(task) },
            onForceStart = {
                viewModel.forceStart(task.id)
                Toast.makeText(context, "Force starting ${task.fileName}", Toast.LENGTH_SHORT).show()
            },
            onRefreshLink = {
                viewModel.refreshLink(task.id) { res ->
                    val msg = res.getOrElse { it.message ?: "Failed to refresh link." }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onRefreshLinkInBrowser = {
                val targetUrl = task.sourcePageUrl.ifBlank { task.url }
                onRefreshInBrowser(task.id, targetUrl)
            },
            onUpdateLinks = { updateLinksTarget = task },
            onRemoveFromScheduler = {
                viewModel.removeFromScheduler(task.id)
                Toast.makeText(context, "Removed from scheduler.", Toast.LENGTH_SHORT).show()
            },
            onChangeSettings = { settingsTarget = task },
            onRedownload = {
                viewModel.redownload(task.id)
                Toast.makeText(context, "Restarting download: ${task.fileName}", Toast.LENGTH_SHORT).show()
            },
            onRedownloadWithOptions = { redownloadOptionsTarget = task },
            onCopyDownloadLink = {
                copyTextToClipboard(
                    label = "UDM Download Link",
                    value = task.url.ifBlank { task.resolvedUrl },
                    toastMessage = "Download link copied."
                )
            },
            onCopyDownloadLinkAndFileName = {
                val payload = "File: ${task.fileName}\nURL: ${task.url.ifBlank { task.resolvedUrl }}"
                copyTextToClipboard(
                    label = "UDM Download Info",
                    value = payload,
                    toastMessage = "Download link + file name copied."
                )
            },
            onExportDownload = { exportTarget = task },
            onRenameFile = { renameTarget = task }
        )
    }

    updateLinksTarget?.let { task ->
        UpdateDownloadLinksDialog(
            task = task,
            onDismiss = { updateLinksTarget = null },
            onSave = { pageUrl, resolvedUrl, refererUrl ->
                viewModel.updateLinks(task.id, pageUrl, resolvedUrl, refererUrl) { res ->
                    val msg = if (res.isSuccess) "Download & Referer links updated." else {
                        res.exceptionOrNull()?.message ?: "Failed to update links."
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                updateLinksTarget = null
            }
        )
    }

    redownloadOptionsTarget?.let { task ->
        TaskSettingsAndRedownloadDialog(
            title = "Redownload with Additional Options",
            confirmLabel = "Redownload",
            task = task,
            defaultDownloadsDir = viewModel.container.downloadEngine.getDownloadsDirectory(),
            defaultSegments = settings.parallelSegments,
            onDismiss = { redownloadOptionsTarget = null },
            onConfirmRedownload = { opts ->
                viewModel.redownload(task.id, opts)
                Toast.makeText(context, "Redownload queued: ${opts.fileName ?: task.fileName}", Toast.LENGTH_SHORT).show()
                redownloadOptionsTarget = null
            }
        )
    }

    settingsTarget?.let { task ->
        TaskSettingsAndRedownloadDialog(
            title = "Change Download Settings",
            confirmLabel = "Save Settings",
            task = task,
            defaultDownloadsDir = viewModel.container.downloadEngine.getDownloadsDirectory(),
            defaultSegments = settings.parallelSegments,
            onDismiss = { settingsTarget = null },
            onConfirmSettings = { update ->
                viewModel.updateSettings(task.id, update) { res ->
                    val msg = if (res.isSuccess) "Download settings saved." else {
                        res.exceptionOrNull()?.message ?: "Failed to update settings."
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                settingsTarget = null
            }
        )
    }

    copyMoveRenameTarget?.let { task ->
        CopyMoveRenameDialog(
            task = task,
            downloadsRootDir = viewModel.container.downloadEngine.getDownloadsDirectory(),
            vaultDir = viewModel.container.downloadEngine.getHiddenVaultDirectory(),
            onDismiss = { copyMoveRenameTarget = null },
            onRename = { newName ->
                viewModel.rename(task.id, newName) { res ->
                    val msg = if (res.isSuccess) "Renamed to $newName" else {
                        res.exceptionOrNull()?.message ?: "Rename failed."
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                copyMoveRenameTarget = null
            },
            onCopyToFolder = { dir ->
                viewModel.copyFileTo(task.id, dir) { res ->
                    val msg = if (res.isSuccess) "Copied to ${dir.name}" else {
                        res.exceptionOrNull()?.message ?: "Copy failed."
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                copyMoveRenameTarget = null
            },
            onMoveToFolder = { dir, isVault ->
                viewModel.moveFileTo(task.id, dir, isVault) { res ->
                    val msg = if (res.isSuccess) "Moved to ${if (isVault) "Hidden Vault" else dir.name}" else {
                        res.exceptionOrNull()?.message ?: "Move failed."
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                copyMoveRenameTarget = null
            }
        )
    }

    exportTarget?.let { task ->
        ExportDownloadDialog(
            task = task,
            onDismiss = { exportTarget = null }
        )
    }

    renameTarget?.let { task ->
        var newName by remember(task.id) { mutableStateOf(task.fileName) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = CharcoalElevated,
            title = { Text("Rename File", color = TextPrimary) },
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
                            viewModel.rename(task.id, newName.trim()) { res ->
                                val msg = if (res.isSuccess) "Renamed to ${newName.trim()}" else {
                                    res.exceptionOrNull()?.message ?: "Could not rename file."
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                            renameTarget = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = OnAccent)
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }

    if (showBatchDialog) {
        BatchDownloadDialog(
            container = viewModel.container,
            initialPatternOrUrls = batchInitialInput,
            onEnqueued = { showBatchDialog = false },
            onDismiss = { showBatchDialog = false }
        )
    }

    if (showGrabberDialog) {
        WebsiteGrabberDialog(
            initialUrl = "https://",
            container = viewModel.container,
            onEnqueued = { showGrabberDialog = false },
            onDismiss = { showGrabberDialog = false }
        )
    }

    deleteTarget?.let { task ->
        RemoveDownloadConfirmDialog(
            task = task,
            onDismiss = { deleteTarget = null },
            onConfirm = { alsoDeleteFile ->
                viewModel.delete(task.id, alsoDeleteFile)
                deleteTarget = null
            }
        )
    }

    playerTask?.let { task ->
        val file = File(task.destinationPath)
        UdmMediaPlayerDialog(
            title = task.fileName,
            mediaUrl = Uri.fromFile(file).toString(),
            mimeType = task.mimeType,
            isStreamMode = false,
            onExternalOpen = {
                runCatching {
                    context.startActivity(
                        viewModel.container.fileManagerRepository.buildOpenIntent(file, task.mimeType)
                    )
                }.onFailure {
                    Toast.makeText(context, "No external player available.", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { playerTask = null }
        )
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    propertiesDetail?.let { detail ->
        ModalBottomSheet(
            onDismissRequest = { propertiesDetail = null },
            sheetState = sheetState,
            containerColor = SecondaryBackground,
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
    liveProgressFlow: StateFlow<Map<String, DownloadLiveProgress>>,
    selected: Boolean,
    inSelectionMode: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRetry: () -> Unit,
    onOpenIncompleteMenu: () -> Unit,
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
    var completedMenuExpanded by remember { mutableStateOf(false) }

    val typeIcon = when {
        task.mimeType.startsWith("video/") -> Icons.Outlined.Movie
        task.mimeType.startsWith("audio/") -> Icons.Outlined.AudioFile
        else -> Icons.Outlined.InsertDriveFile
    }

    val statusColor = when (task.status) {
        DownloadStatus.COMPLETED -> SuccessGreen
        DownloadStatus.FAILED, DownloadStatus.CANCELED, DownloadStatus.EXPIRED -> ErrorRed
        DownloadStatus.DOWNLOADING, DownloadStatus.PROCESSING -> AmberPrimary
        else -> TextSecondary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) AmberContainer else PrimaryBackground)
            .combinedClickable(
                onClick = onTap,
                onLongClick = onLongPress
            )
            .testTag("download_item_${task.id}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SecondaryBackground),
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
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = task.fileName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    DownloadLiveSizeLine(
                        task = task,
                        liveProgressFlow = liveProgressFlow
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
                            DownloadStatus.PAUSED, DownloadStatus.INCOMPLETE -> {
                                IconButton(onClick = onResume) {
                                    Icon(Icons.Outlined.PlayArrow, "Resume", tint = AmberPrimary)
                                }
                            }
                            DownloadStatus.FAILED, DownloadStatus.CANCELED, DownloadStatus.EXPIRED -> {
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

                        if (task.status == DownloadStatus.COMPLETED) {
                            Box {
                                IconButton(
                                    onClick = { completedMenuExpanded = true },
                                    modifier = Modifier.testTag("download_completed_menu_${task.id}")
                                ) {
                                    Icon(Icons.Outlined.MoreVert, "Completed download actions", tint = TextSecondary)
                                }
                                CompletedDownloadThreeDotMenu(
                                    expanded = completedMenuExpanded,
                                    onDismiss = { completedMenuExpanded = false },
                                    onOpen = onOpen,
                                    onShare = onShare,
                                    onOpenFolder = onOpenFolder,
                                    onRedownload = onRedownload,
                                    onRedownloadWithOptions = onRedownloadWithOptions,
                                    onRemove = onRemove,
                                    onCopyDownloadLink = onCopyDownloadLink,
                                    onCopyMoveRename = onCopyMoveRename,
                                    onProperties = onProperties
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onOpenIncompleteMenu,
                                modifier = Modifier.testTag("download_incomplete_menu_${task.id}")
                            ) {
                                Icon(Icons.Outlined.MoreVert, "Download context menu", tint = TextSecondary)
                            }
                        }
                    }
                }
            }

            DownloadLiveProgressBarAndFooter(
                task = task,
                statusColor = statusColor,
                liveProgressFlow = liveProgressFlow
            )
        }
        HorizontalDivider(color = SubtleDivider)
    }
}

@Composable
private fun rememberLiveProgressForTask(
    task: DownloadTaskEntity,
    liveProgressFlow: StateFlow<Map<String, DownloadLiveProgress>>
): DownloadLiveProgress? {
    val taskFlow = remember(task.id, liveProgressFlow) {
        liveProgressFlow.map { it[task.id] }.distinctUntilChanged()
    }
    val live by taskFlow.collectAsStateWithLifecycle(initialValue = null)
    return live?.takeIf {
        task.status == DownloadStatus.DOWNLOADING ||
            task.status == DownloadStatus.PROCESSING ||
            task.status == DownloadStatus.ANALYZING ||
            task.status == DownloadStatus.QUEUED
    }
}

@Composable
private fun DownloadLiveSizeLine(
    task: DownloadTaskEntity,
    liveProgressFlow: StateFlow<Map<String, DownloadLiveProgress>>
) {
    val live = rememberLiveProgressForTask(task, liveProgressFlow)
    val downloaded = live?.downloadedBytes ?: task.downloadedBytes
    val total = live?.totalBytes ?: task.totalBytes
    val speed = live?.speedBytesPerSec ?: task.speedBytesPerSec
    val eta = live?.etaSeconds ?: task.etaSeconds
    val status = live?.status ?: task.status

    val sizeLine = buildString {
        if (total > 0) {
            append(UrlValidator.formatBytes(downloaded))
            append(" / ")
            append(UrlValidator.formatBytes(total))
        } else if (downloaded > 0) {
            append(UrlValidator.formatBytes(downloaded))
        } else {
            append(task.platform)
        }
        if (status == DownloadStatus.DOWNLOADING && speed > 0) {
            append(" • ")
            append(UrlValidator.formatSpeed(speed))
        }
        if (status == DownloadStatus.DOWNLOADING && eta > 0) {
            append(" • ETA ")
            append(UrlValidator.formatEta(eta))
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

@Composable
private fun DownloadLiveProgressBarAndFooter(
    task: DownloadTaskEntity,
    statusColor: Color,
    liveProgressFlow: StateFlow<Map<String, DownloadLiveProgress>>
) {
    val live = rememberLiveProgressForTask(task, liveProgressFlow)
    val downloaded = live?.downloadedBytes ?: task.downloadedBytes
    val total = live?.totalBytes ?: task.totalBytes
    val status = live?.status ?: task.status
    val progressFraction = if (total > 0) {
        (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    } else if (status == DownloadStatus.COMPLETED) 1f else 0f

    if (status != DownloadStatus.COMPLETED) {
        if (total <= 0 && (status == DownloadStatus.DOWNLOADING || status == DownloadStatus.PROCESSING || status == DownloadStatus.ANALYZING)) {
            LinearProgressIndicator(
                color = AmberPrimary,
                trackColor = SecondaryBackground,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
        } else {
            LinearProgressIndicator(
                progress = { progressFraction },
                color = statusColor,
                trackColor = SecondaryBackground,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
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
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.weight(1f)
        ) {
            if (status == DownloadStatus.COMPLETED) {
                Icon(Icons.Outlined.CheckCircle, null, tint = SuccessGreen, modifier = Modifier.size(14.dp))
            } else if (status == DownloadStatus.FAILED || status == DownloadStatus.EXPIRED) {
                Icon(Icons.Outlined.ErrorOutline, null, tint = ErrorRed, modifier = Modifier.size(14.dp))
            }
            val isScheduledFuture = task.scheduledAt != null && task.scheduledAt > System.currentTimeMillis() && status == DownloadStatus.QUEUED
            Text(
                text = when {
                    (status == DownloadStatus.FAILED || status == DownloadStatus.EXPIRED) && !task.errorMessage.isNullOrBlank() ->
                        task.errorMessage
                    isScheduledFuture -> "Scheduled • ${task.platform}"
                    else -> "${status.name.lowercase().replaceFirstChar { it.uppercase() }} • ${task.platform}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = statusColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (isScheduledFuture) {
                Icon(Icons.Outlined.Schedule, "Scheduled", tint = AmberPrimary, modifier = Modifier.size(13.dp))
            }
            if (task.isHiddenVault) {
                Icon(Icons.Outlined.Lock, "Saved in Vault", tint = AmberPrimary, modifier = Modifier.size(13.dp))
            }
            if (!task.md5Checksum.isNullOrBlank()) {
                Surface(
                    color = EmbossedRecessed,
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = "MD5",
                        style = MonoLabelStyle,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }

        if (total > 0 && status != DownloadStatus.COMPLETED) {
            Text(
                text = "${(progressFraction * 100).toInt()}%",
                style = MonoLabelStyle,
                color = TextSecondary
            )
        }
    }
}
