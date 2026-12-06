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
import com.example.domain.model.DetectedBrowserMedia
import com.example.domain.model.DetectedMediaState
import com.example.download.EnqueueDownloadRequest
import com.example.util.UrlValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.util.UUID

data class BrowserTabState(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Tab",
    val url: String = "https://duckduckgo.com",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isDesktopMode: Boolean = false,
    val isPrivate: Boolean = false,
    val blockedRequestsCount: Int = 0
)

class BrowserViewModel(val container: AppContainer) : ViewModel() {

    val mediaDetector = BrowserMediaDetector(container.downloadEngine)

    val settings: StateFlow<AppSettings> = container.preferencesRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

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

    // Cached WebView pool keyed by tabId so switching tabs or bottom nav destinations doesn't destroy WebViews!
    private val webViews = mutableMapOf<String, WebView>()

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

    fun createNewTab(initialUrl: String? = null, isPrivate: Boolean? = null) {
        val currentSettings = settings.value
        val targetUrl = initialUrl ?: currentSettings.homepageUrl
        val privateTab = isPrivate ?: currentSettings.privateBrowsingDefault
        val newTab = BrowserTabState(
            url = targetUrl,
            isDesktopMode = currentSettings.defaultDesktopMode,
            isPrivate = privateTab
        )
        _tabs.value = _tabs.value + newTab
        _activeTabId.value = newTab.id
    }

    fun selectTab(tabId: String) {
        if (_tabs.value.any { it.id == tabId }) {
            _activeTabId.value = tabId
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
                isPrivate = settings.value.privateBrowsingDefault
            )
            _tabs.value = listOf(fresh)
            _activeTabId.value = fresh.id
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                _activeTabId.value = remaining.last().id
            }
        }
    }

    fun openUrlInActiveOrNewTab(rawUrl: String) {
        val current = activeTab()
        val normalized = normalizeUrlOrSearch(rawUrl)
        updateTab(current.id) { it.copy(url = normalized) }
        webViews[current.id]?.loadUrl(normalized)
    }

    fun normalizeUrlOrSearch(input: String): String {
        val trimmed = input.trim()
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            return trimmed
        }
        if (!trimmed.contains(' ') && trimmed.contains('.') && !trimmed.endsWith('.')) {
            return "https://$trimmed"
        }
        val encoded = URLEncoder.encode(trimmed, "UTF-8")
        return settings.value.searchEngine.searchUrlTemplate.replace("%s", encoded)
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
            null // restores default WebView mobile UA
        }
        webView.settings.useWideViewPort = desktop
        webView.settings.loadWithOverviewMode = desktop
    }

    fun enqueueDetectedMedia(media: DetectedBrowserMedia) {
        viewModelScope.launch {
            container.downloadEngine.enqueue(
                EnqueueDownloadRequest(
                    sourceUrl = media.pageUrl.ifBlank { media.url },
                    resolvedUrl = media.url,
                    title = media.pageTitle.ifBlank { media.fileName },
                    fileName = media.fileName,
                    mimeType = media.mimeType,
                    platform = "Browser",
                    thumbnailUrl = media.thumbnailUrl,
                    totalBytes = media.contentLengthBytes ?: -1L
                )
            )
        }
    }

    fun enqueueDirectBrowserDownload(
        tabId: String,
        url: String,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long
    ) {
        val tab = _tabs.value.firstOrNull { it.id == tabId }
        val media = mediaDetector.registerDirectDownloadEvent(
            tabId = tabId,
            url = url,
            pageUrl = tab?.url ?: url,
            pageTitle = tab?.title ?: "",
            contentDisposition = contentDisposition,
            mimeType = mimeType,
            contentLength = contentLength
        )
        enqueueDetectedMedia(media)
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

    override fun onCleared() {
        webViews.values.forEach { runCatching { it.destroy() } }
        webViews.clear()
        super.onCleared()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = BrowserViewModel(container) as T
    }
}
