package com.example.browser

import android.net.Uri
import android.webkit.MimeTypeMap
import com.example.data.preferences.AppSettings
import com.example.domain.model.DetectedBrowserMedia
import com.example.domain.model.DetectedMediaState
import com.example.domain.model.MediaFormatKind
import com.example.download.DownloadEngine
import com.example.util.UrlValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class BrowserMediaDetector(
    private val downloadEngine: DownloadEngine
) {
    private val detectorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Keyed by tabId -> normalizedUrl -> DetectedBrowserMedia
    private val mediaByTab = ConcurrentHashMap<String, LinkedHashMap<String, DetectedBrowserMedia>>()
    private val pendingProbes = ConcurrentHashMap.newKeySet<String>()

    private val _mediaStateByTab = MutableStateFlow<Map<String, List<DetectedBrowserMedia>>>(emptyMap())
    val mediaStateByTab: StateFlow<Map<String, List<DetectedBrowserMedia>>> = _mediaStateByTab.asStateFlow()

    private val _detectionStatusByTab = MutableStateFlow<Map<String, DetectedMediaState>>(emptyMap())
    val detectionStatusByTab: StateFlow<Map<String, DetectedMediaState>> = _detectionStatusByTab.asStateFlow()

    fun onPageStarted(tabId: String) {
        mediaByTab[tabId] = LinkedHashMap()
        publishTab(tabId, DetectedMediaState.DETECTING)
    }

    fun onPageFinished(tabId: String) {
        val current = mediaByTab[tabId]?.values?.toList().orEmpty()
        val state = if (current.isEmpty()) DetectedMediaState.NO_MEDIA else DetectedMediaState.MEDIA_FOUND
        publishTab(tabId, state)
    }

    fun clearTab(tabId: String) {
        mediaByTab.remove(tabId)
        _mediaStateByTab.value = _mediaStateByTab.value - tabId
        _detectionStatusByTab.value = _detectionStatusByTab.value - tabId
    }

    fun clearAllHistory() {
        mediaByTab.clear()
        _mediaStateByTab.value = emptyMap()
        _detectionStatusByTab.value = emptyMap()
    }

    fun inspectInterceptedResource(
        tabId: String,
        resourceUrl: String,
        pageUrl: String,
        pageTitle: String,
        settings: AppSettings
    ) {
        if (!settings.videoDetectionEnabled) return
        if (!resourceUrl.startsWith("http://", true) && !resourceUrl.startsWith("https://", true)) return

        val lower = resourceUrl.lowercase(Locale.US)
        if (isIgnoredNoiseUrl(lower)) return

        val detectedExt = extractSupportedExtension(lower) ?: return
        val mime = mimeForExtension(detectedExt)
        val kind = classifyKind(mime, detectedExt)

        // Filter tiny HLS/DASH chunk segments (.ts, .m4s) unless manifest itself
        if (lower.contains(".ts?") || lower.endsWith(".ts") || lower.endsWith(".m4s")) return

        val normalizedKey = if (settings.deduplicateMedia) normalizeMediaKey(resourceUrl) else resourceUrl
        val tabMap = mediaByTab.getOrPut(tabId) { LinkedHashMap() }
        if (settings.deduplicateMedia && tabMap.containsKey(normalizedKey)) return

        val probeKey = "$tabId|$normalizedKey"
        if (!pendingProbes.add(probeKey)) return

        detectorScope.launch {
            try {
                val probe = downloadEngine.probeRemoteResource(resourceUrl)
                val finalMime = probe.mimeType?.takeIf { it.isNotBlank() && it != "application/octet-stream" } ?: mime
                val size = probe.contentLength.takeIf { it > 0 }

                if (settings.ignoreSmallMediaResources && size != null && size < MIN_MEDIA_SIZE_BYTES) {
                    return@launch
                }

                val isStreamManifest = detectedExt == "m3u8" || detectedExt == "mpd"
                val fileName = UrlValidator.deriveFileName(
                    url = probe.finalUrl ?: resourceUrl,
                    contentDisposition = probe.contentDisposition,
                    mimeType = finalMime,
                    preferredTitle = pageTitle.takeIf { it.isNotBlank() }
                )

                val item = DetectedBrowserMedia(
                    id = UUID.randomUUID().toString(),
                    url = probe.finalUrl ?: resourceUrl,
                    pageUrl = pageUrl,
                    pageTitle = pageTitle.ifBlank { fileName },
                    fileName = fileName,
                    mimeType = finalMime,
                    kind = kind,
                    contentLengthBytes = size,
                    isDownloadAvailable = !isStreamManifest || finalMime.contains("mpegurl", true),
                    unavailabilityNote = if (isStreamManifest) {
                        "Streaming manifest detected; segment availability depends on server authorization."
                    } else null
                )

                synchronized(tabMap) {
                    if (!settings.deduplicateMedia || !tabMap.containsKey(normalizedKey)) {
                        tabMap[normalizedKey] = item
                    }
                }
                publishTab(tabId, DetectedMediaState.MEDIA_FOUND)
            } finally {
                pendingProbes.remove(probeKey)
            }
        }
    }

    fun registerDirectDownloadEvent(
        tabId: String,
        url: String,
        pageUrl: String,
        pageTitle: String,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long
    ): DetectedBrowserMedia {
        val resolvedMime = mimeType?.takeIf { it.isNotBlank() }
            ?: extractSupportedExtension(url.lowercase(Locale.US))?.let { mimeForExtension(it) }
            ?: "application/octet-stream"
        val fileName = UrlValidator.deriveFileName(url, contentDisposition, resolvedMime, pageTitle.takeIf { it.isNotBlank() })
        val item = DetectedBrowserMedia(
            id = UUID.randomUUID().toString(),
            url = url,
            pageUrl = pageUrl,
            pageTitle = pageTitle.ifBlank { fileName },
            fileName = fileName,
            mimeType = resolvedMime,
            kind = classifyKind(resolvedMime, fileName.substringAfterLast('.', "")),
            contentLengthBytes = contentLength.takeIf { it > 0 },
            isDownloadAvailable = true
        )
        val tabMap = mediaByTab.getOrPut(tabId) { LinkedHashMap() }
        synchronized(tabMap) {
            tabMap[normalizeMediaKey(url)] = item
        }
        publishTab(tabId, DetectedMediaState.MEDIA_FOUND)
        return item
    }

    private fun publishTab(tabId: String, status: DetectedMediaState) {
        val list = mediaByTab[tabId]?.let { synchronized(it) { it.values.toList() } }.orEmpty()
        _mediaStateByTab.value = _mediaStateByTab.value + (tabId to list)
        _detectionStatusByTab.value = _detectionStatusByTab.value + (tabId to status)
    }

    private fun normalizeMediaKey(url: String): String {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return url
        return "${uri.scheme}://${uri.host}${uri.path}"
    }

    private fun extractSupportedExtension(lowerUrl: String): String? {
        val cleanPath = lowerUrl.substringBefore('?').substringBefore('#')
        val ext = cleanPath.substringAfterLast('.', "")
        return if (ext in SUPPORTED_MEDIA_EXTENSIONS) ext else null
    }

    private fun mimeForExtension(ext: String): String {
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "m3u8" -> "application/vnd.apple.mpegurl"
            "mpd" -> "application/dash+xml"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    private fun classifyKind(mime: String, ext: String): MediaFormatKind = when {
        mime.startsWith("video/") || ext in setOf("mp4", "webm", "m4v", "mov", "m3u8", "mpd") ->
            MediaFormatKind.VIDEO_WITH_AUDIO
        mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "aac", "wav", "ogg") ->
            MediaFormatKind.AUDIO_ONLY
        else -> MediaFormatKind.OTHER
    }

    private fun isIgnoredNoiseUrl(lowerUrl: String): Boolean {
        return lowerUrl.contains("doubleclick") ||
            lowerUrl.contains("googlesyndication") ||
            lowerUrl.contains("analytics") ||
            lowerUrl.contains("pixel") ||
            lowerUrl.contains("beacon") ||
            lowerUrl.endsWith(".js") ||
            lowerUrl.endsWith(".css") ||
            lowerUrl.endsWith(".woff2") ||
            lowerUrl.endsWith(".woff") ||
            lowerUrl.endsWith(".ttf") ||
            lowerUrl.endsWith(".png") ||
            lowerUrl.endsWith(".jpg") ||
            lowerUrl.endsWith(".jpeg") ||
            lowerUrl.endsWith(".svg") ||
            lowerUrl.endsWith(".webp") ||
            lowerUrl.endsWith(".ico")
    }

    companion object {
        private const val MIN_MEDIA_SIZE_BYTES = 150L * 1024L
        private val SUPPORTED_MEDIA_EXTENSIONS = setOf(
            "mp4", "webm", "m4v", "mov",
            "mp3", "m4a", "aac", "wav", "ogg",
            "m3u8", "mpd"
        )
    }
}
