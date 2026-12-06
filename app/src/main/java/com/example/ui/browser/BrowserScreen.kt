package com.example.ui.browser

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.example.data.local.entity.WebsiteExceptionEntity
import com.example.data.preferences.AppSettings
import com.example.domain.model.DetectedBrowserMedia
import com.example.domain.model.DetectedMediaState
import com.example.domain.model.MediaFormatKind
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.AmoledBlack
import com.example.ui.theme.CharcoalElevated
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MonoBodyStyle
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.util.UrlValidator
import java.io.ByteArrayInputStream

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    viewModel: BrowserViewModel,
    initialUrlToLoad: String?,
    onInitialUrlConsumed: () -> Unit,
    onNavigateToBrowserSettings: () -> Unit,
    onNavigateToDownloads: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val exceptions by viewModel.websiteExceptions.collectAsStateWithLifecycle()
    val mediaByTab by viewModel.mediaDetector.mediaStateByTab.collectAsStateWithLifecycle()
    val statusByTab by viewModel.mediaDetector.detectionStatusByTab.collectAsStateWithLifecycle()

    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    val detectedMedia = mediaByTab[activeTab.id].orEmpty()
    val detectionState = statusByTab[activeTab.id] ?: DetectedMediaState.NO_MEDIA
    val isBookmarked = bookmarks.any { it.url == activeTab.url }

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    var urlBarText by remember(activeTab.id, activeTab.url) { mutableStateOf(activeTab.url) }
    var showMenu by remember { mutableStateOf(false) }
    var showMediaSheet by remember { mutableStateOf(false) }
    var showTabsSheet by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showSiteShieldSheet by remember { mutableStateOf(false) }

    LaunchedEffect(initialUrlToLoad) {
        if (!initialUrlToLoad.isNullOrBlank()) {
            viewModel.openUrlInActiveOrNewTab(initialUrlToLoad)
            onInitialUrlConsumed()
        }
    }

    LaunchedEffect(detectedMedia.size, settings.autoShowMediaPanel) {
        if (settings.autoShowMediaPanel && detectedMedia.isNotEmpty()) {
            showMediaSheet = true
        }
    }

    // Apply live settings updates (JS / Desktop mode) to existing WebViews
    LaunchedEffect(
        settings.javascriptEnabled,
        settings.blockPopupWindows,
        exceptions
    ) {
        tabs.forEach { tab ->
            viewModel.getWebView(tab.id)?.let { wv ->
                val siteEx = UrlValidator.extractDomain(tab.url)?.let { dom ->
                    exceptions.firstOrNull { it.domain == dom }
                }
                val jsAllowed = siteEx?.javascriptOverride ?: settings.javascriptEnabled
                wv.settings.javaScriptEnabled = jsAllowed
                wv.settings.javaScriptCanOpenWindowsAutomatically =
                    !(settings.adBlockEnabled && settings.blockPopupWindows)
            }
        }
    }

    BackHandler(enabled = activeTab.canGoBack) {
        viewModel.getWebView(activeTab.id)?.goBack()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AmoledBlack)
    ) {
        // COMPACT TOP TOOLBAR
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(AmoledBlack)
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // LEFT: Back button
            IconButton(
                onClick = {
                    val wv = viewModel.getWebView(activeTab.id)
                    if (wv != null && wv.canGoBack()) wv.goBack()
                },
                enabled = activeTab.canGoBack,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("browser_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = if (activeTab.canGoBack) TextPrimary else TextTertiary,
                    modifier = Modifier.size(20.dp)
                )
            }

            // CENTER: URL/search bar with security icon
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(GraphiteSurface)
                    .border(1.dp, HairlineBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val isHttps = activeTab.url.startsWith("https://", ignoreCase = true)
                Icon(
                    imageVector = when {
                        activeTab.isPrivate -> Icons.Outlined.VisibilityOff
                        isHttps -> Icons.Outlined.Lock
                        else -> Icons.Outlined.Public
                    },
                    contentDescription = if (isHttps) "Secure HTTPS" else "Web",
                    tint = when {
                        activeTab.isPrivate -> AmberPrimary
                        isHttps -> SuccessGreen
                        else -> TextSecondary
                    },
                    modifier = Modifier.size(15.dp)
                )

                BasicTextField(
                    value = urlBarText,
                    onValueChange = { urlBarText = it },
                    singleLine = true,
                    textStyle = MonoBodyStyle.copy(color = TextPrimary),
                    cursorBrush = SolidColor(AmberPrimary),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Go
                    ),
                    keyboardActions = KeyboardActions(
                        onGo = {
                            focusManager.clearFocus()
                            viewModel.openUrlInActiveOrNewTab(urlBarText)
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("browser_url_input")
                )

                if (activeTab.isLoading) {
                    IconButton(
                        onClick = { viewModel.getWebView(activeTab.id)?.stopLoading() },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(Icons.Outlined.Close, "Stop", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                } else {
                    IconButton(
                        onClick = { viewModel.getWebView(activeTab.id)?.reload() },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(Icons.Outlined.Refresh, "Reload", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // RIGHT: Dedicated DOWNLOAD button (always visible!)
            val hasMedia = detectedMedia.isNotEmpty()
            val dlTint by animateColorAsState(
                targetValue = if (hasMedia && settings.showDownloadIndicator) AmberPrimary else TextSecondary,
                label = "browser_dl_tint"
            )
            Box(contentAlignment = Alignment.TopEnd) {
                IconButton(
                    onClick = { showMediaSheet = true },
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("browser_download_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Download,
                        contentDescription = "Detected Media Downloads",
                        tint = dlTint,
                        modifier = Modifier.size(21.dp)
                    )
                }
                if (hasMedia && settings.showDownloadIndicator) {
                    Box(
                        modifier = Modifier
                            .padding(top = 4.dp, end = 4.dp)
                            .size(15.dp)
                            .clip(CircleShape)
                            .background(AmberPrimary),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = detectedMedia.size.coerceAtMost(9).toString(),
                            style = MonoLabelStyle.copy(fontWeight = FontWeight.Bold),
                            color = AmoledBlack
                        )
                    }
                }
            }

            // Tab Switcher button
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showTabsSheet = true }
                    .testTag("browser_tabs_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .border(1.5.dp, TextSecondary, RoundedCornerShape(5.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tabs.size.toString(),
                        style = MonoLabelStyle,
                        color = TextPrimary
                    )
                }
            }

            // Three-dot menu
            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier
                        .size(36.dp)
                        .testTag("browser_menu_button")
                ) {
                    Icon(Icons.Outlined.MoreVert, "Browser Menu", tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    containerColor = CharcoalElevated
                ) {
                    DropdownMenuItem(
                        text = { Text("Forward", color = if (activeTab.canGoForward) TextPrimary else TextTertiary) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = TextSecondary) },
                        enabled = activeTab.canGoForward,
                        onClick = {
                            showMenu = false
                            viewModel.getWebView(activeTab.id)?.goForward()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(if (isBookmarked) "Remove Bookmark" else "Bookmark Page", color = TextPrimary) },
                        leadingIcon = {
                            Icon(
                                if (isBookmarked) Icons.Outlined.Star else Icons.Outlined.BookmarkBorder,
                                null,
                                tint = if (isBookmarked) AmberPrimary else TextSecondary
                            )
                        },
                        onClick = {
                            showMenu = false
                            viewModel.toggleBookmark(activeTab.title, activeTab.url)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Bookmarks", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Bookmarks, null, tint = TextSecondary) },
                        onClick = { showMenu = false; showBookmarksSheet = true }
                    )
                    DropdownMenuItem(
                        text = { Text("History", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.History, null, tint = TextSecondary) },
                        onClick = { showMenu = false; showHistorySheet = true }
                    )
                    DropdownMenuItem(
                        text = { Text(if (activeTab.isDesktopMode) "Mobile Site" else "Desktop Site", color = TextPrimary) },
                        leadingIcon = {
                            Icon(Icons.Outlined.DesktopWindows, null, tint = if (activeTab.isDesktopMode) AmberPrimary else TextSecondary)
                        },
                        onClick = {
                            showMenu = false
                            viewModel.toggleDesktopMode(activeTab.id)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Site Shield & Exceptions", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Shield, null, tint = AmberPrimary) },
                        onClick = { showMenu = false; showSiteShieldSheet = true }
                    )
                    DropdownMenuItem(
                        text = { Text("New Private Tab", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.VisibilityOff, null, tint = TextSecondary) },
                        onClick = {
                            showMenu = false
                            viewModel.createNewTab(isPrivate = true)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Share URL", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Share, null, tint = TextSecondary) },
                        onClick = {
                            showMenu = false
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, activeTab.url)
                            }
                            context.startActivity(Intent.createChooser(share, "Share URL"))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Clear Browsing Data", color = ErrorRed) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteSweep, null, tint = ErrorRed) },
                        onClick = {
                            showMenu = false
                            viewModel.clearAllBrowsingData()
                            Toast.makeText(context, "History, cookies, and cache cleared.", Toast.LENGTH_SHORT).show()
                        }
                    )
                    HorizontalDivider(color = SubtleDivider)
                    DropdownMenuItem(
                        text = { Text("Browser Settings", color = TextPrimary) },
                        leadingIcon = { Icon(Icons.Outlined.Settings, null, tint = AmberPrimary) },
                        onClick = {
                            showMenu = false
                            onNavigateToBrowserSettings()
                        }
                    )
                }
            }
        }

        // Loading indicator
        if (activeTab.isLoading) {
            LinearProgressIndicator(
                progress = { (activeTab.progress / 100f).coerceIn(0.05f, 1f) },
                color = AmberPrimary,
                trackColor = AmoledBlack,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        } else {
            HorizontalDivider(color = SubtleDivider)
        }

        // WEBVIEW HOST (renders only the active tab while keeping pooled WebViews alive)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(AmoledBlack)
        ) {
            key(activeTab.id) {
                BrowserWebViewHost(
                    tab = activeTab,
                    viewModel = viewModel,
                    settings = settings,
                    exceptions = exceptions,
                    onOpenDownloads = onNavigateToDownloads
                )
            }
        }
    }

    // MEDIA DETECTION DOWNLOAD PANEL
    if (showMediaSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showMediaSheet = false },
            sheetState = sheetState,
            containerColor = GraphiteSurface,
            contentColor = TextPrimary
        ) {
            BrowserMediaPanelContent(
                mediaList = detectedMedia,
                detectionState = detectionState,
                blockedCount = activeTab.blockedRequestsCount,
                onDownloadItem = { media ->
                    viewModel.enqueueDetectedMedia(media)
                    Toast.makeText(context, "Added to Downloads: ${media.fileName}", Toast.LENGTH_SHORT).show()
                    showMediaSheet = false
                    onNavigateToDownloads()
                },
                onClose = { showMediaSheet = false }
            )
        }
    }

    // TAB SWITCHER SHEET
    if (showTabsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showTabsSheet = false },
            containerColor = GraphiteSurface,
            contentColor = TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tabs (${tabs.size})", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            viewModel.createNewTab(isPrivate = true)
                            showTabsSheet = false
                        }) {
                            Icon(Icons.Outlined.VisibilityOff, null, Modifier.size(16.dp), tint = TextSecondary)
                            Spacer(Modifier.width(4.dp))
                            Text("Private", color = TextSecondary)
                        }
                        Button(
                            onClick = {
                                viewModel.createNewTab(isPrivate = false)
                                showTabsSheet = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = AmoledBlack)
                        ) {
                            Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New Tab")
                        }
                    }
                }
                HorizontalDivider(color = SubtleDivider)
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(tabs, key = { it.id }) { tab ->
                        val isCurrent = tab.id == activeTab.id
                        Surface(
                            color = if (isCurrent) AmberContainer else CharcoalElevated,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, if (isCurrent) AmberPrimary else HairlineBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.selectTab(tab.id)
                                    showTabsSheet = false
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = (if (tab.isPrivate) "[Private] " else "") + tab.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = tab.url,
                                        style = MonoLabelStyle,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { viewModel.closeTab(tab.id) }) {
                                    Icon(Icons.Outlined.Close, "Close tab", tint = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // SITE SHIELD / PER-DOMAIN EXCEPTIONS SHEET
    if (showSiteShieldSheet) {
        val domain = UrlValidator.extractDomain(activeTab.url) ?: "unknown"
        val currentEx = exceptions.firstOrNull { it.domain == domain }
            ?: WebsiteExceptionEntity(domain = domain)
        ModalBottomSheet(
            onDismissRequest = { showSiteShieldSheet = false },
            containerColor = GraphiteSurface,
            contentColor = TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Site Shield • $domain", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Text(
                    text = "Blocked ${activeTab.blockedRequestsCount} ad/tracker requests on this tab.",
                    style = MonoLabelStyle,
                    color = AmberPrimary
                )
                HorizontalDivider(color = SubtleDivider)
                SiteToggle("Disable Ad Blocking for this site", currentEx.disableAdBlocking) { v ->
                    viewModel.saveWebsiteException(currentEx.copy(disableAdBlocking = v, updatedAt = System.currentTimeMillis()))
                }
                SiteToggle("Allow Ads on this site", currentEx.allowAds) { v ->
                    viewModel.saveWebsiteException(currentEx.copy(allowAds = v, updatedAt = System.currentTimeMillis()))
                }
                SiteToggle(
                    "Allow JavaScript on this site",
                    currentEx.javascriptOverride ?: settings.javascriptEnabled
                ) { v ->
                    viewModel.saveWebsiteException(currentEx.copy(javascriptOverride = v, updatedAt = System.currentTimeMillis()))
                }
                SiteToggle(
                    "Allow Third-Party Scripts on this site",
                    currentEx.allowThirdPartyScripts ?: !settings.blockThirdPartyScripts
                ) { v ->
                    viewModel.saveWebsiteException(currentEx.copy(allowThirdPartyScripts = v, updatedAt = System.currentTimeMillis()))
                }
                TextButton(
                    onClick = {
                        viewModel.removeWebsiteException(domain)
                        showSiteShieldSheet = false
                    }
                ) {
                    Text("Restore Default Settings for $domain", color = AmberPrimary)
                }
            }
        }
    }

    // BOOKMARKS SHEET
    if (showBookmarksSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBookmarksSheet = false },
            containerColor = GraphiteSurface,
            contentColor = TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Bookmarks", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                HorizontalDivider(color = SubtleDivider)
                if (bookmarks.isEmpty()) {
                    Text("No bookmarks saved yet.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(bookmarks, key = { it.id }) { bm ->
                            Surface(
                                color = CharcoalElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.openUrlInActiveOrNewTab(bm.url)
                                        showBookmarksSheet = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(bm.title, style = MaterialTheme.typography.bodyLarge, color = TextPrimary, maxLines = 1)
                                        Text(bm.url, style = MonoLabelStyle, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = { viewModel.toggleBookmark(bm.title, bm.url) }) {
                                        Icon(Icons.Outlined.Close, "Remove bookmark", tint = TextSecondary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // HISTORY SHEET
    if (showHistorySheet) {
        ModalBottomSheet(
            onDismissRequest = { showHistorySheet = false },
            containerColor = GraphiteSurface,
            contentColor = TextPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Browsing History", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    TextButton(onClick = viewModel::clearHistory) {
                        Text("Clear", color = ErrorRed)
                    }
                }
                HorizontalDivider(color = SubtleDivider)
                if (history.isEmpty()) {
                    Text("No history recorded.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(history, key = { it.id }) { item ->
                            Surface(
                                color = CharcoalElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.openUrlInActiveOrNewTab(item.url)
                                        showHistorySheet = false
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(item.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, maxLines = 1)
                                    Text(item.url, style = MonoLabelStyle, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SiteToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AmoledBlack,
                checkedTrackColor = AmberPrimary,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = CharcoalElevated
            )
        )
    }
}

@Composable
private fun BrowserMediaPanelContent(
    mediaList: List<DetectedBrowserMedia>,
    detectionState: DetectedMediaState,
    blockedCount: Int,
    onDownloadItem: (DetectedBrowserMedia) -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Detected Media", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Text(
                    text = "Shield blocked $blockedCount ad/tracker requests on this tab",
                    style = MonoLabelStyle,
                    color = TextSecondary
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, "Close", tint = TextSecondary)
            }
        }

        HorizontalDivider(color = SubtleDivider)

        if (mediaList.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Outlined.Movie, null, tint = TextTertiary, modifier = Modifier.size(36.dp))
                Text(
                    text = when (detectionState) {
                        DetectedMediaState.DETECTING -> "Scanning page resources..."
                        else -> "No directly downloadable media detected yet."
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Text(
                    text = "Play a video or tap a file link on the page. Sites with DRM or restricted streams do not expose downloadable media.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 340.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(mediaList, key = { it.id }) { media ->
                    Surface(
                        color = CharcoalElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, HairlineBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(GraphiteSurface),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when (media.kind) {
                                        MediaFormatKind.VIDEO_WITH_AUDIO, MediaFormatKind.VIDEO_ONLY -> Icons.Outlined.Movie
                                        MediaFormatKind.AUDIO_ONLY -> Icons.Outlined.AudioFile
                                        else -> Icons.Outlined.InsertDriveFile
                                    },
                                    contentDescription = null,
                                    tint = AmberPrimary
                                )
                            }

                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = media.fileName,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = buildList {
                                    add(media.mimeType)
                                    media.resolution?.let { add(it) }
                                    media.contentLengthBytes?.let { add(UrlValidator.formatBytes(it)) }
                                }.joinToString(" • ")
                                Text(
                                    text = meta,
                                    style = MonoLabelStyle,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!media.isDownloadAvailable && !media.unavailabilityNote.isNullOrBlank()) {
                                    Text(
                                        text = media.unavailabilityNote,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextTertiary
                                    )
                                }
                            }

                            Button(
                                onClick = { onDownloadItem(media) },
                                enabled = media.isDownloadAvailable,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AmberPrimary,
                                    contentColor = AmoledBlack
                                ),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Outlined.Download, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Save")
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BrowserWebViewHost(
    tab: BrowserTabState,
    viewModel: BrowserViewModel,
    settings: AppSettings,
    exceptions: List<WebsiteExceptionEntity>,
    onOpenDownloads: () -> Unit
) {
    val context = LocalContext.current
    val latestSettings = remember { mutableStateOf(settings) }
    val latestExceptions = remember { mutableStateOf(exceptions) }
    val currentTabState = remember { mutableStateOf(tab) }
    latestSettings.value = settings
    latestExceptions.value = exceptions
    currentTabState.value = tab

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val existing = viewModel.getWebView(tab.id)
            if (existing != null) {
                (existing.parent as? ViewGroup)?.removeView(existing)
                return@AndroidView existing
            }

            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(android.graphics.Color.BLACK)

                val siteEx = UrlValidator.extractDomain(tab.url)?.let { dom ->
                    latestExceptions.value.firstOrNull { it.domain == dom }
                }

                with(this.settings) {
                    javaScriptEnabled = siteEx?.javascriptOverride ?: latestSettings.value.javascriptEnabled
                    domStorageEnabled = !tab.isPrivate
                    databaseEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    safeBrowsingEnabled = true
                    setSupportMultipleWindows(true)
                    javaScriptCanOpenWindowsAutomatically =
                        !(latestSettings.value.adBlockEnabled && latestSettings.value.blockPopupWindows)
                    builtInZoomControls = true
                    displayZoomControls = false
                }

                if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                    WebSettingsCompat.setAlgorithmicDarkeningAllowed(this.settings, true)
                }

                CookieManager.getInstance().setAcceptCookie(!tab.isPrivate)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)

                viewModel.applyDesktopUserAgent(this, tab.isDesktopMode)

                setDownloadListener { url, _, contentDisposition, mimeType, contentLength ->
                    if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                        viewModel.enqueueDirectBrowserDownload(
                            tabId = tab.id,
                            url = url,
                            contentDisposition = contentDisposition,
                            mimeType = mimeType,
                            contentLength = contentLength
                        )
                        Toast.makeText(ctx, "Download started", Toast.LENGTH_SHORT).show()
                        onOpenDownloads()
                    }
                }

                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        val safeUrl = url ?: return
                        viewModel.updateTab(tab.id) {
                            it.copy(
                                url = safeUrl,
                                isLoading = true,
                                canGoBack = view?.canGoBack() ?: false,
                                canGoForward = view?.canGoForward() ?: false
                            )
                        }
                        viewModel.mediaDetector.onPageStarted(tab.id)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        val safeUrl = url ?: currentTabState.value.url
                        val title = view?.title?.takeIf { it.isNotBlank() } ?: safeUrl
                        viewModel.updateTab(tab.id) {
                            it.copy(
                                url = safeUrl,
                                title = title,
                                isLoading = false,
                                progress = 100,
                                canGoBack = view?.canGoBack() ?: false,
                                canGoForward = view?.canGoForward() ?: false
                            )
                        }
                        viewModel.recordHistoryIfNotPrivate(tab.id, title, safeUrl)
                        viewModel.mediaDetector.onPageFinished(tab.id)
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val target = request?.url ?: return false
                        val scheme = target.scheme?.lowercase()
                        if (scheme != "http" && scheme != "https") {
                            return true // Block unsafe schemes
                        }
                        val urlStr = target.toString()
                        val currentPage = currentTabState.value.url
                        val siteException = UrlValidator.extractDomain(currentPage)?.let { dom ->
                            latestExceptions.value.firstOrNull { it.domain == dom }
                        }
                        if (request.isRedirect || request.hasGesture().not()) {
                            if (viewModel.container.adBlockEngine.isPopupDomainBlocked(
                                    urlStr,
                                    latestSettings.value,
                                    siteException
                                )
                            ) {
                                viewModel.incrementBlockedCount(tab.id)
                                return true
                            }
                        }
                        return false
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val reqUrl = request?.url?.toString() ?: return null
                        if (!reqUrl.startsWith("http://", true) && !reqUrl.startsWith("https://", true)) {
                            return null
                        }
                        val pageUrl = currentTabState.value.url
                        val s = latestSettings.value
                        val siteEx = UrlValidator.extractDomain(pageUrl)?.let { dom ->
                            latestExceptions.value.firstOrNull { it.domain == dom }
                        }
                        val acceptHeader = request.requestHeaders["Accept"].orEmpty()
                        val isScriptHint = acceptHeader.contains("javascript", ignoreCase = true)

                        val decision = viewModel.container.adBlockEngine.evaluateRequest(
                            requestUrl = reqUrl,
                            pageUrl = pageUrl,
                            isScriptHint = isScriptHint,
                            settings = s,
                            exception = siteEx
                        )

                        if (decision.shouldBlock) {
                            viewModel.incrementBlockedCount(tab.id)
                            return WebResourceResponse(
                                "text/plain",
                                "utf-8",
                                ByteArrayInputStream(ByteArray(0))
                            )
                        }

                        // Pass non-blocked resource URL to intelligent media detector
                        viewModel.mediaDetector.inspectInterceptedResource(
                            tabId = tab.id,
                            resourceUrl = reqUrl,
                            pageUrl = pageUrl,
                            pageTitle = currentTabState.value.title,
                            settings = s
                        )

                        return super.shouldInterceptRequest(view, request)
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        viewModel.updateTab(tab.id) {
                            it.copy(
                                progress = newProgress,
                                isLoading = newProgress < 100
                            )
                        }
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        if (!title.isNullOrBlank()) {
                            viewModel.updateTab(tab.id) { it.copy(title = title) }
                        }
                    }

                    override fun onCreateWindow(
                        view: WebView?,
                        isDialog: Boolean,
                        isUserGesture: Boolean,
                        resultMsg: Message?
                    ): Boolean {
                        val s = latestSettings.value
                        val siteEx = UrlValidator.extractDomain(currentTabState.value.url)?.let { dom ->
                            latestExceptions.value.firstOrNull { it.domain == dom }
                        }
                        if (s.adBlockEnabled && s.blockPopupWindows && siteEx?.disableAdBlocking != true) {
                            viewModel.incrementBlockedCount(tab.id)
                            return false
                        }
                        val hitTest = view?.hitTestResult
                        val targetUrl = hitTest?.extra
                        if (!targetUrl.isNullOrBlank() && targetUrl.startsWith("http", true)) {
                            viewModel.createNewTab(initialUrl = targetUrl, isPrivate = tab.isPrivate)
                            return true
                        }
                        return false
                    }
                }

                viewModel.registerWebView(tab.id, this)
                val headers = if (latestSettings.value.sendDoNotTrack) mapOf("DNT" to "1") else emptyMap()
                loadUrl(tab.url, headers)
            }
        }
    )
}
