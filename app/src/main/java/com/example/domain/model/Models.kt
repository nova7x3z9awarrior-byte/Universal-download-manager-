package com.example.domain.model

import kotlinx.serialization.Serializable

enum class DownloadStatus {
    QUEUED,
    ANALYZING,
    DOWNLOADING,
    PAUSED,
    PROCESSING,
    COMPLETED,
    FAILED,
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
    val detectedAt: Long = System.currentTimeMillis()
)
