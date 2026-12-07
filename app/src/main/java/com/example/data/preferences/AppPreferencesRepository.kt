package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.model.AccentColorOption
import com.example.domain.model.BackButtonBehavior
import com.example.domain.model.ScriptBlockingMode
import com.example.domain.model.SearchEngine
import com.example.domain.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "ud_settings")

data class AppSettings(
    // Download preferences
    val maxConcurrentDownloads: Int = 3,
    val parallelSegments: Int = 3,
    val wifiOnlyDownloads: Boolean = false,
    val autoRetryOnNetworkRestore: Boolean = true,
    val customDownloadTreeUri: String? = null,
    val customDownloadDirLabel: String = "UDM Downloads",
    val exportToMediaStore: Boolean = true,
    val speedLimitKbps: Int = 0, // 0 = unlimited
    val proxyEnabled: Boolean = false,
    val proxyHost: String = "",
    val proxyPort: Int = 8080,
    val proxyType: String = "HTTP", // HTTP or SOCKS
    val clipboardDetectionEnabled: Boolean = true,
    val hiddenFolderEnabled: Boolean = false,
    val convertTsToMp4AacDefault: Boolean = true,

    // Browser General
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,
    val homepageUrl: String = "https://www.google.com",
    val defaultDesktopMode: Boolean = false,
    val restoreTabsOnStartup: Boolean = true,
    val rememberTabsOnExit: Boolean = true,
    val popupAlertEnabled: Boolean = true,
    val menuOrderCsv: String = "",
    val backButtonBehavior: BackButtonBehavior = BackButtonBehavior.PREVIOUS_TAB_THEN_EXIT,

    // Appearance
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val accentColor: AccentColorOption = AccentColorOption.BLUE,

    // Ad Blocking
    val adBlockEnabled: Boolean = true,
    val blockAdDomains: Boolean = true,
    val blockTrackingDomains: Boolean = true,
    val blockAnalyticsDomains: Boolean = true,
    val blockPopupWindows: Boolean = true,
    val blockMaliciousAdDomains: Boolean = true,
    val filterListsEnabled: Boolean = true,
    val autoUpdateFilterLists: Boolean = false,
    val filterListVersion: String = "2026.12.1",
    val filterListLastUpdated: Long = 0L,

    // Script Control
    val scriptBlockingMode: ScriptBlockingMode = ScriptBlockingMode.NORMAL,
    val javascriptEnabled: Boolean = true,
    val blockThirdPartyScripts: Boolean = false,
    val blockTrackingScripts: Boolean = true,
    val blockAdvertisingScripts: Boolean = true,
    val restrictThirdPartyResources: Boolean = false,

    // Video Detection
    val videoDetectionEnabled: Boolean = true,
    val showDownloadIndicator: Boolean = true,
    val autoShowMediaPanel: Boolean = false,
    val ignoreSmallMediaResources: Boolean = true,
    val deduplicateMedia: Boolean = true,

    // Privacy
    val privateBrowsingDefault: Boolean = false,
    val sendDoNotTrack: Boolean = true
)

class AppPreferencesRepository(private val context: Context) {
    private object Keys {
        val MAX_CONCURRENT = intPreferencesKey("max_concurrent_downloads")
        val PARALLEL_SEGMENTS = intPreferencesKey("parallel_segments")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only_downloads")
        val AUTO_RETRY = booleanPreferencesKey("auto_retry_network")
        val CUSTOM_TREE_URI = stringPreferencesKey("custom_tree_uri")
        val CUSTOM_DIR_LABEL = stringPreferencesKey("custom_dir_label")
        val EXPORT_MEDIASTORE = booleanPreferencesKey("export_mediastore")
        val SPEED_LIMIT_KBPS = intPreferencesKey("speed_limit_kbps")
        val PROXY_ENABLED = booleanPreferencesKey("proxy_enabled")
        val PROXY_HOST = stringPreferencesKey("proxy_host")
        val PROXY_PORT = intPreferencesKey("proxy_port")
        val PROXY_TYPE = stringPreferencesKey("proxy_type")
        val CLIPBOARD_DETECTION = booleanPreferencesKey("clipboard_detection_enabled")
        val HIDDEN_FOLDER_ENABLED = booleanPreferencesKey("hidden_folder_enabled")
        val CONVERT_TS_DEFAULT = booleanPreferencesKey("convert_ts_mp4_aac_default")

