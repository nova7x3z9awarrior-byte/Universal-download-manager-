package com.example.domain.model

import kotlinx.serialization.Serializable

enum class DownloadStatus {
    QUEUED,
    ANALYZING,
    DOWNLOADING,
    PAUSED,
    INCOMPLETE,
    PROCESSING,
    COMPLETED,
    FAILED,
    EXPIRED,
    CANCELED
}

enum class MediaFormatKind {
    VIDEO_WITH_AUDIO,
    VIDEO_ONLY,
    AUDIO_ONLY,
    SUBTITLE,
    DOCUMENT,
    ARCHIVE,
    IMAGE,
    OTHER
}

@Serializable
data class MediaFormatOption(
    val id: String,
    val label: String,
    val container: String,
    val mimeType: String,
    val downloadUrl: String,
    val kind: MediaFormatKind,
    val resolution: String? = null,
    val bitrateKbps: Int? = null,
    val fps: Int? = null,
    val codec: String? = null,
    val estimatedSizeBytes: Long? = null,
    val audioLanguage: String? = null,
    val requiresMergeWithAudioUrl: String? = null,
    val isAuthorized: Boolean = true
)

@Serializable
data class SubtitleOption(
    val id: String,
    val languageCode: String,
    val languageLabel: String,
    val format: String,
    val url: String? = null,
    val isEmbedded: Boolean = false
)

data class MediaInfo(
    val id: String,
    val sourceUrl: String,
    val title: String,
    val platform: String,
    val thumbnailUrl: String? = null,
    val durationMs: Long = 0L,
    val isAvailable: Boolean = true,
    val unavailabilityReason: String? = null,
    val expiresAt: Long? = null,
    val supportsRange: Boolean = false,
    val formats: List<MediaFormatOption> = emptyList(),
    val subtitles: List<SubtitleOption> = emptyList()
)

enum class SearchEngine(val label: String, val searchUrlTemplate: String) {
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s"),
    STARTPAGE("Startpage", "https://www.startpage.com/do/search?q=%s"),
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s")
}

enum class ScriptBlockingMode(val label: String, val description: String) {
    NORMAL(
        "Normal Mode",
        "JavaScript enabled with known ad and tracking scripts filtered."
    ),
    STRICT(
        "Strict Mode",
        "Blocks third-party scripts and trackers aggressively. Some interactive sites may break."
    ),
    CUSTOM(
        "Custom Mode",
        "Configure individual JavaScript and third-party resource controls."
    )
}

enum class DetectedMediaState {
    NO_MEDIA,
    DETECTING,
    MEDIA_FOUND,
    UNAVAILABLE
}

data class MediaVariantChoice(
    val id: String,
    val url: String,
    val resolution: String? = null,
    val qualityLabel: String = "Default",
    val bandwidthBps: Long = 0L,
    val mimeType: String? = null,
    val audioTrackUrl: String? = null
)

data class DetectedBrowserMedia(
    val id: String,
    val url: String,
    val pageUrl: String,
    val pageTitle: String,
    val fileName: String,
    val mimeType: String,
    val kind: MediaFormatKind,
    val resolution: String? = null,
    val durationMs: Long? = null,
    val contentLengthBytes: Long? = null,
    val thumbnailUrl: String? = null,
    val isDownloadAvailable: Boolean = true,
    val unavailabilityNote: String? = null,
    val detectedAt: Long = System.currentTimeMillis(),
    val segmentCount: Int? = null,
    val isTsOrHls: Boolean = false,
    val subVariants: List<String> = emptyList(),
    val variants: List<MediaVariantChoice> = emptyList(),
    val sourceTypeLabel: String = "HTTP",
    val audioTrackUrl: String? = null,
    val requestHeadersJson: String? = null,
    val isEncrypted: Boolean = false,
    val isSegmentedChunk: Boolean = false,
    val hasEmbeddedAudio: Boolean = true
)

@Serializable
data class PersistedTabState(
    val id: String,
    val title: String,
    val url: String,
    val isPrivate: Boolean = false,
    val isLoaded: Boolean = false,
    val urlStack: List<String> = emptyList(),
    val orderIndex: Int = 0
)

enum class BrowserMenuItemId(val defaultLabel: String) {
    NEW_TAB("New Tab"),
    INCOGNITO("Incognito"),
    BOOKMARKS("Bookmarks"),
    HISTORY("History"),
    DOWNLOADS("Downloads"),
    PAGE_RESOURCES("Page resources"),
    CAPTURE_MEDIA("Capture audio/video"),
    AD_BLOCKING("Ad blocking"),
    DISABLE_AD_BLOCK_SITE("Disable ad blocking for current website"),
    POPUP_SETTINGS("Popup settings"),
    WEBSITE_GRABBER("Website Grabber"),
    BATCH_DOWNLOADING("Batch downloading"),
    DESKTOP_MODE("Desktop mode"),
    RELOAD("Reload"),
    PRIVACY_SETTINGS("Privacy settings"),
    CLEAR_BROWSING_DATA("Clear browsing data"),
    SETTINGS("Settings");

