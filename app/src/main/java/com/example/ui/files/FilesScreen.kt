package com.example.ui.files

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.UploadFile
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.files.FileCategory
import com.example.files.FilePropertiesDetail
import com.example.files.ManagedFileItem
import com.example.ui.components.EmbossedSurface
import com.example.ui.components.FilePropertiesSheetContent
import com.example.ui.player.UdmMediaPlayerDialog
import com.example.ui.player.isPlayableMediaFile
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.EmbossedBorder
import com.example.ui.theme.EmbossedDivider
import com.example.ui.theme.EmbossedRaised
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.PrimaryBackground
import com.example.ui.theme.SecondaryBackground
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

enum class FileSortOption(val label: String) {
    DATE_DESC("Newest"),
    NAME_ASC("Name"),
    SIZE_DESC("Size"),
    TYPE("Type")
}

class FilesViewModel(val container: AppContainer) : ViewModel() {
    private val rootDir: File = container.fileManagerRepository.getRootDirectory()

    private val _currentDir = MutableStateFlow(rootDir)
    val currentDir: StateFlow<File> = _currentDir

    private val _rawFiles = MutableStateFlow<List<ManagedFileItem>>(emptyList())

    private val _category = MutableStateFlow(FileCategory.ALL)
    val category: StateFlow<FileCategory> = _category

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _sortOption = MutableStateFlow(FileSortOption.DATE_DESC)
    val sortOption: StateFlow<FileSortOption> = _sortOption

    private val _isGridView = MutableStateFlow(false)
    val isGridView: StateFlow<Boolean> = _isGridView

    private val _selectedPaths = MutableStateFlow<Set<String>>(emptySet())
    val selectedPaths: StateFlow<Set<String>> = _selectedPaths

    private val _showVault = MutableStateFlow(false)
    val showVault: StateFlow<Boolean> = _showVault