        val SEARCH_ENGINE = stringPreferencesKey("search_engine")
        val HOMEPAGE_URL = stringPreferencesKey("homepage_url")
        val DEFAULT_DESKTOP = booleanPreferencesKey("default_desktop_mode")
        val RESTORE_TABS = booleanPreferencesKey("restore_tabs")
        val REMEMBER_TABS_EXIT = booleanPreferencesKey("remember_tabs_on_exit")
        val POPUP_ALERT_ENABLED = booleanPreferencesKey("popup_alert_enabled")
        val MENU_ORDER_CSV = stringPreferencesKey("browser_menu_order_csv")
        val BACK_BUTTON_BEHAVIOR = stringPreferencesKey("back_button_behavior")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")

        val ADBLOCK_ENABLED = booleanPreferencesKey("adblock_enabled")
        val BLOCK_AD_DOMAINS = booleanPreferencesKey("block_ad_domains")
        val BLOCK_TRACKING_DOMAINS = booleanPreferencesKey("block_tracking_domains")
        val BLOCK_ANALYTICS = booleanPreferencesKey("block_analytics_domains")
        val BLOCK_POPUPS = booleanPreferencesKey("block_popups")
        val BLOCK_MALICIOUS_ADS = booleanPreferencesKey("block_malicious_ads")
        val FILTER_LISTS_ENABLED = booleanPreferencesKey("filter_lists_enabled")
        val AUTO_UPDATE_FILTERS = booleanPreferencesKey("auto_update_filters")
        val FILTER_LIST_VERSION = stringPreferencesKey("filter_list_version")
        val FILTER_LIST_UPDATED = longPreferencesKey("filter_list_updated")

        val SCRIPT_MODE = stringPreferencesKey("script_blocking_mode")
        val JS_ENABLED = booleanPreferencesKey("javascript_enabled")
        val BLOCK_3P_SCRIPTS = booleanPreferencesKey("block_3p_scripts")
        val BLOCK_TRACKING_SCRIPTS = booleanPreferencesKey("block_tracking_scripts")
        val BLOCK_AD_SCRIPTS = booleanPreferencesKey("block_ad_scripts")
        val RESTRICT_3P_RESOURCES = booleanPreferencesKey("restrict_3p_resources")

        val VIDEO_DETECTION = booleanPreferencesKey("video_detection_enabled")
        val SHOW_DL_INDICATOR = booleanPreferencesKey("show_dl_indicator")
        val AUTO_SHOW_MEDIA_PANEL = booleanPreferencesKey("auto_show_media_panel")
        val IGNORE_SMALL_MEDIA = booleanPreferencesKey("ignore_small_media")
        val DEDUP_MEDIA = booleanPreferencesKey("dedup_media")

        val PRIVATE_DEFAULT = booleanPreferencesKey("private_browsing_default")
        val DO_NOT_TRACK = booleanPreferencesKey("send_do_not_track")
    }

