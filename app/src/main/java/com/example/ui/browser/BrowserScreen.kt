package com.example.ui.browser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.example.browser.NavigationDecision
import com.example.data.local.entity.WebsiteExceptionEntity
import com.example.data.preferences.AppSettings
import com.example.domain.model.BrowserMenuItemId
import com.example.domain.model.DetectedMediaState
import com.example.ui.components.UdmBrandMark
import com.example.ui.downloads.BatchDownloadDialog
import com.example.ui.downloads.WebsiteGrabberDialog
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberPrimary
import com.example.ui.theme.EmbossedRaised
import com.example.ui.theme.ErrorRed
import com.example.ui.theme.LocalUdmColors
import com.example.ui.theme.MonoBodyStyle
import com.example.ui.theme.MonoLabelStyle
import com.example.ui.theme.OnAccent
import com.example.ui.theme.PrimaryBackground
import com.example.ui.theme.RecessedBackground
import com.example.ui.theme.SecondaryBackground
import com.example.ui.theme.SubtleDivider
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TextTertiary
import com.example.ui.theme.UdmSurfaceRecessed
import com.example.util.UrlValidator
import kotlinx.coroutines.flow.StateFlow
import java.io.ByteArrayInputStream

private enum class BrowserExitAction {
    DEFAULT_EXIT,
    CLOSE_ALL_AND_EXIT,
    REMEMBER_TABS_AND_EXIT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    viewModel: BrowserViewModel,
    initialUrlToLoad: String?,
    onInitialUrlConsumed: () -> Unit,
    onNavigateToBrowserSettings: () -> Unit,
    onNavigateToDownloads: () -> Unit,
    onExitBrowserApp: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val tabs by viewModel.tabs.collectAsStateWithLifecycle()
    val activeTabId by viewModel.activeTabId.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val menuItemsOrder by viewModel.menuItemsOrder.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val exceptions by viewModel.websiteExceptions.collectAsStateWithLifecycle()
    val mediaByTab by viewModel.mediaDetector.mediaStateByTab.collectAsStateWithLifecycle()
    val statusByTab by viewModel.mediaDetector.detectionStatusByTab.collectAsStateWithLifecycle()
    val pendingPopup by viewModel.pendingPopupAlert.collectAsStateWithLifecycle()
    val popupLog by viewModel.popupLog.collectAsStateWithLifecycle()
    val activeRefreshTaskId by viewModel.activeRefreshTaskId.collectAsStateWithLifecycle()

    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.first()
    val detectedMedia = mediaByTab[activeTab.id].orEmpty()
    val detectionState = statusByTab[activeTab.id] ?: DetectedMediaState.NO_MEDIA

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val urlFocusRequester = remember { FocusRequester() }

    // Single-tap select-all address bar state
    var urlFieldValue by remember(activeTab.id) {
        mutableStateOf(TextFieldValue(text = activeTab.url, selection = TextRange(0)))
    }
    var hasUrlBarFocus by remember { mutableStateOf(false) }
    var selectAllPending by remember { mutableStateOf(false) }

    LaunchedEffect(activeTab.id, activeTab.url, hasUrlBarFocus) {
        if (!hasUrlBarFocus && urlFieldValue.text != activeTab.url) {
            urlFieldValue = TextFieldValue(text = activeTab.url, selection = TextRange(0))
        }
    }

    LaunchedEffect(selectAllPending, hasUrlBarFocus) {
        if (selectAllPending && hasUrlBarFocus) {
            withFrameNanos { }
            if (hasUrlBarFocus) {
                val txt = urlFieldValue.text
                urlFieldValue = urlFieldValue.copy(selection = TextRange(0, txt.length))
                keyboardController?.show()
            }
            selectAllPending = false
        }
    }

    var showMenuOverlay by remember { mutableStateOf(false) }
    var showDetectedFilesDialog by remember { mutableStateOf(false) }
    var showTabsDrawer by remember { mutableStateOf(false) }
    var tabsDrawerDragFraction by remember { mutableStateOf<Float?>(null) }
    var pendingBrowserExitAction by remember { mutableStateOf<BrowserExitAction?>(null) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showSiteShieldSheet by remember { mutableStateOf(false) }
    var showWebsiteGrabber by remember { mutableStateOf(false) }
    var showBatchDownloader by remember { mutableStateOf(false) }

    LaunchedEffect(initialUrlToLoad) {
        if (!initialUrlToLoad.isNullOrBlank()) {
            viewModel.openUrlInActiveOrNewTab(initialUrlToLoad)
            onInitialUrlConsumed()
        }
    }

    LaunchedEffect(activeTab.id) {
        if (!activeTab.isLoaded) {
            viewModel.updateTab(activeTab.id) { it.copy(isLoaded = true) }
        }
    }

    LaunchedEffect(detectedMedia.size, settings.autoShowMediaPanel) {
        if (settings.autoShowMediaPanel && detectedMedia.isNotEmpty()) {
            showDetectedFilesDialog = true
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
                wv.settings.javaScriptCanOpenWindowsAutomatically = true
            }
        }
    }