    val files: StateFlow<List<ManagedFileItem>> = combine(
        _rawFiles,
        _category,
        _searchQuery,
        _sortOption
    ) { raw, cat, query, sort ->
        val byCat = when (cat) {
            FileCategory.ALL -> raw
            FileCategory.DOWNLOADS -> raw.filter { it.category == FileCategory.DOWNLOADS || !it.isDirectory }
            else -> raw.filter { it.category == cat }
        }
        val byQuery = if (query.isBlank()) byCat else {
            byCat.filter { it.name.contains(query, ignoreCase = true) }
        }
        when (sort) {
            FileSortOption.DATE_DESC -> byQuery.sortedWith(
                compareByDescending<ManagedFileItem> { it.isDirectory }.thenByDescending { it.lastModified }
            )
            FileSortOption.NAME_ASC -> byQuery.sortedWith(
                compareByDescending<ManagedFileItem> { it.isDirectory }.thenBy { it.name.lowercase() }
            )
            FileSortOption.SIZE_DESC -> byQuery.sortedWith(
                compareByDescending<ManagedFileItem> { it.isDirectory }.thenByDescending { it.sizeBytes }
            )
            FileSortOption.TYPE -> byQuery.sortedWith(
                compareByDescending<ManagedFileItem> { it.isDirectory }.thenBy { it.extension.lowercase() }
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        refresh()
    }

    private val vaultDir: File = container.downloadEngine.getHiddenVaultDirectory()

    fun isInRoot(): Boolean = _currentDir.value.absolutePath == rootDir.absolutePath

    fun navigateUp() {
        val current = _currentDir.value
        if (isInRoot()) return
        val parent = current.parentFile
        _currentDir.value = if (parent != null && parent.absolutePath.startsWith(rootDir.absolutePath)) {
            parent
        } else {
            rootDir
        }
        refresh()
    }

    fun openFolder(folder: ManagedFileItem) {
        if (folder.isDirectory) {
            _currentDir.value = File(folder.path)
            _selectedPaths.value = emptySet()
            refresh()
        }
    }

    fun openDirectoryPath(dirPath: String, enableVault: Boolean) {
        if (enableVault) {
            _showVault.value = true
        }
        val candidate = File(dirPath)
        val target = when {
            candidate.exists() && candidate.isDirectory -> candidate
            enableVault -> vaultDir
            else -> rootDir
        }
        _category.value = FileCategory.ALL
        _searchQuery.value = ""
        _selectedPaths.value = emptySet()
        _currentDir.value = target
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _rawFiles.value = container.fileManagerRepository.listFiles(
                directory = _currentDir.value,
                includeHiddenVault = _showVault.value
            )
        }
    }

    fun toggleVault() {
        _showVault.value = !_showVault.value
        refresh()
    }

    fun selectCategory(cat: FileCategory) {
        _category.value = cat
    }

    fun setSearch(query: String) {
        _searchQuery.value = query
    }

    fun setSort(option: FileSortOption) {
        _sortOption.value = option
    }

    fun toggleViewMode() {
        _isGridView.value = !_isGridView.value
    }

    fun toggleSelection(path: String) {
        val current = _selectedPaths.value
        _selectedPaths.value = if (path in current) current - path else current + path
    }

    fun clearSelection() {
        _selectedPaths.value = emptySet()
    }

    fun createFolder(name: String) = viewModelScope.launch {
        container.fileManagerRepository.createFolder(_currentDir.value, name)
        refresh()
    }

    fun importUri(uri: Uri) = viewModelScope.launch {
        container.fileManagerRepository.importDocumentUri(uri, _currentDir.value)
        refresh()
    }

    fun rename(path: String, newName: String) = viewModelScope.launch {
        container.fileManagerRepository.renameFile(path, newName)
        refresh()
    }

    fun moveToSubfolder(path: String, folderName: String) = viewModelScope.launch {
        val target = File(rootDir, folderName)
        container.fileManagerRepository.moveFile(path, target)
        refresh()
    }

    fun copyToSubfolder(path: String, folderName: String) = viewModelScope.launch {
        val target = File(rootDir, folderName)
        container.fileManagerRepository.copyFile(path, target)
        refresh()
    }

    fun deletePaths(paths: List<String>) = viewModelScope.launch {
        container.fileManagerRepository.deleteFiles(paths)
        clearSelection()
        refresh()
    }

    suspend fun getProperties(path: String): FilePropertiesDetail? {
        return container.fileManagerRepository.getFileProperties(path)
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = FilesViewModel(container) as T
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    viewModel: FilesViewModel,
    modifier: Modifier = Modifier
) {
    val files by viewModel.files.collectAsStateWithLifecycle()
    val currentDir by viewModel.currentDir.collectAsStateWithLifecycle()
    val category by viewModel.category.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val isGridView by viewModel.isGridView.collectAsStateWithLifecycle()
    val selectedPaths by viewModel.selectedPaths.collectAsStateWithLifecycle()
    val showVault by viewModel.showVault.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showSearch by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var propertiesDetail by remember { mutableStateOf<FilePropertiesDetail?>(null) }
    var playerItem by remember { mutableStateOf<ManagedFileItem?>(null) }

    val safImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importUri(it) }
    }

    val pendingOpenFolder by viewModel.container.pendingOpenFolderRequest.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    LaunchedEffect(pendingOpenFolder) {
        val req = pendingOpenFolder ?: return@LaunchedEffect
        viewModel.openDirectoryPath(req.first, req.second)
        viewModel.container.pendingOpenFolderRequest.value = null
    }