    private fun decodeSettings(prefs: Preferences): AppSettings {
        return AppSettings(
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT] ?: 3).coerceIn(1, 5),
            parallelSegments = (prefs[Keys.PARALLEL_SEGMENTS] ?: 3).coerceIn(1, 4),
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY] ?: false,
            autoRetryOnNetworkRestore = prefs[Keys.AUTO_RETRY] ?: true,
            customDownloadTreeUri = prefs[Keys.CUSTOM_TREE_URI],
            customDownloadDirLabel = prefs[Keys.CUSTOM_DIR_LABEL] ?: "UDM Downloads",
            exportToMediaStore = prefs[Keys.EXPORT_MEDIASTORE] ?: true,
            speedLimitKbps = (prefs[Keys.SPEED_LIMIT_KBPS] ?: 0).coerceAtLeast(0),
            proxyEnabled = prefs[Keys.PROXY_ENABLED] ?: false,
            proxyHost = prefs[Keys.PROXY_HOST] ?: "",
            proxyPort = (prefs[Keys.PROXY_PORT] ?: 8080).coerceIn(1, 65535),
            proxyType = prefs[Keys.PROXY_TYPE] ?: "HTTP",
            clipboardDetectionEnabled = prefs[Keys.CLIPBOARD_DETECTION] ?: true,
            hiddenFolderEnabled = prefs[Keys.HIDDEN_FOLDER_ENABLED] ?: false,
            convertTsToMp4AacDefault = prefs[Keys.CONVERT_TS_DEFAULT] ?: true,

            searchEngine = prefs[Keys.SEARCH_ENGINE]?.let {
                runCatching { SearchEngine.valueOf(it) }.getOrNull()
            } ?: SearchEngine.GOOGLE,
            homepageUrl = prefs[Keys.HOMEPAGE_URL] ?: "https://www.google.com",
            defaultDesktopMode = prefs[Keys.DEFAULT_DESKTOP] ?: false,
            restoreTabsOnStartup = prefs[Keys.RESTORE_TABS] ?: true,
            rememberTabsOnExit = prefs[Keys.REMEMBER_TABS_EXIT] ?: true,
            popupAlertEnabled = prefs[Keys.POPUP_ALERT_ENABLED] ?: true,
            menuOrderCsv = prefs[Keys.MENU_ORDER_CSV] ?: "",
            backButtonBehavior = prefs[Keys.BACK_BUTTON_BEHAVIOR]?.let {
                runCatching { BackButtonBehavior.valueOf(it) }.getOrNull()
            } ?: BackButtonBehavior.PREVIOUS_TAB_THEN_EXIT,
            themeMode = prefs[Keys.THEME_MODE]?.let {
                runCatching { ThemeMode.valueOf(it) }.getOrNull()
            } ?: ThemeMode.LIGHT,
            accentColor = prefs[Keys.ACCENT_COLOR]?.let {
                runCatching { AccentColorOption.valueOf(it) }.getOrNull()
            } ?: AccentColorOption.BLUE,

            adBlockEnabled = prefs[Keys.ADBLOCK_ENABLED] ?: true,
            blockAdDomains = prefs[Keys.BLOCK_AD_DOMAINS] ?: true,
            blockTrackingDomains = prefs[Keys.BLOCK_TRACKING_DOMAINS] ?: true,
            blockAnalyticsDomains = prefs[Keys.BLOCK_ANALYTICS] ?: true,
            blockPopupWindows = prefs[Keys.BLOCK_POPUPS] ?: true,
            blockMaliciousAdDomains = prefs[Keys.BLOCK_MALICIOUS_ADS] ?: true,
            filterListsEnabled = prefs[Keys.FILTER_LISTS_ENABLED] ?: true,
            autoUpdateFilterLists = prefs[Keys.AUTO_UPDATE_FILTERS] ?: false,
            filterListVersion = prefs[Keys.FILTER_LIST_VERSION] ?: "2026.12.1",
            filterListLastUpdated = prefs[Keys.FILTER_LIST_UPDATED] ?: 0L,

            scriptBlockingMode = prefs[Keys.SCRIPT_MODE]?.let {
                runCatching { ScriptBlockingMode.valueOf(it) }.getOrNull()
            } ?: ScriptBlockingMode.NORMAL,
            javascriptEnabled = prefs[Keys.JS_ENABLED] ?: true,
            blockThirdPartyScripts = prefs[Keys.BLOCK_3P_SCRIPTS] ?: false,
            blockTrackingScripts = prefs[Keys.BLOCK_TRACKING_SCRIPTS] ?: true,
            blockAdvertisingScripts = prefs[Keys.BLOCK_AD_SCRIPTS] ?: true,
            restrictThirdPartyResources = prefs[Keys.RESTRICT_3P_RESOURCES] ?: false,

            videoDetectionEnabled = prefs[Keys.VIDEO_DETECTION] ?: true,
            showDownloadIndicator = prefs[Keys.SHOW_DL_INDICATOR] ?: true,
            autoShowMediaPanel = prefs[Keys.AUTO_SHOW_MEDIA_PANEL] ?: false,
            ignoreSmallMediaResources = prefs[Keys.IGNORE_SMALL_MEDIA] ?: true,
            deduplicateMedia = prefs[Keys.DEDUP_MEDIA] ?: true,

            privateBrowsingDefault = prefs[Keys.PRIVATE_DEFAULT] ?: false,
            sendDoNotTrack = prefs[Keys.DO_NOT_TRACK] ?: true
        )
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map(::decodeSettings)

    suspend fun update(block: (AppSettings) -> AppSettings) {
        context.dataStore.edit { prefs ->
            val current = decodeSettings(prefs)
            val next = block(current)
            prefs[Keys.MAX_CONCURRENT] = next.maxConcurrentDownloads.coerceIn(1, 5)
            prefs[Keys.PARALLEL_SEGMENTS] = next.parallelSegments.coerceIn(1, 4)
            prefs[Keys.WIFI_ONLY] = next.wifiOnlyDownloads
            prefs[Keys.AUTO_RETRY] = next.autoRetryOnNetworkRestore
            if (next.customDownloadTreeUri != null) {
                prefs[Keys.CUSTOM_TREE_URI] = next.customDownloadTreeUri
            } else {
                prefs.remove(Keys.CUSTOM_TREE_URI)
            }
            prefs[Keys.CUSTOM_DIR_LABEL] = next.customDownloadDirLabel
            prefs[Keys.EXPORT_MEDIASTORE] = next.exportToMediaStore
            prefs[Keys.SPEED_LIMIT_KBPS] = next.speedLimitKbps.coerceAtLeast(0)
            prefs[Keys.PROXY_ENABLED] = next.proxyEnabled
            prefs[Keys.PROXY_HOST] = next.proxyHost
            prefs[Keys.PROXY_PORT] = next.proxyPort.coerceIn(1, 65535)
            prefs[Keys.PROXY_TYPE] = next.proxyType
            prefs[Keys.CLIPBOARD_DETECTION] = next.clipboardDetectionEnabled
            prefs[Keys.HIDDEN_FOLDER_ENABLED] = next.hiddenFolderEnabled
            prefs[Keys.CONVERT_TS_DEFAULT] = next.convertTsToMp4AacDefault

            prefs[Keys.SEARCH_ENGINE] = next.searchEngine.name
            prefs[Keys.HOMEPAGE_URL] = next.homepageUrl
            prefs[Keys.DEFAULT_DESKTOP] = next.defaultDesktopMode
            prefs[Keys.RESTORE_TABS] = next.restoreTabsOnStartup
            prefs[Keys.REMEMBER_TABS_EXIT] = next.rememberTabsOnExit
            prefs[Keys.POPUP_ALERT_ENABLED] = next.popupAlertEnabled
            prefs[Keys.MENU_ORDER_CSV] = next.menuOrderCsv
            prefs[Keys.BACK_BUTTON_BEHAVIOR] = next.backButtonBehavior.name
            prefs[Keys.THEME_MODE] = next.themeMode.name
            prefs[Keys.ACCENT_COLOR] = next.accentColor.name

            prefs[Keys.ADBLOCK_ENABLED] = next.adBlockEnabled
            prefs[Keys.BLOCK_AD_DOMAINS] = next.blockAdDomains
            prefs[Keys.BLOCK_TRACKING_DOMAINS] = next.blockTrackingDomains
            prefs[Keys.BLOCK_ANALYTICS] = next.blockAnalyticsDomains
            prefs[Keys.BLOCK_POPUPS] = next.blockPopupWindows
            prefs[Keys.BLOCK_MALICIOUS_ADS] = next.blockMaliciousAdDomains
            prefs[Keys.FILTER_LISTS_ENABLED] = next.filterListsEnabled
            prefs[Keys.AUTO_UPDATE_FILTERS] = next.autoUpdateFilterLists
            prefs[Keys.FILTER_LIST_VERSION] = next.filterListVersion
            prefs[Keys.FILTER_LIST_UPDATED] = next.filterListLastUpdated

            prefs[Keys.SCRIPT_MODE] = next.scriptBlockingMode.name
            prefs[Keys.JS_ENABLED] = next.javascriptEnabled
            prefs[Keys.BLOCK_3P_SCRIPTS] = next.blockThirdPartyScripts
            prefs[Keys.BLOCK_TRACKING_SCRIPTS] = next.blockTrackingScripts
            prefs[Keys.BLOCK_AD_SCRIPTS] = next.blockAdvertisingScripts
            prefs[Keys.RESTRICT_3P_RESOURCES] = next.restrictThirdPartyResources

            prefs[Keys.VIDEO_DETECTION] = next.videoDetectionEnabled
            prefs[Keys.SHOW_DL_INDICATOR] = next.showDownloadIndicator
            prefs[Keys.AUTO_SHOW_MEDIA_PANEL] = next.autoShowMediaPanel
            prefs[Keys.IGNORE_SMALL_MEDIA] = next.ignoreSmallMediaResources
            prefs[Keys.DEDUP_MEDIA] = next.deduplicateMedia

            prefs[Keys.PRIVATE_DEFAULT] = next.privateBrowsingDefault
            prefs[Keys.DO_NOT_TRACK] = next.sendDoNotTrack
        }
    }

    suspend fun resetAdBlockDefaults() {
        update {
            it.copy(
                adBlockEnabled = true,
                blockAdDomains = true,
                blockTrackingDomains = true,
                blockAnalyticsDomains = true,
                blockPopupWindows = true,
                blockMaliciousAdDomains = true,
                filterListsEnabled = true,
                autoUpdateFilterLists = false
            )
        }
    }
}
