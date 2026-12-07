package com.example.ui.browser

import android.content.ComponentCallbacks2
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.browser.BrowserMediaDetector
import com.example.data.local.entity.BrowserBookmarkEntity
import com.example.data.local.entity.BrowserHistoryEntity
import com.example.data.local.entity.WebsiteExceptionEntity
import com.example.data.preferences.AppSettings
import com.example.domain.model.BackButtonBehavior
import com.example.domain.model.BrowserMenuItemId
import com.example.domain.model.DetectedBrowserMedia
import com.example.domain.model.PersistedTabState
import com.example.domain.model.PopupAlertEvent
import com.example.download.EnqueueDownloadRequest
import com.example.util.UrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Relatively stable tab metadata. High-frequency load progress lives in [TabLoadProgress]
 * so WebChromeClient.onProgressChanged never triggers broad tab-list recompositions.
 */
data class BrowserTabState(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Tab",
    val url: String = "https://www.google.com",
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isPrivate: Boolean = false,
    val isLoaded: Boolean = true,
    val urlStack: List<String> = listOf("https://www.google.com"),
    val blockedRequestsCount: Int = 0
)

data class TabLoadProgress(
    val isLoading: Boolean = false,
    val progress: Int = 0
)

sealed interface BrowserBackAction {
    data object WebViewGoBack : BrowserBackAction
    data class ClosedTabAndActivatedPrevious(val closedTabId: String, val activatedTabId: String) : BrowserBackAction
    data object NavigateHome : BrowserBackAction
    data object AskBeforeExit : BrowserBackAction
    data object ExitApp : BrowserBackAction
}

@Serializable
private data class TabSessionSnapshot(
    val activeTabId: String,
    val tabs: List<PersistedTabState>
)

class BrowserViewModel(val container: AppContainer) : ViewModel() {

    val mediaDetector = BrowserMediaDetector(container.downloadEngine)
    private val json = Json { ignoreUnknownKeys = true }
    private val tabSessionFile = File(container.appContext.filesDir, "udm_tabs_session.json")

    val settings: StateFlow<AppSettings> = container.preferencesRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    val menuItemsOrder: StateFlow<List<BrowserMenuItemId>> = settings
        .map { BrowserMenuItemId.parseOrderCsv(it.menuOrderCsv) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BrowserMenuItemId.defaultOrder)

    val bookmarks: StateFlow<List<BrowserBookmarkEntity>> = container.database.browserDao().observeBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<BrowserHistoryEntity>> = container.database.browserDao().observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val websiteExceptions: StateFlow<List<WebsiteExceptionEntity>> = container.database.browserDao().observeWebsiteExceptions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _tabs = MutableStateFlow(listOf(BrowserTabState()))
    val tabs: StateFlow<List<BrowserTabState>> = _tabs.asStateFlow()

    private val _activeTabId = MutableStateFlow(_tabs.value.first().id)
    val activeTabId: StateFlow<String> = _activeTabId.asStateFlow()

    private val _tabLoadProgress = MutableStateFlow<Map<String, TabLoadProgress>>(emptyMap())
    val tabLoadProgress: StateFlow<Map<String, TabLoadProgress>> = _tabLoadProgress.asStateFlow()

    private val _pendingPopupAlert = MutableStateFlow<PopupAlertEvent?>(null)
    val pendingPopupAlert: StateFlow<PopupAlertEvent?> = _pendingPopupAlert.asStateFlow()

    private val _popupLog = MutableStateFlow<List<PopupAlertEvent>>(emptyList())
    val popupLog: StateFlow<List<PopupAlertEvent>> = _popupLog.asStateFlow()

    val activeRefreshTaskId: StateFlow<String?> = container.activeBrowserRefreshTaskId.asStateFlow()

    // Activation history (most recently activated tab at the tail) for predictable Back navigation
    private val tabVisitHistory = mutableListOf<String>()

    // Bounded LRU WebView pool + saved Bundle states for memory-efficient tab restoration
    private val webViews = mutableMapOf<String, WebView>()
    private val webViewLruOrder = ArrayDeque<String>()
    private val savedWebViewStates = mutableMapOf<String, Bundle>()

    // Debounce DOM media scan per tab so MutationObserver bursts don't spam evaluateJavascript
    private val domScanDebounceJobs = mutableMapOf<String, Job>()