    companion object {
        val defaultOrder: List<BrowserMenuItemId> = entries.toList()

        fun parseOrderCsv(csv: String): List<BrowserMenuItemId> {
            if (csv.isBlank()) return defaultOrder
            val parsed = csv.split(',')
                .mapNotNull { token -> runCatching { valueOf(token.trim()) }.getOrNull() }
                .distinct()
            val missing = defaultOrder.filter { it !in parsed }
            return parsed + missing
        }

        fun toOrderCsv(items: List<BrowserMenuItemId>): String = items.joinToString(",") { it.name }
    }
}

data class PopupAlertEvent(
    val id: String,
    val sourceUrl: String,
    val destinationUrl: String,
    val timestamp: Long = System.currentTimeMillis(),
    val actionTaken: String? = null
)

enum class MediaDetectionFilter(val label: String) {
    ALL("All"),
    VIDEO("Video"),
    AUDIO("Audio"),
    SUBTITLES("Subtitles"),
    OTHER("Other")
}

enum class MediaSortMode(val label: String) {
    SIZE_DESC("Size: Largest First"),
    SIZE_ASC("Size: Smallest First"),
    DEFAULT("Detected Order"),
    FILENAME("Filename"),
    TYPE("Type"),
    RESOLUTION("Resolution")
}

enum class BackButtonBehavior(val label: String, val description: String) {
    PREVIOUS_TAB_THEN_EXIT(
        "Navigate Back → Previous Tab → Exit",
        "Navigates page history, switches to the previous tab, then exits on the final tab."
    ),
    PREVIOUS_TAB_THEN_HOME(
        "Navigate Back → Previous Tab → Browser Home",
        "Navigates page history, switches to the previous tab, then opens Homepage on the final tab."
    ),
    ASK_BEFORE_EXIT(
        "Navigate Back → Ask Before Exit",
        "Navigates page history, switches to the previous tab, then asks before exiting."
    )
}

enum class ThemeMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("System Default")
}

enum class AccentColorOption(
    val label: String,
    val primaryHex: Long,
    val pressedHex: Long,
    val lightContainerHex: Long,
    val darkContainerHex: Long
) {
    BLUE("Electric Blue", 0xFF2196F3, 0xFF1976D2, 0xFFE3F2FD, 0xFF0B2239),
    TEAL("Teal", 0xFF009688, 0xFF00796B, 0xFFE0F2F1, 0xFF0A2926),
    EMERALD("Emerald", 0xFF10B981, 0xFF059669, 0xFFD1FAE5, 0xFF08291E),
    INDIGO("Indigo", 0xFF3F51B5, 0xFF303F9F, 0xFFE8EAF6, 0xFF12183B),
    ORANGE("Amber Orange", 0xFFF57C00, 0xFFE65100, 0xFFFFF3E0, 0xFF331C06),
    CRIMSON("Crimson", 0xFFE53935, 0xFFC62828, 0xFFFFEBEE, 0xFF331012)
}

data class HlsVariantInfo(
    val url: String,
    val bandwidthBps: Long = 0L,
    val resolution: String? = null,
    val formattedResolution: String? = null,
    val codecs: String? = null,
    val label: String = "Stream",
    val audioGroupId: String? = null,
    val audioTrackUrl: String? = null
)

data class HlsRenditionInfo(
    val type: String, // AUDIO or SUBTITLES
    val groupId: String,
    val name: String,
    val language: String? = null,
    val uri: String? = null,
    val isDefault: Boolean = false
)

data class HlsManifestInfo(
    val masterUrl: String,
    val isMasterPlaylist: Boolean = false,
    val hasEncryption: Boolean = false,
    val encryptionMethod: String? = null,
    val variants: List<HlsVariantInfo> = emptyList(),
    val renditions: List<HlsRenditionInfo> = emptyList(),
    val segmentUrls: List<String> = emptyList(),
    val totalDurationMs: Long = 0L,
    val initSegmentUrl: String? = null
)

data class DashRepresentationInfo(
    val id: String,
    val mimeType: String,
    val codecs: String? = null,
    val bandwidthBps: Long = 0L,
    val width: Int? = null,
    val height: Int? = null,
    val baseUrl: String? = null,
    val isAudioOnly: Boolean = false,
    val language: String? = null,
    val segmentUrls: List<String> = emptyList(),
    val initSegmentUrl: String? = null
)

data class DashManifestInfo(
    val manifestUrl: String,
    val durationMs: Long = 0L,
    val hasContentProtection: Boolean = false,
    val representations: List<DashRepresentationInfo> = emptyList(),
    val audioRepresentations: List<DashRepresentationInfo> = emptyList()
)
