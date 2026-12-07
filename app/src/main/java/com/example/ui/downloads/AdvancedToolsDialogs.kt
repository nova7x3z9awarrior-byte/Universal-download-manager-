package com.example.ui.downloads

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.AppContainer
import com.example.domain.model.MediaFormatKind
import com.example.domain.model.MediaFormatOption
import com.example.download.DownloadEngine
import com.example.download.EnqueueDownloadRequest
import com.example.ui.components.EmbossedSurface
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.EmbossedBorder
import com.example.ui.theme.EmbossedRaised
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.OnAccent
import com.example.ui.theme.SecondaryBackground
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.UrlValidator
import kotlinx.coroutines.launch

@Composable
fun WebsiteGrabberDialog(
    initialUrl: String,
    container: AppContainer,
    onEnqueued: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var targetUrl by remember { mutableStateOf(initialUrl) }
    var isScanning by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var grabbedItems by remember { mutableStateOf<List<MediaFormatOption>>(emptyList()) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var filterKind by remember { mutableStateOf<MediaFormatKind?>(null) }

    val filtered = remember(grabbedItems, filterKind) {
        if (filterKind == null) grabbedItems else grabbedItems.filter { it.kind == filterKind }
    }

    Dialog(onDismissRequest = onDismiss) {
        EmbossedSurface(
            backgroundColor = EmbossedRaised,
            cornerRadius = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .testTag("website_grabber_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Outlined.Language, null, tint = AmberPrimary)
                        Text("Website Grabber", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, "Close", tint = TextSecondary)
                    }
                }

                OutlinedTextField(
                    value = targetUrl,
                    onValueChange = { targetUrl = it },
                    label = { Text("Webpage URL") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AmberPrimary,
                        unfocusedBorderColor = EmbossedBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Button(
                    onClick = {
                        isScanning = true
                        errorText = null
                        scope.launch {
                            runCatching {
                                container.platformRegistry.grabStaticResourcesFromPage(targetUrl.trim())
                            }.onSuccess { grabbed ->
                                val options = grabbed.mapIndexed { idx, res ->
                                    val kind = when (res.category) {
                                        "Video" -> MediaFormatKind.VIDEO_WITH_AUDIO
                                        "Audio" -> MediaFormatKind.AUDIO_ONLY
                                        "Image" -> MediaFormatKind.IMAGE
                                        "Archive" -> MediaFormatKind.ARCHIVE
                                        else -> MediaFormatKind.DOCUMENT
                                    }
                                    MediaFormatOption(
                                        id = "grab_${idx}_${res.url.hashCode()}",
                                        label = "${res.fileName} (${res.category})",
                                        container = res.fileName.substringAfterLast('.', res.category).uppercase(),
                                        mimeType = res.mimeType,
                                        downloadUrl = res.url,
                                        kind = kind
                                    )
                                }
                                grabbedItems = options
                                selectedIds = options.map { it.id }.toSet()
                                if (options.isEmpty()) {
                                    errorText = "No static downloadable links found on page."
                                }
                            }.onFailure { err ->
                                errorText = err.message ?: "Scan failed."
                            }
                            isScanning = false
                        }
                    },
                    enabled = !isScanning && targetUrl.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = OnAccent),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = OnAccent, strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (isScanning) "Scanning page..." else "Scan Website Resources", fontWeight = FontWeight.Bold)
                }

                if (grabbedItems.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(null to "All", MediaFormatKind.VIDEO_WITH_AUDIO to "Video", MediaFormatKind.AUDIO_ONLY to "Audio", MediaFormatKind.IMAGE to "Images", MediaFormatKind.DOCUMENT to "Docs").forEach { (k, label) ->
                            FilterChip(
                                selected = filterKind == k,
                                onClick = { filterKind = k },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                shape = RoundedCornerShape(8.dp),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AmberPrimary,
                                    selectedLabelColor = OnAccent
                                ),
                                border = null
                            )
                        }
                    }
                }

                errorText?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = ErrorRed)
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filtered, key = { it.id }) { opt ->
                        val checked = opt.id in selectedIds
                        Surface(
                            color = if (checked) AmberContainer else SecondaryBackground,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedIds = if (checked) selectedIds - opt.id else selectedIds + opt.id
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { c ->
                                        selectedIds = if (c) selectedIds + opt.id else selectedIds - opt.id
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = AmberPrimary, checkmarkColor = OnAccent)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(opt.label, style = MaterialTheme.typography.bodySmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(opt.downloadUrl, style = MonoLabelStyle, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }

                if (filtered.isNotEmpty()) {
                    HorizontalDivider(color = SubtleDivider)
                    val chosen = filtered.filter { it.id in selectedIds }
                    Button(
                        onClick = {
                            scope.launch {
                                val reqs = chosen.map { opt ->
                                    EnqueueDownloadRequest(
                                        sourceUrl = targetUrl.trim(),
                                        resolvedUrl = opt.downloadUrl,
                                        title = opt.label,
                                        fileName = UrlValidator.deriveFileName(opt.downloadUrl, mimeType = opt.mimeType),
                                        mimeType = opt.mimeType,
                                        platform = "UDM Grabber"
                                    )
                                }
                                container.downloadEngine.enqueueBatch(reqs)
                                Toast.makeText(context, "Queued ${reqs.size} files.", Toast.LENGTH_SHORT).show()
                                onEnqueued(reqs.size)
                                onDismiss()
                            }
                        },
                        enabled = chosen.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = OnAccent),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Download, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download Selected (${chosen.size})", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun BatchDownloadDialog(
    container: AppContainer,
    initialPatternOrUrls: String = "",
    onEnqueued: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var urlsInput by remember { mutableStateOf(initialPatternOrUrls) }
    var useAuth by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var scheduleMinutes by remember { mutableStateOf("0") }
    var saveToVault by remember { mutableStateOf(false) }

    val importTxtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
            }.onSuccess { text ->
                val extracted = container.fileManagerRepository.importLinksFromText(text)
                if (extracted.isNotEmpty()) {
                    urlsInput = (urlsInput.lines().filter { it.isNotBlank() } + extracted).distinct().joinToString("\n")
                    Toast.makeText(context, "Imported ${extracted.size} URL(s).", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val expandedUrls = remember(urlsInput) {
        urlsInput.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .flatMap { DownloadEngine.expandBatchPattern(it).asSequence() }
            .filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
            .distinct()
            .toList()
    }

    Dialog(onDismissRequest = onDismiss) {
        EmbossedSurface(
            backgroundColor = EmbossedRaised,
            cornerRadius = 14.dp,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .testTag("batch_download_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Batch & Scheduled Download", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = TextPrimary)
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, "Close", tint = TextSecondary)
                    }
                }

                Text(
                    text = "Paste multiple URLs or a pattern like https://example.com/file_[01-10].mp4",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = urlsInput,
                    onValueChange = { urlsInput = it },
                    label = { Text("URLs or Pattern") },
                    minLines = 3,
                    maxLines = 6,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AmberPrimary,
                        unfocusedBorderColor = EmbossedBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("batch_urls_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            val links = container.fileManagerRepository.importLinksFromText(clip)
                            if (links.isNotEmpty()) {
                                urlsInput = (urlsInput.lines().filter { it.isNotBlank() } + links).distinct().joinToString("\n")
                            } else {
                                Toast.makeText(context, "No HTTP/HTTPS links in clipboard.", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SecondaryBackground, contentColor = TextPrimary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.ContentPaste, null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Paste Links", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
                    }
                    Button(
                        onClick = { importTxtLauncher.launch(arrayOf("text/plain", "*/*")) },
                        colors = ButtonDefaults.buttonColors(containerColor = SecondaryBackground, contentColor = TextPrimary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.FileOpen, null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Import .txt", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
                    }
                }

                // Schedule delay & Hidden vault & Basic Auth
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Schedule, null, tint = AmberPrimary, modifier = Modifier.size(18.dp))
                    OutlinedTextField(
                        value = scheduleMinutes,
                        onValueChange = { s -> scheduleMinutes = s.filter { it.isDigit() }.take(4) },
                        label = { Text("Schedule delay (min)") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AmberPrimary,
                            unfocusedBorderColor = EmbossedBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { useAuth = !useAuth }
                ) {
                    Checkbox(
                        checked = useAuth,
                        onCheckedChange = { useAuth = it },
                        colors = CheckboxDefaults.colors(checkedColor = AmberPrimary, checkmarkColor = OnAccent)
                    )
                    Text("HTTP Basic Authentication", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                }

                if (useAuth) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Username") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { saveToVault = !saveToVault }
                ) {
                    Checkbox(
                        checked = saveToVault,
                        onCheckedChange = { saveToVault = it },
                        colors = CheckboxDefaults.colors(checkedColor = AmberPrimary, checkmarkColor = OnAccent)
                    )
                    Text("Save into private UDM Vault folder", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                }

                HorizontalDivider(color = SubtleDivider)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${expandedUrls.size} valid URL(s)", style = MonoLabelStyle, color = AmberPrimary)
                    Button(
                        onClick = {
                            scope.launch {
                                val delayMin = scheduleMinutes.toLongOrNull() ?: 0L
                                val scheduledAt = if (delayMin > 0L) {
                                    System.currentTimeMillis() + delayMin * 60_000L
                                } else null
                                val authHeader = if (useAuth) DownloadEngine.buildBasicAuthHeader(username, password) else null
                                val reqs = expandedUrls.map { url ->
                                    val name = UrlValidator.deriveFileName(url)
                                    EnqueueDownloadRequest(
                                        sourceUrl = url,
                                        resolvedUrl = url,
                                        title = name,
                                        fileName = name,
                                        mimeType = "application/octet-stream",
                                        platform = "UDM Batch",
                                        basicAuthHeader = authHeader,
                                        isHiddenVault = saveToVault,
                                        scheduledAt = scheduledAt
                                    )
                                }
                                container.downloadEngine.enqueueBatch(reqs)
                                Toast.makeText(context, "Queued ${reqs.size} download(s).", Toast.LENGTH_SHORT).show()
                                onEnqueued(reqs.size)
                                onDismiss()
                            }
                        },
                        enabled = expandedUrls.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = OnAccent),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("batch_start_button")
                    ) {
                        Text("Start Batch", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