    init {
        tabVisitHistory.add(_activeTabId.value)
        restoreTabSessionIfAvailable()
        viewModelScope.launch {
            container.memoryTrimEvents.collect { level ->
                trimWebViewMemory(level)
            }
        }
    }

    fun cancelBrowserRefresh() {
        container.activeBrowserRefreshTaskId.value = null
    }

    fun getWebView(tabId: String): WebView? = webViews[tabId]

    fun registerWebView(tabId: String, webView: WebView) {
        val previous = webViews.put(tabId, webView)
        if (previous != null && previous !== webView) {
            safelyDestroyWebView(previous)
        }
        touchWebViewLru(tabId)
        if (tabId == _activeTabId.value) {
            runCatching { webView.onResume() }
        } else {
            runCatching { webView.onPause() }
        }
        evictInactiveWebViewsToLimit(MAX_ALIVE_WEBVIEWS)
    }

    fun consumeSavedWebViewState(tabId: String): Bundle? = savedWebViewStates.remove(tabId)

    fun saveWebViewState(tabId: String): Boolean {
        val wv = webViews[tabId] ?: return false
        val bundle = Bundle()
        val saved = runCatching { wv.saveState(bundle) != null }.getOrDefault(false)
        if (saved && !bundle.isEmpty) {
            savedWebViewStates[tabId] = bundle
        }
        return saved
    }

    fun hasSavedWebViewState(tabId: String): Boolean = savedWebViewStates.containsKey(tabId)

    fun aliveWebViewCount(): Int = webViews.size

    fun getTabVisitHistorySnapshot(): List<String> = tabVisitHistory.toList()

    fun trimWebViewMemory(level: Int) {
        val targetMaxAlive = when {
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> 1
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> 2
            else -> MAX_ALIVE_WEBVIEWS
        }
        evictInactiveWebViewsToLimit(targetMaxAlive)
    }

    private fun touchWebViewLru(tabId: String) {
        webViewLruOrder.remove(tabId)
        webViewLruOrder.addLast(tabId)
    }

    private fun evictInactiveWebViewsToLimit(maxAlive: Int) {
        val keepLimit = maxAlive.coerceAtLeast(1)
        if (webViews.size <= keepLimit) return
        val activeId = _activeTabId.value
        val candidates = webViewLruOrder.filter { it != activeId && webViews.containsKey(it) }
        var toEvict = webViews.size - keepLimit
        for (tabId in candidates) {
            if (toEvict <= 0) break
            val wv = webViews[tabId] ?: continue
            saveWebViewState(tabId)
            webViews.remove(tabId)
            webViewLruOrder.remove(tabId)
            safelyDestroyWebView(wv)
            toEvict--
        }
    }

