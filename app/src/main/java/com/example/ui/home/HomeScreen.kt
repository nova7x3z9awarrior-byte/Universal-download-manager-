package com.example.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.R
import com.example.domain.model.DownloadStatus
import com.example.domain.model.MediaFormatOption
import com.example.domain.model.MediaInfo
import com.example.domain.model.SubtitleOption
import com.example.download.EnqueueDownloadRequest
import com.example.ui.components.QuickDownloadPanelContent
import com.example.ui.components.QuickDownloadUiState
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MonoBodyStyle
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.util.UrlValidationResult
import com.example.util.UrlValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val _urlInput = MutableStateFlow("")
    val urlInput: StateFlow<String> = _urlInput.asStateFlow()

    private val _detectedPlatform = MutableStateFlow<String?>(null)
    val detectedPlatform: StateFlow<String?> = _detectedPlatform.asStateFlow()

    private val _validationError = MutableStateFlow<String?>(null)
    val validationError: StateFlow<String?> = _validationError.asStateFlow()

    private val _isAnalyzing = MutableStateFlow(false)
    val isAnalyzing: StateFlow<Boolean> = _isAnalyzing.asStateFlow()

    private val _quickDownloadState = MutableStateFlow<QuickDownloadUiState?>(null)
    val quickDownloadState: StateFlow<QuickDownloadUiState?> = _quickDownloadState.asStateFlow()

    val activeDownloadCount: StateFlow<Int> = container.downloadEngine.observeTasks()
        .map { tasks ->
            tasks.count {
                it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.PROCESSING
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    fun onUrlChanged(input: String) {
        _urlInput.value = input
        _validationError.value = null
        val extracted = UrlValidator.extractFirstUrl(input)
        _detectedPlatform.value = if (extracted != null) {
            when (val res = UrlValidator.validateHttpUrl(extracted)) {
                is UrlValidationResult.Valid -> container.platformRegistry.identifyPlatform(res.normalizedUrl)
                is UrlValidationResult.Invalid -> null
            }
        } else null
    }

    fun clearInput() {
        _urlInput.value = ""
        _detectedPlatform.value = null
        _validationError.value = null
    }

    fun analyzeUrl() {
        val extracted = UrlValidator.extractFirstUrl(_urlInput.value) ?: _urlInput.value
        when (val validation = UrlValidator.validateHttpUrl(extracted)) {
            is UrlValidationResult.Invalid -> {
                _validationError.value = validation.reason
                return
            }
            is UrlValidationResult.Valid -> {
                _urlInput.value = validation.normalizedUrl
                _detectedPlatform.value = container.platformRegistry.identifyPlatform(validation.normalizedUrl)
                _validationError.value = null
                _isAnalyzing.value = true
                _quickDownloadState.value = QuickDownloadUiState.Loading

                viewModelScope.launch {
                    runCatching {
                        container.platformRegistry.resolve(validation.normalizedUrl)
                    }.onSuccess { info ->
                        _isAnalyzing.value = false
                        _quickDownloadState.value = QuickDownloadUiState.Ready(info)
                    }.onFailure { err ->
                        _isAnalyzing.value = false
                        _quickDownloadState.value = QuickDownloadUiState.Error(
                            message = err.message ?: "Unable to inspect URL.",
                            url = validation.normalizedUrl
                        )
                    }
                }
            }
        }
    }

    fun dismissQuickDownload() {
        _quickDownloadState.value = null
        _isAnalyzing.value = false
    }

    suspend fun enqueueSelectedFormat(
        info: MediaInfo,
        format: MediaFormatOption,
        subtitle: SubtitleOption?
    ) {
        val fileName = UrlValidator.deriveFileName(
            url = format.downloadUrl,
            mimeType = format.mimeType,
            preferredTitle = info.title
        )
        container.downloadEngine.enqueue(
            EnqueueDownloadRequest(
                sourceUrl = info.sourceUrl,
                resolvedUrl = format.downloadUrl,
                title = info.title,
                fileName = fileName,
                mimeType = format.mimeType,
                platform = info.platform,
                thumbnailUrl = info.thumbnailUrl,
                totalBytes = format.estimatedSizeBytes ?: -1L,
                supportsRange = info.supportsRange,
                resolution = format.resolution,
                durationMs = info.durationMs.takeIf { it > 0 },
                audioTrackUrl = format.requiresMergeWithAudioUrl,
                subtitleUrl = subtitle?.url,
                subtitleLanguage = subtitle?.languageCode
            )
        )
        _quickDownloadState.value = null
        _urlInput.value = ""
        _detectedPlatform.value = null
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(container) as T
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToBrowser: (String?) -> Unit,
    onNavigateToDownloads: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val urlInput by viewModel.urlInput.collectAsStateWithLifecycle()
    val detectedPlatform by viewModel.detectedPlatform.collectAsStateWithLifecycle()
    val validationError by viewModel.validationError.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isAnalyzing.collectAsStateWithLifecycle()
    val quickDownloadState by viewModel.quickDownloadState.collectAsStateWithLifecycle()
    val activeCount by viewModel.activeDownloadCount.collectAsStateWithLifecycle()

    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var feedbackBanner by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(AmoledBlack)
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        val minHeight = maxHeight
        Column(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .verticalScroll(rememberScrollState())
                .align(Alignment.Center),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // TOP BAR: Minimal logo + name + utility settings button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(AmberContainer)
                            .border(1.dp, AmberPrimary.copy(alpha = 0.45f), RoundedCornerShape(9.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            tint = AmberPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Text(
                        text = stringResource(R.string.home_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = TextPrimary
                    )
                }

                IconButton(
                    onClick = onNavigateToSettings,
                    modifier = Modifier.testTag("home_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Settings",
                        tint = TextSecondary
                    )
                }
            }

            // CENTER: Paste Link First Focal Surface
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Paste link to download",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = stringResource(R.string.home_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )

                // URL Input Container
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = viewModel::onUrlChanged,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.paste_link_hint),
                            style = MonoBodyStyle,
                            color = TextTertiary
                        )
                    },
                    textStyle = MonoBodyStyle.copy(color = TextPrimary),
                    singleLine = true,
                    isError = validationError != null,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Link,
                            contentDescription = null,
                            tint = if (detectedPlatform != null) AmberPrimary else TextTertiary
                        )
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (urlInput.isNotEmpty()) {
                                IconButton(
                                    onClick = viewModel::clearInput,
                                    modifier = Modifier.testTag("home_clear_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Clear,
                                        contentDescription = stringResource(R.string.action_clear),
                                        tint = TextSecondary
                                    )
                                }
                            } else {
                                IconButton(
                                    onClick = {
                                        val clipText = clipboardManager.getText()?.text
                                        if (!clipText.isNullOrBlank()) {
                                            viewModel.onUrlChanged(clipText.trim())
                                            feedbackBanner = null
                                        } else {
                                            feedbackBanner = "Clipboard has no URL text."
                                        }
                                    },
                                    modifier = Modifier.testTag("home_paste_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentPaste,
                                        contentDescription = stringResource(R.string.action_paste),
                                        tint = AmberPrimary
                                    )
                                }
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            focusManager.clearFocus()
                            viewModel.analyzeUrl()
                        }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = GraphiteSurface,
                        unfocusedContainerColor = GraphiteSurface,
                        errorContainerColor = GraphiteSurface,
                        focusedBorderColor = AmberPrimary,
                        unfocusedBorderColor = HairlineBorder,
                        errorBorderColor = ErrorRed,
                        cursorColor = AmberPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paste_link_input")
                )

                // Status / Recognition / Error row
                AnimatedVisibility(
                    visible = detectedPlatform != null || validationError != null || feedbackBanner != null
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (validationError != null) {
                            Text(
                                text = validationError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = ErrorRed
                            )
                        } else if (feedbackBanner != null) {
                            Text(
                                text = feedbackBanner!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        } else if (detectedPlatform != null) {
                            Surface(
                                color = AmberContainer,
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, AmberPrimary.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = "Detected: $detectedPlatform",
                                    style = MonoLabelStyle,
                                    color = AmberPrimary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Quick Paste + Analyze Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val clipText = clipboardManager.getText()?.text
                            if (!clipText.isNullOrBlank()) {
                                viewModel.onUrlChanged(clipText.trim())
                                feedbackBanner = null
                            } else {
                                feedbackBanner = "Clipboard is empty."
                            }
                        },
                        border = BorderStroke(1.dp, HairlineBorder),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .height(50.dp)
                            .testTag("paste_action_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentPaste,
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_paste), color = TextPrimary)
                    }

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            viewModel.analyzeUrl()
                        },
                        enabled = !isAnalyzing,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AmberPrimary,
                            contentColor = AmoledBlack
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("analyze_download_button")
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(
                                color = AmoledBlack,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Analyzing...")
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_analyze),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // BOTTOM SECONDARY ACTIONS (Subtle, minimal)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val trimmed = urlInput.trim()
                        onNavigateToBrowser(trimmed.takeIf { it.startsWith("http", true) })
                    },
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("home_browser_shortcut")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.OpenInBrowser,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Browser", color = TextPrimary)
                }

                OutlinedButton(
                    onClick = onNavigateToDownloads,
                    border = BorderStroke(1.dp, HairlineBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("home_recent_downloads_shortcut")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = if (activeCount > 0) AmberPrimary else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (activeCount > 0) "Active ($activeCount)" else "Downloads",
                        color = TextPrimary
                    )
                }
            }
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    quickDownloadState?.let { qState ->
        ModalBottomSheet(
            onDismissRequest = viewModel::dismissQuickDownload,
            sheetState = sheetState,
            containerColor = GraphiteSurface,
            contentColor = TextPrimary
        ) {
            QuickDownloadPanelContent(
                state = qState,
                onDismiss = viewModel::dismissQuickDownload,
                onStartDownload = { info, format, subtitle ->
                    scope.launch {
                        viewModel.enqueueSelectedFormat(info, format, subtitle)
                        onNavigateToDownloads()
                    }
                },
                onOpenInBrowser = { targetUrl ->
                    viewModel.dismissQuickDownload()
                    onNavigateToBrowser(targetUrl)
                },
                onRetry = viewModel::analyzeUrl
            )
        }
    }
}