    BackHandler(
        enabled = !showMenuOverlay &&
            !showTabsDrawer &&
            !showDetectedFilesDialog &&
            !showBookmarksSheet &&
            !showHistorySheet &&
            !showSiteShieldSheet &&
            !showWebsiteGrabber &&
            !showBatchDownloader &&
            pendingBrowserExitAction == null &&
            pendingPopup == null
    ) {
        val wv = viewModel.getWebView(activeTab.id)
        when (viewModel.handleBackNavigation(canWebViewGoBackOverride = wv?.canGoBack())) {
            BrowserBackAction.WebViewGoBack -> Unit
            is BrowserBackAction.ClosedTabAndActivatedPrevious -> Unit
            BrowserBackAction.NavigateHome -> Unit
            BrowserBackAction.AskBeforeExit -> {
                pendingBrowserExitAction = BrowserExitAction.DEFAULT_EXIT
            }
            BrowserBackAction.ExitApp -> onExitBrowserApp()
        }
    }

    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(PrimaryBackground)
    ) {
        val drawerWidthPx = with(density) { (maxWidth * 0.80f).coerceIn(256.dp, 420.dp).toPx() }.coerceAtLeast(1f)
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Browser Header Bar: swipe right opens Left Tabs Drawer
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SecondaryBackground)
                    .pointerInput(drawerWidthPx, showMenuOverlay) {
                        if (showMenuOverlay) return@pointerInput
                        val velocityTracker = VelocityTracker()
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = {
                                totalDrag = 0f
                                velocityTracker.resetTracking()
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                totalDrag += dragAmount
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                if (totalDrag > 6f) {
                                    change.consume()
                                    tabsDrawerDragFraction = (totalDrag / drawerWidthPx).coerceIn(0f, 1f)
                                }
                            },
                            onDragEnd = {
                                val vx = velocityTracker.calculateVelocity().x
                                if ((tabsDrawerDragFraction ?: 0f) > 0.18f || vx > 320f) {
                                    showTabsDrawer = true
                                }
                                tabsDrawerDragFraction = null
                            },
                            onDragCancel = {
                                tabsDrawerDragFraction = null
                            }
                        )
                    }
                    .padding(horizontal = 8.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Upper-left Tabs Switcher Button (flat 1DM-style counter tile)
                Surface(
                    color = UdmSurfaceRecessed,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .size(width = 40.dp, height = 40.dp)
                        .then(
                            if (activeTab.isPrivate) Modifier.border(1.dp, AmberPrimary, RoundedCornerShape(8.dp))
                            else Modifier
                        )
                        .clickable { showTabsDrawer = true }
                        .testTag("browser_tabs_button")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = tabs.size.toString(),
                            style = MonoLabelStyle.copy(fontWeight = FontWeight.Bold),
                            color = if (activeTab.isPrivate) AmberPrimary else TextPrimary
                        )
                    }
                }

                // Center Flat Address / Search Bar
                Surface(
                    color = UdmSurfaceRecessed,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .then(
                            if (hasUrlBarFocus) Modifier.border(1.dp, AmberPrimary, RoundedCornerShape(8.dp))
                            else Modifier
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            if (!hasUrlBarFocus) {
                                urlFocusRequester.requestFocus()
                            } else {
                                val txt = urlFieldValue.text
                                urlFieldValue = urlFieldValue.copy(selection = TextRange(0, txt.length))
                            }
                            keyboardController?.show()
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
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
                            contentDescription = if (activeTab.isPrivate) "Incognito Mode" else if (isHttps) "Secure HTTPS" else "Web",
                            tint = when {
                                activeTab.isPrivate -> AmberPrimary
                                isHttps -> SuccessGreen
                                else -> TextSecondary
                            },
                            modifier = Modifier.size(15.dp)
                        )

                        BasicTextField(
                            value = urlFieldValue,
                            onValueChange = { next ->
                                if (selectAllPending && next.text == urlFieldValue.text) {
                                    urlFieldValue = next.copy(selection = TextRange(0, next.text.length))
                                } else {
                                    selectAllPending = false
                                    urlFieldValue = next
                                }
                            },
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
                                    viewModel.openUrlInActiveOrNewTab(urlFieldValue.text)
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .focusRequester(urlFocusRequester)
                                .onFocusChanged { focusState ->
                                    hasUrlBarFocus = focusState.isFocused
                                    if (focusState.isFocused) {
                                        selectAllPending = true
                                        val txt = urlFieldValue.text
                                        urlFieldValue = urlFieldValue.copy(selection = TextRange(0, txt.length))
                                        keyboardController?.show()
                                    } else {
                                        selectAllPending = false
                                    }
                                }
                                .testTag("browser_url_input")
                        )

                        BrowserUrlBarTrailingActions(
                            tabId = activeTab.id,
                            hasUrlBarFocus = hasUrlBarFocus,
                            urlTextNotEmpty = urlFieldValue.text.isNotEmpty(),
                            tabLoadProgressFlow = viewModel.tabLoadProgress,
                            onClearUrl = { urlFieldValue = TextFieldValue("") },
                            onStopLoading = { viewModel.getWebView(activeTab.id)?.stopLoading() },
                            onShareUrl = {
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, activeTab.url)
                                }
                                context.startActivity(Intent.createChooser(share, "Share URL"))
                            },
                            onReloadUrl = { viewModel.getWebView(activeTab.id)?.reload() }
                        )
                    }
                }

                // Media Detection Badge & Download Button
                val hasMedia = detectedMedia.isNotEmpty()
                val dlTint by animateColorAsState(
                    targetValue = if (hasMedia && settings.showDownloadIndicator) AmberPrimary else TextSecondary,
                    label = "browser_dl_tint"
                )
                Box(contentAlignment = Alignment.TopEnd) {
                    Surface(
                        color = if (hasMedia && settings.showDownloadIndicator) AmberContainer else UdmSurfaceRecessed,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .size(40.dp)
                            .clickable {
                                viewModel.scanDomMediaResources(activeTab.id, immediate = true)
                                showDetectedFilesDialog = true
                            }
                            .testTag("browser_download_button")
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = "Detected Media Downloads",
                                tint = dlTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (hasMedia && settings.showDownloadIndicator) {
                        Box(
                            modifier = Modifier
                                .padding(top = 2.dp, end = 2.dp)
                                .size(17.dp)
                                .clip(CircleShape)
                                .background(AmberPrimary)
                                .testTag("browser_media_badge"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = detectedMedia.size.coerceAtMost(99).toString(),
                                style = MonoLabelStyle.copy(fontWeight = FontWeight.Bold),
                                color = OnAccent
                            )
                        }
                    }
                }

                // Upper-Right Three-Dot Menu Button
                Surface(
                    color = UdmSurfaceRecessed,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .size(40.dp)
                        .clickable { showMenuOverlay = true }
                        .testTag("browser_menu_button")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(Icons.Outlined.MoreVert, "Browser Menu", tint = TextPrimary, modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Active Download Link-Refresh Banner
            if (activeRefreshTaskId != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(AmberContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("browser_refresh_link_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Refresh, null, tint = AmberPrimary, modifier = Modifier.size(16.dp))
                    Text(
                        text = "Link refresh active — tap a file or detected media to update download",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = viewModel::cancelBrowserRefresh,
                        modifier = Modifier.testTag("browser_refresh_cancel")
                    ) {
                        Text("Cancel", color = TextPrimary)
                    }
                }
            }

            // Optional Incognito status strip
            if (activeTab.isPrivate) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(RecessedBackground)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    UdmBrandMark(size = 16.dp)
                    Icon(Icons.Outlined.VisibilityOff, null, tint = AmberPrimary, modifier = Modifier.size(14.dp))
                    Text(
                        text = "Incognito Browsing • History and persistent site storage disabled",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            BrowserProgressStrip(
                tabId = activeTab.id,
                tabLoadProgressFlow = viewModel.tabLoadProgress
            )

            // WEBVIEW HOST + Left-edge Swipe Zone for Tabs Drawer
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(PrimaryBackground)
            ) {
                key(activeTab.id) {
                    BrowserWebViewHost(
                        tab = activeTab,
                        viewModel = viewModel,
                        settings = settings,
                        exceptions = exceptions
                    )
                }

                // Left-edge swipe-to-open gesture strip for Tabs Drawer (never intercepts vertical page scroll)
                if (!showTabsDrawer && !showMenuOverlay) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(26.dp)
                            .fillMaxHeight()
                            .pointerInput(drawerWidthPx) {
                                val velocityTracker = VelocityTracker()
                                var totalDrag = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        totalDrag = 0f
                                        velocityTracker.resetTracking()
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        totalDrag += dragAmount
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        if (totalDrag > 4f) {
                                            change.consume()
                                            tabsDrawerDragFraction = (totalDrag / drawerWidthPx).coerceIn(0f, 1f)
                                        }
                                    },
                                    onDragEnd = {
                                        val vx = velocityTracker.calculateVelocity().x
                                        if ((tabsDrawerDragFraction ?: 0f) > 0.18f || vx > 320f) {
                                            showTabsDrawer = true
                                        }
                                        tabsDrawerDragFraction = null
                                    },
                                    onDragCancel = {
                                        tabsDrawerDragFraction = null
                                    }
                                )
                            }
                    )
                }
            }
        }

        // LEFT SLIDE-IN TABS DRAWER + ACTION! POPUP
        BrowserTabsDrawerOverlay(
            visible = showTabsDrawer,
            externalDragFraction = tabsDrawerDragFraction,
            tabs = tabs,
            activeTabId = activeTab.id,
            activeTabCanGoBack = activeTab.canGoBack,
            activeTabCanGoForward = activeTab.canGoForward,
            onDismiss = {
                tabsDrawerDragFraction = null
                showTabsDrawer = false
            },
            onSelectTab = viewModel::selectTab,
            onCloseTab = viewModel::closeTab,
            onMoveTab = viewModel::moveTab,
            onExitBrowser = {
                pendingBrowserExitAction = BrowserExitAction.DEFAULT_EXIT
            },
            onBack = {
                viewModel.getWebView(activeTab.id)?.let { wv ->
                    if (wv.canGoBack()) wv.goBack()
                }
            },
            onHome = viewModel::goHomeInActiveTab,
            onForward = {
                viewModel.getWebView(activeTab.id)?.let { wv ->
                    if (wv.canGoForward()) wv.goForward()
                }
            },
            onNewTab = { viewModel.createNewTab(isPrivate = false) },
            onCloseCurrentTab = viewModel::closeCurrentTab,
            onCloseOtherTabs = viewModel::closeOtherTabs,
            onCloseAllTabs = viewModel::closeAllTabs,
            onCloseAllAndExit = {
                pendingBrowserExitAction = BrowserExitAction.CLOSE_ALL_AND_EXIT
            },
            onRememberTabsAndExit = {
                pendingBrowserExitAction = BrowserExitAction.REMEMBER_TABS_AND_EXIT
            },
            onReloadAllTabs = viewModel::reloadAllTabs,
            onLoadAllLazyTabs = viewModel::loadAllLazyTabs,
            getActiveUrlStack = viewModel::getActiveUrlStack
        )
        // RIGHT SLIDE-IN THREE-DOT BROWSER MENU DRAWER
        val currentDomain = UrlValidator.extractDomain(activeTab.url)
        val siteEx = currentDomain?.let { dom -> exceptions.firstOrNull { it.domain == dom } }
        BrowserRightMenuDrawer(
            visible = showMenuOverlay,
            menuItems = menuItemsOrder,
            isDesktopMode = activeTab.isDesktopMode,
            isAdBlockDisabledForSite = siteEx?.disableAdBlocking == true,
            onMoveItem = viewModel::moveMenuItem,
            onRestoreDefaults = viewModel::restoreDefaultMenuOrder,
            onSelectMenuItem = { item ->
                when (item) {
                    BrowserMenuItemId.NEW_TAB -> viewModel.createNewTab(isPrivate = false)
                    BrowserMenuItemId.INCOGNITO -> viewModel.createNewTab(isPrivate = true)
                    BrowserMenuItemId.BOOKMARKS -> showBookmarksSheet = true
                    BrowserMenuItemId.HISTORY -> showHistorySheet = true
                    BrowserMenuItemId.DOWNLOADS -> onNavigateToDownloads()
                    BrowserMenuItemId.PAGE_RESOURCES,
                    BrowserMenuItemId.CAPTURE_MEDIA -> {
                        viewModel.scanDomMediaResources(activeTab.id, immediate = true)
                        showDetectedFilesDialog = true
                    }
                    BrowserMenuItemId.AD_BLOCKING -> showSiteShieldSheet = true
                    BrowserMenuItemId.DISABLE_AD_BLOCK_SITE -> {
                        val domain = currentDomain ?: "unknown"
                        val existing = siteEx ?: WebsiteExceptionEntity(domain = domain)
                        val nextState = !existing.disableAdBlocking
                        viewModel.saveWebsiteException(
                            existing.copy(disableAdBlocking = nextState, updatedAt = System.currentTimeMillis())
                        )
                        Toast.makeText(
                            context,
                            if (nextState) "Ad blocking disabled for $domain" else "Ad blocking enabled for $domain",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    BrowserMenuItemId.POPUP_SETTINGS -> onNavigateToBrowserSettings()
                    BrowserMenuItemId.WEBSITE_GRABBER -> showWebsiteGrabber = true
                    BrowserMenuItemId.BATCH_DOWNLOADING -> showBatchDownloader = true
                    BrowserMenuItemId.DESKTOP_MODE -> viewModel.toggleDesktopMode(activeTab.id)
                    BrowserMenuItemId.RELOAD -> viewModel.getWebView(activeTab.id)?.reload()
                    BrowserMenuItemId.PRIVACY_SETTINGS -> onNavigateToBrowserSettings()
                    BrowserMenuItemId.CLEAR_BROWSING_DATA -> {
                        viewModel.clearAllBrowsingData()
                        Toast.makeText(context, "History, cookies, and cache cleared.", Toast.LENGTH_SHORT).show()
                    }
                    BrowserMenuItemId.SETTINGS -> onNavigateToBrowserSettings()
                }
            },
            onDismiss = { showMenuOverlay = false }
        )
    }

    // EXIT BROWSER CONFIRMATION DIALOG
    pendingBrowserExitAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingBrowserExitAction = null },
            containerColor = EmbossedRaised,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Exit Browser?") },
            text = {
                Text(
                    text = when (action) {
                        BrowserExitAction.CLOSE_ALL_AND_EXIT ->
                            "Close all open tabs and exit the browser? Background downloads will continue safely."
                        BrowserExitAction.REMEMBER_TABS_AND_EXIT ->
                            "Save current open tabs and exit the browser? Background downloads will continue safely."
                        BrowserExitAction.DEFAULT_EXIT ->
                            "Are you sure you want to exit the browser? Background downloads will continue safely."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingBrowserExitAction = null
                        showTabsDrawer = false
                        when (action) {
                            BrowserExitAction.CLOSE_ALL_AND_EXIT -> viewModel.closeAllTabsAndExit(onExitBrowserApp)
                            BrowserExitAction.REMEMBER_TABS_AND_EXIT -> viewModel.rememberTabsAndExit(onExitBrowserApp)
                            BrowserExitAction.DEFAULT_EXIT -> {
                                if (settings.rememberTabsOnExit) {
                                    viewModel.rememberTabsAndExit(onExitBrowserApp)
                                } else {
                                    viewModel.closeAllTabsAndExit(onExitBrowserApp)
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary, contentColor = OnAccent),
                    modifier = Modifier.testTag("confirm_exit_browser_button")
                ) {
                    Text("EXIT", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingBrowserExitAction = null }) {
                    Text("CANCEL", color = TextSecondary)
                }
            }
        )
    }

    // FILE(S) DETECTED! DIALOG
    if (showDetectedFilesDialog) {
        DetectedFilesDialog(
            mediaList = detectedMedia,
            detectionState = detectionState,
            defaultConvertTsToMp4Aac = settings.convertTsToMp4AacDefault,
            onDownloadItem = { media, convertTs, saveToVault ->
                viewModel.enqueueDetectedMedia(media, convertTs, saveToVault) { wasRefresh ->
                    val msg = if (wasRefresh) {
                        "Updated download link: ${media.fileName}"
                    } else if (saveToVault) {
                        "Added to Hidden Vault Downloads: ${media.fileName}"
                    } else {
                        "Added to UDM Downloads: ${media.fileName}"
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                showDetectedFilesDialog = false
            },
            onDownloadSelected = { items, convertTs ->
                viewModel.enqueueDetectedMediaBatch(items, convertTs)
                Toast.makeText(context, "Added ${items.size} file(s) to UDM Downloads.", Toast.LENGTH_SHORT).show()
                showDetectedFilesDialog = false
            },
            onRemoveItem = { id -> viewModel.mediaDetector.removeItem(activeTab.id, id) },
            onClearAll = { viewModel.mediaDetector.clearTab(activeTab.id) },
            onRescanDom = { viewModel.scanDomMediaResources(activeTab.id, immediate = true) },
            onClose = { showDetectedFilesDialog = false }
        )
    }

    // POPUP ALERT! DIALOG
    pendingPopup?.let { alert ->
        PopupAlertDialog(
            event = alert,
            popupLog = popupLog,
            onOpenPopupSettings = {
                viewModel.dismissPopupAlert("Opened Settings")
                onNavigateToBrowserSettings()
            },
            onReject = { viewModel.dismissPopupAlert("Blocked") },
            onAllow = { openBg, closeCurrent ->
                viewModel.acceptPopupAlert(openBg, closeCurrent)
            }
        )
    }

    // WEBSITE GRABBER
    if (showWebsiteGrabber) {
        WebsiteGrabberDialog(
            initialUrl = activeTab.url,
            container = viewModel.container,
            onEnqueued = {
                Toast.makeText(context, "Added grabbed links to UDM Downloads.", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showWebsiteGrabber = false }
        )
    }

    // BATCH DOWNLOADER
    if (showBatchDownloader) {
        BatchDownloadDialog(
            container = viewModel.container,
            onEnqueued = {
                Toast.makeText(context, "Added batch links to UDM Downloads.", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { showBatchDownloader = false }
        )
    }

    // SITE SHIELD / PER-DOMAIN EXCEPTIONS SHEET
    if (showSiteShieldSheet) {
        val domain = UrlValidator.extractDomain(activeTab.url) ?: "unknown"
        val currentEx = exceptions.firstOrNull { it.domain == domain }
            ?: WebsiteExceptionEntity(domain = domain)
        ModalBottomSheet(
            onDismissRequest = { showSiteShieldSheet = false },
            containerColor = SecondaryBackground,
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
            containerColor = SecondaryBackground,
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
                    Text("Bookmarks", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    TextButton(onClick = { viewModel.toggleBookmark(activeTab.title, activeTab.url) }) {
                        val isBm = bookmarks.any { it.url == activeTab.url }
                        Text(if (isBm) "Remove Current" else "Bookmark Current", color = AmberPrimary)
                    }
                }
                HorizontalDivider(color = SubtleDivider)
                if (bookmarks.isEmpty()) {
                    Text("No bookmarks saved yet.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(bookmarks, key = { it.id }) { bm ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.openUrlInActiveOrNewTab(bm.url)
                                        showBookmarksSheet = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 10.dp),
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
                                HorizontalDivider(color = SubtleDivider)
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
            containerColor = SecondaryBackground,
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
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(history, key = { it.id }) { item ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.openUrlInActiveOrNewTab(item.url)
                                        showHistorySheet = false
                                    }
                            ) {
                                Column(modifier = Modifier.padding(vertical = 10.dp)) {
                                    Text(item.title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, maxLines = 1)
                                    Text(item.url, style = MonoLabelStyle, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                HorizontalDivider(color = SubtleDivider)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrowserUrlBarTrailingActions(
    tabId: String,
    hasUrlBarFocus: Boolean,
    urlTextNotEmpty: Boolean,
    tabLoadProgressFlow: StateFlow<Map<String, TabLoadProgress>>,
    onClearUrl: () -> Unit,
    onStopLoading: () -> Unit,
    onShareUrl: () -> Unit,
    onReloadUrl: () -> Unit
) {
    val progressMap by tabLoadProgressFlow.collectAsStateWithLifecycle()
    val isLoading = progressMap[tabId]?.isLoading == true

    if (hasUrlBarFocus && urlTextNotEmpty) {
        IconButton(
            onClick = onClearUrl,
            modifier = Modifier.size(24.dp)
        ) {
            Icon(Icons.Outlined.Close, "Clear URL", tint = TextSecondary, modifier = Modifier.size(15.dp))
        }
    } else if (isLoading) {
        IconButton(
            onClick = onStopLoading,
            modifier = Modifier.size(24.dp)
        ) {
            Icon(Icons.Outlined.Close, "Stop", tint = TextSecondary, modifier = Modifier.size(15.dp))
        }
    } else {
        IconButton(
            onClick = onShareUrl,
            modifier = Modifier.size(24.dp)
        ) {
            Icon(Icons.Outlined.Share, "Share URL", tint = TextSecondary, modifier = Modifier.size(15.dp))
        }
        IconButton(
            onClick = onReloadUrl,
            modifier = Modifier.size(24.dp)
        ) {
            Icon(Icons.Outlined.Refresh, "Reload", tint = TextSecondary, modifier = Modifier.size(15.dp))
        }
    }
}

@Composable
private fun BrowserProgressStrip(
    tabId: String,
    tabLoadProgressFlow: StateFlow<Map<String, TabLoadProgress>>
) {
    val progressMap by tabLoadProgressFlow.collectAsStateWithLifecycle()
    val loadState = progressMap[tabId]
    if (loadState?.isLoading == true) {
        LinearProgressIndicator(
            progress = { (loadState.progress / 100f).coerceIn(0.05f, 1f) },
            color = AmberPrimary,
            trackColor = PrimaryBackground,
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
        )
    } else {
        HorizontalDivider(color = SubtleDivider)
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
                checkedThumbColor = OnAccent,
                checkedTrackColor = AmberPrimary,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = EmbossedRaised
            )
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BrowserWebViewHost(
    tab: BrowserTabState,
    viewModel: BrowserViewModel,
    settings: AppSettings,
    exceptions: List<WebsiteExceptionEntity>
) {
    val latestSettings = remember { mutableStateOf(settings) }
    val latestExceptions = remember { mutableStateOf(exceptions) }
    val currentTabState = remember { mutableStateOf(tab) }
    val cachedUserAgent = remember { mutableStateOf("") }
    val isDarkTheme = LocalUdmColors.current.isDark
    latestSettings.value = settings
    latestExceptions.value = exceptions
    currentTabState.value = tab

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val existing = viewModel.getWebView(tab.id)
            if (existing != null) {
                cachedUserAgent.value = runCatching { existing.settings.userAgentString }.getOrDefault("")
                (existing.parent as? ViewGroup)?.removeView(existing)
                return@AndroidView existing
            }

            WebView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(if (isDarkTheme) android.graphics.Color.BLACK else android.graphics.Color.WHITE)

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
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        safeBrowsingEnabled = true
                    }
                    mediaPlaybackRequiresUserGesture = false
                    setSupportMultipleWindows(true)
                    javaScriptCanOpenWindowsAutomatically = true
                    builtInZoomControls = true
                    displayZoomControls = false
                }

                runCatching {
                    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                        WebSettingsCompat.setAlgorithmicDarkeningAllowed(this.settings, isDarkTheme)
                    }
                }

                runCatching {
                    CookieManager.getInstance().setAcceptCookie(!tab.isPrivate)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, !tab.isPrivate)
                }

                viewModel.applyDesktopUserAgent(this, tab.isDesktopMode)
                cachedUserAgent.value = runCatching { this.settings.userAgentString }.getOrDefault("")

                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onMediaHint() {
                            post { viewModel.scanDomMediaResources(tab.id, immediate = false) }
                        }
                    },
                    "UdmMediaBridge"
                )

                setDownloadListener { url, _, contentDisposition, mimeType, contentLength ->
                    if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
                        viewModel.enqueueDirectBrowserDownload(
                            tabId = tab.id,
                            url = url,
                            contentDisposition = contentDisposition,
                            mimeType = mimeType,
                            contentLength = contentLength
                        ) { wasRefresh ->
                            Toast.makeText(
                                ctx,
                                if (wasRefresh) "Updated existing download link" else "Added to UDM Downloads",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }

                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        val safeUrl = url ?: return
                        view?.let {
                            cachedUserAgent.value = runCatching { it.settings.userAgentString }.getOrDefault(cachedUserAgent.value)
                        }
                        viewModel.updateTabProgress(tab.id, progress = 12, isLoading = true)
                        viewModel.updateTab(tab.id) {
                            it.copy(
                                url = safeUrl,
                                urlStack = (it.urlStack + safeUrl).distinct().takeLast(25),
                                canGoBack = view?.canGoBack() ?: false,
                                canGoForward = view?.canGoForward() ?: false
                            )
                        }
                        viewModel.mediaDetector.onPageStarted(tab.id)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        val safeUrl = url ?: currentTabState.value.url
                        val title = view?.title?.takeIf { it.isNotBlank() } ?: safeUrl
                        view?.let {
                            cachedUserAgent.value = runCatching { it.settings.userAgentString }.getOrDefault(cachedUserAgent.value)
                        }
                        viewModel.updateTabProgress(tab.id, progress = 100, isLoading = false)
                        viewModel.updateTab(tab.id) {
                            it.copy(
                                url = safeUrl,
                                title = title,
                                canGoBack = view?.canGoBack() ?: false,
                                canGoForward = view?.canGoForward() ?: false
                            )
                        }
                        viewModel.recordHistoryIfNotPrivate(tab.id, title, safeUrl)
                        viewModel.mediaDetector.onPageFinished(tab.id)
                        if (view?.settings?.javaScriptEnabled == true) {
                            viewModel.scanDomMediaResources(tab.id, immediate = false)
                            view.evaluateJavascript(
                                """
                                (function(){
                                  if (window.__udmObserverInstalled) return;
                                  window.__udmObserverInstalled = true;
                                  var timer = null;
                                  var trigger = function() {
                                    clearTimeout(timer);
                                    timer = setTimeout(function(){
                                      try { window.UdmMediaBridge && window.UdmMediaBridge.onMediaHint(); } catch(e){}
                                    }, 650);
                                  };
                                  document.addEventListener('loadedmetadata', trigger, true);
                                  document.addEventListener('play', trigger, true);
                                  if (window.MutationObserver && document.documentElement) {
                                    new MutationObserver(function(mutations){
                                      for (var i = 0; i < mutations.length; i++) {
                                        var added = mutations[i].addedNodes;
                                        for (var j = 0; j < added.length; j++) {
                                          var n = added[j];
                                          if (n && n.nodeType === 1 && (n.tagName === 'VIDEO' || n.tagName === 'AUDIO' || n.tagName === 'SOURCE' || (n.querySelector && n.querySelector('video,audio')))) {
                                            trigger();
                                            return;
                                          }
                                        }
                                      }
                                    }).observe(document.documentElement, { childList: true, subtree: true });
                                  }
                                })();
                                """.trimIndent(),
                                null
                            )
                        }
                    }

                    override fun onReceivedSslError(
                        view: WebView?,
                        handler: SslErrorHandler?,
                        error: SslError?
                    ) {
                        handler?.cancel()
                        Toast.makeText(ctx, "Blocked untrusted SSL certificate.", Toast.LENGTH_SHORT).show()
                    }

                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): Boolean {
                        val target = request?.url ?: return false
                        val scheme = target.scheme?.lowercase()
                        if (scheme != "http" && scheme != "https") {
                            return true
                        }
                        val urlStr = target.toString()
                        val currentPage = currentTabState.value.url
                        val siteException = UrlValidator.extractDomain(currentPage)?.let { dom ->
                            latestExceptions.value.firstOrNull { it.domain == dom }
                        }
                        if (request.isForMainFrame) {
                            when (
                                viewModel.container.adBlockEngine.classifyNavigationRedirect(
                                    sourceUrl = currentPage,
                                    destinationUrl = urlStr,
                                    isRedirect = request.isRedirect,
                                    hasGesture = request.hasGesture(),
                                    settings = latestSettings.value,
                                    exception = siteException
                                )
                            ) {
                                NavigationDecision.BLOCK_SILENTLY -> {
                                    viewModel.incrementBlockedCount(tab.id)
                                    return true
                                }
                                NavigationDecision.PROMPT_POPUP_ALERT -> {
                                    viewModel.raisePopupAlert(currentPage, urlStr)
                                    return true
                                }
                                NavigationDecision.ALLOW -> Unit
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
                        val rangeHeader = request.requestHeaders["Range"].orEmpty()
                        val isScriptHint = acceptHeader.contains("javascript", ignoreCase = true)
                        val duringPlayback = viewModel.mediaDetector.mediaStateByTab.value[tab.id].orEmpty().isNotEmpty()

                        val decision = viewModel.container.adBlockEngine.evaluateRequest(
                            requestUrl = reqUrl,
                            pageUrl = pageUrl,
                            isScriptHint = isScriptHint,
                            acceptHeader = acceptHeader,
                            rangeHeader = rangeHeader,
                            duringMediaPlayback = duringPlayback,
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

                        viewModel.mediaDetector.inspectInterceptedResource(
                            tabId = tab.id,
                            resourceUrl = reqUrl,
                            pageUrl = pageUrl,
                            pageTitle = currentTabState.value.title,
                            acceptHeader = acceptHeader,
                            userAgent = cachedUserAgent.value,
                            settings = s
                        )

                        return super.shouldInterceptRequest(view, request)
                    }
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        viewModel.updateTabProgress(
                            tabId = tab.id,
                            progress = newProgress,
                            isLoading = newProgress in 1..99
                        )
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
                        val currentPage = currentTabState.value.url
                        val siteEx = UrlValidator.extractDomain(currentPage)?.let { dom ->
                            latestExceptions.value.firstOrNull { it.domain == dom }
                        }
                        val hitTest = view?.hitTestResult
                        val directTargetUrl = hitTest?.extra?.takeIf { it.startsWith("http", true) }

                        fun routeWindowTarget(targetUrl: String) {
                            if (s.adBlockEnabled && s.blockPopupWindows && siteEx?.disableAdBlocking != true &&
                                viewModel.container.adBlockEngine.isPopupDomainBlocked(targetUrl, s, siteEx)
                            ) {
                                viewModel.incrementBlockedCount(tab.id)
                                return
                            }
                            if (s.popupAlertEnabled && !isUserGesture) {
                                viewModel.raisePopupAlert(currentPage, targetUrl)
                            } else {
                                viewModel.createNewTab(initialUrl = targetUrl, isPrivate = tab.isPrivate)
                            }
                        }

                        if (directTargetUrl != null) {
                            if (s.adBlockEnabled && s.blockPopupWindows && siteEx?.disableAdBlocking != true &&
                                !isUserGesture && !s.popupAlertEnabled
                            ) {
                                viewModel.incrementBlockedCount(tab.id)
                                return false
                            }
                            routeWindowTarget(directTargetUrl)
                            return false
                        }

                        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                        val tempWebView = WebView(ctx).apply {
                            var handled = false
                            webViewClient = object : WebViewClient() {
                                private fun capture(urlStr: String?) {
                                    if (handled || urlStr.isNullOrBlank()) return
                                    if (urlStr.startsWith("http://", true) || urlStr.startsWith("https://", true)) {
                                        handled = true
                                        post {
                                            routeWindowTarget(urlStr)
                                            destroy()
                                        }
                                    }
                                }

                                override fun shouldOverrideUrlLoading(
                                    v: WebView?,
                                    req: WebResourceRequest?
                                ): Boolean {
                                    capture(req?.url?.toString())
                                    return true
                                }

                                override fun onPageStarted(v: WebView?, urlStr: String?, favicon: Bitmap?) {
                                    capture(urlStr)
                                    stopLoading()
                                }
                            }
                        }
                        transport.webView = tempWebView
                        resultMsg.sendToTarget()
                        return true
                    }
                }

                viewModel.registerWebView(tab.id, this)
                val savedBundle = viewModel.consumeSavedWebViewState(tab.id)
                val restored = savedBundle != null && runCatching { restoreState(savedBundle) != null }.getOrDefault(false)
                if (!restored) {
                    val headers = if (latestSettings.value.sendDoNotTrack) mapOf("DNT" to "1") else emptyMap()
                    loadUrl(tab.url, headers)
                }
            }
        },
        update = { wv ->
            wv.setBackgroundColor(if (isDarkTheme) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            runCatching {
                if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                    WebSettingsCompat.setAlgorithmicDarkeningAllowed(wv.settings, isDarkTheme)
                }
            }
        }
    )
}