    private fun safelyDestroyWebView(webView: WebView) {
        runCatching {
            webView.onPause()
            webView.stopLoading()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
    }

    private fun destroyTabResources(tabId: String) {
        domScanDebounceJobs.remove(tabId)?.cancel()
        savedWebViewStates.remove(tabId)
        webViewLruOrder.remove(tabId)
        webViews.remove(tabId)?.let(::safelyDestroyWebView)
        _tabLoadProgress.value = _tabLoadProgress.value - tabId
        mediaDetector.clearTab(tabId)
    }

    private fun recordTabActivation(tabId: String) {
        tabVisitHistory.removeAll { it == tabId }
        tabVisitHistory.add(tabId)
    }

    fun activeTab(): BrowserTabState {
        return _tabs.value.firstOrNull { it.id == _activeTabId.value } ?: _tabs.value.first()
    }

    fun exceptionForDomain(url: String): WebsiteExceptionEntity? {
        val domain = UrlValidator.extractDomain(url) ?: return null
        return websiteExceptions.value.firstOrNull { it.domain == domain }
    }

    fun createNewTab(
        initialUrl: String? = null,
        isPrivate: Boolean? = null,
        selectImmediately: Boolean = true
    ): BrowserTabState {
        val currentSettings = settings.value
        val targetUrl = initialUrl ?: currentSettings.homepageUrl
        val privateTab = isPrivate ?: currentSettings.privateBrowsingDefault
        val newTab = BrowserTabState(
            title = if (privateTab) "Incognito Tab" else "New Tab",
            url = targetUrl,
            isDesktopMode = currentSettings.defaultDesktopMode,
            isPrivate = privateTab,
            isLoaded = selectImmediately,
            urlStack = listOf(targetUrl)
        )
        val outgoingId = _activeTabId.value
        _tabs.value = _tabs.value + newTab
        if (selectImmediately) {
            if (outgoingId != newTab.id) {
                webViews[outgoingId]?.let { runCatching { it.onPause() } }
            }
            _activeTabId.value = newTab.id
            recordTabActivation(newTab.id)
        }
        persistTabSessionAsync()
        return newTab
    }

    fun selectTab(tabId: String) {
        if (_tabs.value.none { it.id == tabId }) return
        val previousId = _activeTabId.value
        if (previousId != tabId) {
            webViews[previousId]?.let { runCatching { it.onPause() } }
        }
        updateTab(tabId) { if (it.isLoaded) it else it.copy(isLoaded = true) }
        _activeTabId.value = tabId
        recordTabActivation(tabId)
        webViews[tabId]?.let { wv ->
            touchWebViewLru(tabId)
            runCatching { wv.onResume() }
        }
        persistTabSessionAsync()
    }

    fun closeTab(tabId: String) {
        destroyTabResources(tabId)
        tabVisitHistory.removeAll { it == tabId }
        val remaining = _tabs.value.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val fresh = BrowserTabState(
                url = settings.value.homepageUrl,
                isDesktopMode = settings.value.defaultDesktopMode,
                isPrivate = settings.value.privateBrowsingDefault,
                urlStack = listOf(settings.value.homepageUrl)
            )
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
            recordTabActivation(fresh.id)
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                val remainingIds = remaining.map { it.id }.toSet()
                val nextId = tabVisitHistory.lastOrNull { it in remainingIds } ?: remaining.last().id
                updateTab(nextId) { if (it.isLoaded) it else it.copy(isLoaded = true) }
                _activeTabId.value = nextId
                recordTabActivation(nextId)
                webViews[nextId]?.let { wv ->
                    touchWebViewLru(nextId)
                    runCatching { wv.onResume() }
                }
            }
        }
        persistTabSessionAsync()
    }

    fun closeCurrentTab() = closeTab(_activeTabId.value)

    fun closeOtherTabs() {
        val keepId = _activeTabId.value
        val toClose = _tabs.value.filter { it.id != keepId }
        toClose.forEach { tab ->
            destroyTabResources(tab.id)
            tabVisitHistory.removeAll { it == tab.id }
        }
        val kept = _tabs.value.firstOrNull { it.id == keepId } ?: return
        _tabs.value = listOf(kept)
        recordTabActivation(keepId)
        persistTabSessionAsync()
    }

    fun closeAllTabs() {
        val allIds = _tabs.value.map { it.id }
        allIds.forEach(::destroyTabResources)
        webViews.values.forEach(::safelyDestroyWebView)
        webViews.clear()
        webViewLruOrder.clear()
        savedWebViewStates.clear()
        tabVisitHistory.clear()
        _tabLoadProgress.value = emptyMap()
        mediaDetector.clearAllHistory()
        val fresh = BrowserTabState(
            url = settings.value.homepageUrl,
            isDesktopMode = settings.value.defaultDesktopMode,
            isPrivate = settings.value.privateBrowsingDefault,
            urlStack = listOf(settings.value.homepageUrl)
        )
        _tabs.value = listOf(fresh)
        _activeTabId.value = fresh.id
        recordTabActivation(fresh.id)
        persistTabSessionAsync()
    }

    fun closeAllTabsAndExit(onExit: () -> Unit) {
        closeAllTabs()
        runCatching { tabSessionFile.delete() }
        onExit()
    }

    fun rememberTabsAndExit(onExit: () -> Unit) {
        saveTabSessionNow()
        onExit()
    }

    /**
     * Centralized browser Back navigation decision following the required priority:
     * 1. Active WebView history back.
     * 2. Close current tab & switch to most recently visited remaining tab.
     * 3. On the final remaining tab, apply [BackButtonBehavior].
     */
    fun handleBackNavigation(canWebViewGoBackOverride: Boolean? = null): BrowserBackAction {
        val active = activeTab()
        val wv = webViews[active.id]
        val canGoBack = canWebViewGoBackOverride ?: ((wv?.canGoBack() == true) || active.canGoBack)

        if (canGoBack) {
            wv?.goBack()
            return BrowserBackAction.WebViewGoBack
        }

        if (_tabs.value.size > 1) {
            val closedId = active.id
            closeTab(closedId)
            return BrowserBackAction.ClosedTabAndActivatedPrevious(
                closedTabId = closedId,
                activatedTabId = _activeTabId.value
            )
        }

        val currentSettings = settings.value
        return when (currentSettings.backButtonBehavior) {
            BackButtonBehavior.PREVIOUS_TAB_THEN_EXIT -> {
                if (currentSettings.rememberTabsOnExit) {
                    saveTabSessionNow()
                }
                BrowserBackAction.ExitApp
            }
            BackButtonBehavior.PREVIOUS_TAB_THEN_HOME -> {
                val homeUrl = normalizeUrlOrSearch(currentSettings.homepageUrl)
                val currentUrl = active.url.trimEnd('/')
                val normalizedHome = homeUrl.trimEnd('/')
                if (!currentUrl.equals(normalizedHome, ignoreCase = true)) {
                    openUrlInActiveOrNewTab(homeUrl)
                    BrowserBackAction.NavigateHome
                } else {
                    BrowserBackAction.AskBeforeExit
                }
            }
            BackButtonBehavior.ASK_BEFORE_EXIT -> {
                BrowserBackAction.AskBeforeExit
            }
        }
    }

    fun reloadAllTabs() {
        _tabs.value.forEach { tab ->
            if (tab.isLoaded) {
                webViews[tab.id]?.reload()
            }
        }
    }

    fun loadAllLazyTabs() {
        _tabs.value = _tabs.value.map { it.copy(isLoaded = true) }
        persistTabSessionAsync()
    }

    fun moveTab(fromIndex: Int, toIndex: Int) {
        val current = _tabs.value.toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) return
        val moved = current.removeAt(fromIndex)
        current.add(toIndex, moved)
        _tabs.value = current
        persistTabSessionAsync()
    }

    fun getActiveUrlStack(): List<String> {
        val active = activeTab()
        val wv = webViews[active.id]
        if (wv != null) {
            val backForwardList = wv.copyBackForwardList()
            if (backForwardList.size > 0) {
                return (0 until backForwardList.size).mapNotNull { idx ->
                    backForwardList.getItemAtIndex(idx)?.url
                }
            }
        }
        return active.urlStack.ifEmpty { listOf(active.url) }
    }

    fun openUrlInActiveOrNewTab(rawUrl: String) {
        val current = activeTab()
        val normalized = normalizeUrlOrSearch(rawUrl)
        val nextStack = (current.urlStack + normalized).takeLast(25)
        updateTab(current.id) {
            it.copy(url = normalized, isLoaded = true, urlStack = nextStack)
        }
        webViews[current.id]?.loadUrl(normalized)
        persistTabSessionAsync()
    }

    fun goHomeInActiveTab() {
        openUrlInActiveOrNewTab(settings.value.homepageUrl)
    }

    fun normalizeUrlOrSearch(input: String): String {
        return UrlValidator.buildNavigationOrSearchUrl(
            rawInput = input,
            searchUrlTemplate = settings.value.searchEngine.searchUrlTemplate
        )
    }

    fun updateTab(tabId: String, transform: (BrowserTabState) -> BrowserTabState) {
        val current = _tabs.value
        var changed = false
        val updated = current.map { tab ->
            if (tab.id == tabId) {
                val next = transform(tab)
                if (next != tab) changed = true
                next
            } else {
                tab
            }
        }
        if (changed) {
            _tabs.value = updated
        }
    }

    fun updateTabProgress(tabId: String, progress: Int, isLoading: Boolean) {
        val clamped = progress.coerceIn(0, 100)
        val prev = _tabLoadProgress.value[tabId]
        val next = TabLoadProgress(isLoading = isLoading, progress = clamped)
        if (prev == next) return
        _tabLoadProgress.value = _tabLoadProgress.value + (tabId to next)
    }

    fun incrementBlockedCount(tabId: String) {
        updateTab(tabId) { it.copy(blockedRequestsCount = it.blockedRequestsCount + 1) }
    }

    fun recordHistoryIfNotPrivate(tabId: String, title: String, url: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        if (tab.isPrivate) return
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return
        viewModelScope.launch {
            container.database.browserDao().insertHistory(
                BrowserHistoryEntity(
                    title = title.ifBlank { url },
                    url = url
                )
            )
        }
    }

    fun toggleBookmark(title: String, url: String) {
        viewModelScope.launch {
            val dao = container.database.browserDao()
            val exists = dao.observeIsBookmarked(url).first()
            if (exists) {
                dao.deleteBookmarkByUrl(url)
            } else {
                dao.upsertBookmark(
                    BrowserBookmarkEntity(
                        title = title.ifBlank { url },
                        url = url
                    )
                )
            }
        }
    }

    fun toggleDesktopMode(tabId: String) {
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val next = !tab.isDesktopMode
        updateTab(tabId) { it.copy(isDesktopMode = next) }
        webViews[tabId]?.let { wv ->
            applyDesktopUserAgent(wv, next)
            wv.reload()
        }
    }

    fun applyDesktopUserAgent(webView: WebView, desktop: Boolean) {
        webView.settings.userAgentString = if (desktop) {
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        } else {
            null
        }
        webView.settings.useWideViewPort = desktop
        webView.settings.loadWithOverviewMode = desktop
    }

    fun scanDomMediaResources(tabId: String, immediate: Boolean = false) {
        if (!settings.value.videoDetectionEnabled) return
        domScanDebounceJobs.remove(tabId)?.cancel()
        val job = viewModelScope.launch {
            if (!immediate) delay(280L)
            executeDomScanNow(tabId)
        }
        domScanDebounceJobs[tabId] = job
    }

    private fun executeDomScanNow(tabId: String) {
        val wv = webViews[tabId] ?: return
        val tab = _tabs.value.firstOrNull { it.id == tabId } ?: return
        val js = """
            (function() {
              try {
                var results = [];
                var add = function(src, type, tag, dur, w, h) {
                  if (src && src.indexOf('http') === 0) {
                    results.push({src: src, type: type || '', tag: tag, duration: dur || -1, width: w || 0, height: h || 0});
                  }
                };
                document.querySelectorAll('video').forEach(function(v) {
                  add(v.currentSrc || v.src, '', 'video', isFinite(v.duration) ? v.duration : -1, v.videoWidth || 0, v.videoHeight || 0);
                  v.querySelectorAll('source').forEach(function(s) {
                    add(s.src, s.type, 'video', isFinite(v.duration) ? v.duration : -1, v.videoWidth || 0, v.videoHeight || 0);
                  });
                });
                document.querySelectorAll('audio').forEach(function(a) {
                  add(a.currentSrc || a.src, '', 'audio', isFinite(a.duration) ? a.duration : -1, 0, 0);
                  a.querySelectorAll('source').forEach(function(s) {
                    add(s.src, s.type, 'audio', isFinite(a.duration) ? a.duration : -1, 0, 0);
                  });
                });
                document.querySelectorAll('track').forEach(function(t) {
                  add(t.src, 'text/vtt', 'track', -1, 0, 0);
                });
                return JSON.stringify(results);
              } catch (e) { return '[]'; }
            })();
        """.trimIndent()
        val ua = runCatching { wv.settings.userAgentString }.getOrNull()
        wv.evaluateJavascript(js) { raw ->
            if (!raw.isNullOrBlank() && raw != "null") {
                mediaDetector.registerDomMediaJson(
                    tabId = tabId,
                    pageUrl = tab.url,
                    pageTitle = tab.title,
                    jsonArrayRaw = raw,
                    settings = settings.value,
                    userAgent = ua
                )
            }
        }
    }

    // POPUP ALERT! workflow
    fun raisePopupAlert(sourceUrl: String, destinationUrl: String) {
        val event = PopupAlertEvent(
            id = UUID.randomUUID().toString(),
            sourceUrl = sourceUrl,
            destinationUrl = destinationUrl
        )
        _pendingPopupAlert.value = event
    }

    fun dismissPopupAlert(actionLabel: String = "Blocked") {
        val current = _pendingPopupAlert.value
        if (current != null) {
            _popupLog.value = (listOf(current.copy(actionTaken = actionLabel)) + _popupLog.value).take(50)
        }
        _pendingPopupAlert.value = null
    }

    fun acceptPopupAlert(openInBackground: Boolean, closeCurrentTabAfterOpening: Boolean) {
        val current = _pendingPopupAlert.value ?: return
        val prevTabId = _activeTabId.value
        _popupLog.value = (listOf(current.copy(actionTaken = if (openInBackground) "Opened in background" else "Opened")) + _popupLog.value).take(50)
        _pendingPopupAlert.value = null
        createNewTab(
            initialUrl = current.destinationUrl,
            isPrivate = activeTab().isPrivate,
            selectImmediately = !openInBackground
        )
        if (closeCurrentTabAfterOpening && !openInBackground) {
            closeTab(prevTabId)
        }
    }

    // Editable 3-Dot Browser Menu
    fun moveMenuItem(fromIndex: Int, toIndex: Int) {
        val list = menuItemsOrder.value.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        saveMenuOrder(list)
    }

    fun saveMenuOrder(order: List<BrowserMenuItemId>) {
        val csv = BrowserMenuItemId.toOrderCsv(order)
        viewModelScope.launch {
            container.preferencesRepository.update { it.copy(menuOrderCsv = csv) }
        }
    }

    fun restoreDefaultMenuOrder() {
        viewModelScope.launch {
            container.preferencesRepository.update { it.copy(menuOrderCsv = "") }
        }
    }

    fun enqueueDetectedMedia(
        media: DetectedBrowserMedia,
        convertTsToMp4Aac: Boolean = settings.value.convertTsToMp4AacDefault,
        isHiddenVault: Boolean = false,
        onDone: (wasRefresh: Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val refreshTaskId = container.activeBrowserRefreshTaskId.value
            if (refreshTaskId != null) {
                container.downloadEngine.applyRefreshedUrlFromBrowser(
                    taskId = refreshTaskId,
                    newResolvedUrl = media.url,
                    newSourcePageUrl = media.pageUrl,
                    refererUrl = media.pageUrl
                )
                container.activeBrowserRefreshTaskId.value = null
                onDone(true)
                return@launch
            }
            container.downloadEngine.enqueue(
                EnqueueDownloadRequest(
                    sourceUrl = media.pageUrl.ifBlank { media.url },
                    resolvedUrl = media.url,
                    title = media.pageTitle.ifBlank { media.fileName },
                    fileName = media.fileName,
                    mimeType = media.mimeType,
                    platform = "UDM Browser",
                    thumbnailUrl = media.thumbnailUrl,
                    totalBytes = media.contentLengthBytes ?: -1L,
                    resolution = media.resolution,
                    durationMs = media.durationMs,
                    audioTrackUrl = media.audioTrackUrl,
                    isHiddenVault = isHiddenVault,
                    convertTsToMp4Aac = convertTsToMp4Aac,
                    sourcePageUrl = media.pageUrl,
                    refererUrl = media.pageUrl.takeIf { it.isNotBlank() },
                    customHeadersJson = media.requestHeadersJson
                )
            )
            onDone(false)
        }
    }

    fun enqueueDetectedMediaBatch(
        items: List<DetectedBrowserMedia>,
        convertTsToMp4Aac: Boolean
    ) {
        viewModelScope.launch {
            val reqs = items.filter { it.isDownloadAvailable }.map { media ->
                EnqueueDownloadRequest(
                    sourceUrl = media.pageUrl.ifBlank { media.url },
                    resolvedUrl = media.url,
                    title = media.pageTitle.ifBlank { media.fileName },
                    fileName = media.fileName,
                    mimeType = media.mimeType,
                    platform = "UDM Browser",
                    thumbnailUrl = media.thumbnailUrl,
                    totalBytes = media.contentLengthBytes ?: -1L,
                    resolution = media.resolution,
                    durationMs = media.durationMs,
                    audioTrackUrl = media.audioTrackUrl,
                    convertTsToMp4Aac = convertTsToMp4Aac,
                    sourcePageUrl = media.pageUrl,
                    refererUrl = media.pageUrl.takeIf { it.isNotBlank() },
                    customHeadersJson = media.requestHeadersJson
                )
            }
            container.downloadEngine.enqueueBatch(reqs)
        }
    }

    fun enqueueDirectBrowserDownload(
        tabId: String,
        url: String,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long,
        userAgent: String? = null,
        onDone: (wasRefresh: Boolean) -> Unit = {}
    ) {
        val tab = _tabs.value.firstOrNull { it.id == tabId }
        val media = mediaDetector.registerDirectDownloadEvent(
            tabId = tabId,
            url = url,
            pageUrl = tab?.url ?: url,
            pageTitle = tab?.title ?: "",
            contentDisposition = contentDisposition,
            mimeType = mimeType,
            contentLength = contentLength,
            userAgent = userAgent
        )
        enqueueDetectedMedia(media, onDone = onDone)
    }

    fun saveWebsiteException(exception: WebsiteExceptionEntity) {
        viewModelScope.launch {
            container.database.browserDao().upsertWebsiteException(exception)
            webViews[activeTab().id]?.reload()
        }
    }

    fun removeWebsiteException(domain: String) {
        viewModelScope.launch {
            container.database.browserDao().deleteWebsiteException(domain)
            webViews[activeTab().id]?.reload()
        }
    }

    fun clearHistory() {
        viewModelScope.launch { container.database.browserDao().clearHistory() }
    }

    fun clearCookies() {
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }

    fun clearCacheAndSiteData() {
        webViews.values.forEach { wv -> wv.clearCache(true) }
        WebStorage.getInstance().deleteAllData()
    }

    fun clearAllBrowsingData() {
        clearHistory()
        clearCookies()
        clearCacheAndSiteData()
        mediaDetector.clearAllHistory()
    }

    private fun restoreTabSessionIfAvailable() {
        if (!tabSessionFile.exists()) return
        runCatching {
            val snapshot = json.decodeFromString<TabSessionSnapshot>(tabSessionFile.readText())
            if (snapshot.tabs.isNotEmpty()) {
                val restored = snapshot.tabs.sortedBy { it.orderIndex }.map { saved ->
                    val isActive = saved.id == snapshot.activeTabId
                    BrowserTabState(
                        id = saved.id,
                        title = saved.title.ifBlank { saved.url },
                        url = saved.url,
                        isPrivate = false,
                        isLoaded = isActive,
                        urlStack = saved.urlStack.ifEmpty { listOf(saved.url) }
                    )
                }
                _tabs.value = restored
                val restoredActiveId = restored.firstOrNull { it.id == snapshot.activeTabId }?.id
                    ?: restored.first().id
                _activeTabId.value = restoredActiveId
                tabVisitHistory.clear()
                restored.filter { it.id != restoredActiveId }.forEach { tabVisitHistory.add(it.id) }
                tabVisitHistory.add(restoredActiveId)
            }
        }
    }

    fun saveTabSessionNow() {
        val publicTabs = _tabs.value.filter { !it.isPrivate }
        if (publicTabs.isEmpty()) {
            runCatching { tabSessionFile.delete() }
            return
        }
        val activeId = publicTabs.firstOrNull { it.id == _activeTabId.value }?.id ?: publicTabs.first().id
        val snapshot = TabSessionSnapshot(
            activeTabId = activeId,
            tabs = publicTabs.mapIndexed { index, tab ->
                PersistedTabState(
                    id = tab.id,
                    title = tab.title,
                    url = tab.url,
                    isPrivate = false,
                    isLoaded = false,
                    urlStack = tab.urlStack,
                    orderIndex = index
                )
            }
        )
        runCatching {
            tabSessionFile.writeText(json.encodeToString(snapshot))
        }
    }

    private fun persistTabSessionAsync() {
        viewModelScope.launch(Dispatchers.IO) {
            if (settings.value.rememberTabsOnExit) {
                saveTabSessionNow()
            }
        }
    }

    override fun onCleared() {
        if (settings.value.rememberTabsOnExit) {
            saveTabSessionNow()
        }
        webViews.values.forEach(::safelyDestroyWebView)
        webViews.clear()
        webViewLruOrder.clear()
        savedWebViewStates.clear()
        super.onCleared()
    }

    companion object {
        const val MAX_ALIVE_WEBVIEWS = 4
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = BrowserViewModel(container) as T
    }
}
