package com.example.ui.browser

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
import com.example.domain.model.BrowserMenuItemId
import com.example.domain.model.DetectedBrowserMedia
import com.example.domain.model.PersistedTabState
import com.example.domain.model.PopupAlertEvent
import com.example.download.EnqueueDownloadRequest
import com.example.util.UrlValidator
import kotlinx.coroutines.Dispatchers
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
import java.net.URLEncoder
import java.util.UUID

data class BrowserTabState(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Tab",
    val url: String = "https://www.google.com",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isPrivate: Boolean = false,
    val isLoaded: Boolean = true,
    val urlStack: List<String> = listOf("https://www.google.com"),
    val blockedRequestsCount: Int = 0
)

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

    private val _pendingPopupAlert = MutableStateFlow<PopupAlertEvent?>(null)
    val pendingPopupAlert: StateFlow<PopupAlertEvent?> = _pendingPopupAlert.asStateFlow()

    private val _popupLog = MutableStateFlow<List<PopupAlertEvent>>(emptyList())
    val popupLog: StateFlow<List<PopupAlertEvent>> = _popupLog.asStateFlow()

    val activeRefreshTaskId: StateFlow<String?> = container.activeBrowserRefreshTaskId.asStateFlow()

    fun cancelBrowserRefresh() {
        container.activeBrowserRefreshTaskId.value = null
    }

    // Pooled WebViews keyed by tabId so switching tabs or bottom navigation preserves state
    private val webViews = mutableMapOf<String, WebView>()

    init {
        restoreTabSessionIfAvailable()
    }

    fun getWebView(tabId: String): WebView? = webViews[tabId]

    fun registerWebView(tabId: String, webView: WebView) {
        webViews[tabId] = webView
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
        _tabs.value = _tabs.value + newTab
        if (selectImmediately) {
            _activeTabId.value = newTab.id
        }
        persistTabSessionAsync()
        return newTab
    }

    fun selectTab(tabId: String) {
        if (_tabs.value.any { it.id == tabId }) {
            updateTab(tabId) { it.copy(isLoaded = true) }
            _activeTabId.value = tabId
            persistTabSessionAsync()
        }
    }

    fun closeTab(tabId: String) {
        webViews.remove(tabId)?.apply {
            stopLoading()
            destroy()
        }
        mediaDetector.clearTab(tabId)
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
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                val nextId = remaining.last().id
                updateTab(nextId) { it.copy(isLoaded = true) }
                _activeTabId.value = nextId
            }
        }
        persistTabSessionAsync()
    }

    fun closeCurrentTab() = closeTab(_activeTabId.value)

    fun closeOtherTabs() {
        val keepId = _activeTabId.value
        val toClose = _tabs.value.filter { it.id != keepId }
        toClose.forEach { tab ->
            webViews.remove(tab.id)?.apply {
                stopLoading()
                destroy()
            }
            mediaDetector.clearTab(tab.id)
        }
        val kept = _tabs.value.firstOrNull { it.id == keepId } ?: return
        _tabs.value = listOf(kept)
        persistTabSessionAsync()
    }

    fun closeAllTabs() {
        webViews.values.forEach { wv ->
            runCatching {
                wv.stopLoading()
                wv.destroy()
            }
        }
        webViews.clear()
        mediaDetector.clearAllHistory()
        val fresh = BrowserTabState(
            url = settings.value.homepageUrl,
            isDesktopMode = settings.value.defaultDesktopMode,
            isPrivate = settings.value.privateBrowsingDefault,
            urlStack = listOf(settings.value.homepageUrl)
        )
        _tabs.value = listOf(fresh)
        _activeTabId.value = fresh.id
        persistTabSessionAsync()
    }

    fun closeAllTabsAndExit(onExit: () -> Unit) {
        webViews.values.forEach { wv ->
            runCatching {
                wv.stopLoading()
                wv.destroy()
            }
        }
        webViews.clear()
        mediaDetector.clearAllHistory()
        runCatching { tabSessionFile.delete() }
        val fresh = BrowserTabState(
            url = settings.value.homepageUrl,
            isDesktopMode = settings.value.defaultDesktopMode,
            isPrivate = settings.value.privateBrowsingDefault,
            urlStack = listOf(settings.value.homepageUrl)
        )
        _tabs.value = listOf(fresh)
        _activeTabId.value = fresh.id
        onExit()
    }

    fun rememberTabsAndExit(onExit: () -> Unit) {
        saveTabSessionNow()
        onExit()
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
        _tabs.value = _tabs.value.map { tab ->
            if (tab.id == tabId) transform(tab) else tab
        }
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

    fun scanDomMediaResources(tabId: String) {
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
                        isLoaded = isActive, // Lazy tab restoration!
                        urlStack = saved.urlStack.ifEmpty { listOf(saved.url) }
                    )
                }
                _tabs.value = restored
                _activeTabId.value = restored.firstOrNull { it.id == snapshot.activeTabId }?.id
                    ?: restored.first().id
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
        webViews.values.forEach { runCatching { it.destroy() } }
        webViews.clear()
        super.onCleared()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = BrowserViewModel(container) as T
    }
}