    BackHandler(enabled = !viewModel.isInRoot()) {
        viewModel.navigateUp()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PrimaryBackground)
    ) {
        if (selectedPaths.isNotEmpty()) {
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
                    Text("${selectedPaths.size} selected", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                }
                Row {
                    IconButton(onClick = {
                        val selectedFiles = selectedPaths.map { File(it) }.filter { it.exists() && !it.isDirectory }
                        if (selectedFiles.isNotEmpty()) {
                            val share = viewModel.container.fileManagerRepository.buildShareIntent(selectedFiles, "*/*")
                            context.startActivity(Intent.createChooser(share, "Share files"))
                        }
                    }) {
                        Icon(Icons.Outlined.Share, "Share selected", tint = AmberPrimary)
                    }
                    IconButton(onClick = { viewModel.deletePaths(selectedPaths.toList()) }) {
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!viewModel.isInRoot()) {
                        IconButton(onClick = viewModel::navigateUp) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Up", tint = TextPrimary)
                        }
                    }
                    Column {
                        Text(
                            text = if (viewModel.isInRoot()) "Files" else currentDir.name,
                            style = MaterialTheme.typography.headlineSmall,
                            color = TextPrimary
                        )
                        Text(
                            text = "${files.size} items offline",
                            style = MonoLabelStyle,
                            color = TextSecondary
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = viewModel::toggleVault,
                        modifier = Modifier.testTag("files_vault_toggle")
                    ) {
                        Icon(
                            imageVector = if (showVault) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                            contentDescription = "Toggle UDM Vault files",
                            tint = if (showVault) AmberPrimary else TextSecondary
                        )
                    }
                    IconButton(onClick = { showSearch = !showSearch }) {
                        Icon(Icons.Outlined.Search, "Search files", tint = if (showSearch) AmberPrimary else TextSecondary)
                    }
                    IconButton(onClick = viewModel::toggleViewMode) {
                        Icon(
                            imageVector = if (isGridView) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
                            contentDescription = "Toggle grid/list",
                            tint = TextSecondary
                        )
                    }
                    IconButton(onClick = { showNewFolderDialog = true }) {
                        Icon(Icons.Outlined.CreateNewFolder, "New folder", tint = TextSecondary)
                    }
                    IconButton(onClick = { safImportLauncher.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Outlined.UploadFile, "Import file", tint = TextSecondary)
                    }
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.AutoMirrored.Outlined.Sort, "Sort files", tint = TextSecondary)
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            containerColor = CharcoalElevated
                        ) {
                            FileSortOption.entries.forEach { option ->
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

        if (showSearch) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = viewModel::setSearch,
                placeholder = { Text("Search offline files...", color = TextTertiary) },
                singleLine = true,
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { viewModel.setSearch("") }) {
                            Icon(Icons.Outlined.Close, "Clear search", tint = TextSecondary)
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = EmbossedRaised,
                    unfocusedContainerColor = EmbossedRaised,
                    focusedBorderColor = AmberPrimary,
                    unfocusedBorderColor = EmbossedBorder
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 10.dp)
        ) {
            items(FileCategory.entries, key = { it.name }) { cat ->
                val isSelected = category == cat
                FilterChip(
                    selected = isSelected,
                    onClick = { viewModel.selectCategory(cat) },
                    label = { Text(cat.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AmberContainer,
                        selectedLabelColor = AmberPrimary,
                        containerColor = EmbossedRaised,
                        labelColor = TextSecondary
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = EmbossedBorder,
                        selectedBorderColor = AmberPrimary.copy(alpha = 0.5f)
                    )
                )
            }
        }

        HorizontalDivider(color = EmbossedDivider)

        if (files.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.FolderOpen, null, tint = TextTertiary, modifier = Modifier.size(44.dp))
                    Text("No files found", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text(
                        text = "Downloaded or imported files appear here for offline access.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(files, key = { it.path }) { item ->
                    FileGridCard(
                        item = item,
                        selected = item.path in selectedPaths,
                        onTap = {
                            if (selectedPaths.isNotEmpty()) {
                                viewModel.toggleSelection(item.path)
                            } else if (item.isDirectory) {
                                viewModel.openFolder(item)
                            } else {
                                scope.launch { propertiesDetail = viewModel.getProperties(item.path) }
                            }
                        },
                        onLongPress = { viewModel.toggleSelection(item.path) }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(files, key = { it.path }) { item ->
                    FileListRow(
                        item = item,
                        selected = item.path in selectedPaths,
                        onTap = {
                            if (selectedPaths.isNotEmpty()) {
                                viewModel.toggleSelection(item.path)
                            } else if (item.isDirectory) {
                                viewModel.openFolder(item)
                            } else if (isPlayableMediaFile(item.name, item.mimeType)) {
                                playerItem = item
                            } else {
                                runCatching {
                                    context.startActivity(
                                        viewModel.container.fileManagerRepository.buildOpenIntent(
                                            File(item.path),
                                            item.mimeType
                                        )
                                    )
                                }.onFailure {
                                    Toast.makeText(context, "No viewer found for ${item.mimeType}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onLongPress = { viewModel.toggleSelection(item.path) },
                        onProperties = {
                            scope.launch { propertiesDetail = viewModel.getProperties(item.path) }
                        },
                        onShare = {
                            val share = viewModel.container.fileManagerRepository.buildShareIntent(
                                listOf(File(item.path)),
                                item.mimeType
                            )
                            context.startActivity(Intent.createChooser(share, "Share ${item.name}"))
                        },
                        onDelete = { viewModel.deletePaths(listOf(item.path)) }
                    )
                }
            }
        }
    }

    if (showNewFolderDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            containerColor = CharcoalElevated,
            title = { Text("Create Folder", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Folder name") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            viewModel.createFolder(name.trim())
                            showNewFolderDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = Color.Black)
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel", color = TextSecondary) }
            }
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
                    viewModel.rename(detail.file.path, newName)
                    propertiesDetail = null
                },
                onMoveToSubfolder = { folderName ->
                    viewModel.moveToSubfolder(detail.file.path, folderName)
                    propertiesDetail = null
                },
                onCopyToSubfolder = { folderName ->
                    viewModel.copyToSubfolder(detail.file.path, folderName)
                    propertiesDetail = null
                },
                onDelete = {
                    viewModel.deletePaths(listOf(detail.file.path))
                    propertiesDetail = null
                }
            )
        }
    }

    playerItem?.let { item ->
        val file = File(item.path)
        UdmMediaPlayerDialog(
            title = item.name,
            mediaUrl = Uri.fromFile(file).toString(),
            mimeType = item.mimeType,
            isStreamMode = false,
            onExternalOpen = {
                runCatching {
                    context.startActivity(
                        viewModel.container.fileManagerRepository.buildOpenIntent(file, item.mimeType)
                    )
                }.onFailure {
                    Toast.makeText(context, "No external player available.", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { playerItem = null }
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FileListRow(
    item: ManagedFileItem,
    selected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onProperties: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    EmbossedSurface(
        backgroundColor = if (selected) AmberContainer else EmbossedRaised,
        borderColor = if (selected) AmberPrimary else EmbossedBorder,
        cornerRadius = 12.dp,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onTap, onLongClick = onLongPress)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(CharcoalElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = fileCategoryIcon(item),
                    contentDescription = null,
                    tint = if (item.isDirectory) AmberPrimary else TextPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.isHiddenVault) {
                        Surface(
                            color = AmberContainer,
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, AmberPrimary.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = "VAULT",
                                style = MonoLabelStyle,
                                color = AmberPrimary,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = if (item.isDirectory) "Folder" else "${UrlValidator.formatBytes(item.sizeBytes)} • ${item.extension.uppercase().ifBlank { "FILE" }}",
                    style = MonoLabelStyle,
                    color = TextSecondary
                )
            }

            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Outlined.MoreVert, "File actions", tint = TextSecondary)
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = CharcoalElevated
                ) {
                    if (!item.isDirectory) {
                        DropdownMenuItem(
                            text = { Text("Open", color = TextPrimary) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = TextSecondary) },
                            onClick = { menuOpen = false; onTap() }
                        )
                        DropdownMenuItem(
                            text = { Text("Share", color = TextPrimary) },
                            leadingIcon = { Icon(Icons.Outlined.Share, null, tint = TextSecondary) },
                            onClick = { menuOpen = false; onShare() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Properties", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Info, null, tint = TextSecondary) },
                        onClick = { menuOpen = false; onProperties() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = ErrorRed) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = ErrorRed) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FileGridCard(
    item: ManagedFileItem,
    selected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit
) {
    EmbossedSurface(
        backgroundColor = if (selected) AmberContainer else EmbossedRaised,
        borderColor = if (selected) AmberPrimary else EmbossedBorder,
        cornerRadius = 12.dp,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onTap, onLongClick = onLongPress)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CharcoalElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = fileCategoryIcon(item),
                        contentDescription = null,
                        tint = AmberPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                if (item.isHiddenVault) {
                    Icon(Icons.Outlined.Lock, "Vault", tint = AmberPrimary, modifier = Modifier.size(16.dp))
                }
            }
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (item.isDirectory) "Folder" else UrlValidator.formatBytes(item.sizeBytes),
                style = MonoLabelStyle,
                color = TextSecondary
            )
        }
    }
}

private fun fileCategoryIcon(item: ManagedFileItem) = when {
    item.isDirectory -> Icons.Outlined.Folder
    item.category == FileCategory.VIDEOS -> Icons.Outlined.Movie
    item.category == FileCategory.AUDIO -> Icons.Outlined.AudioFile
    item.category == FileCategory.IMAGES -> Icons.Outlined.Image
    item.category == FileCategory.DOCUMENTS -> Icons.Outlined.Description
    item.category == FileCategory.ARCHIVES -> Icons.Outlined.Archive
    else -> Icons.Outlined.InsertDriveFile
}
