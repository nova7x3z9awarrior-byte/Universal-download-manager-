package com.example.browser

import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import com.example.data.preferences.AppSettings
import com.example.domain.model.DetectedBrowserMedia
import com.example.domain.model.DetectedMediaState
import com.example.domain.model.MediaFormatKind
import com.example.domain.model.MediaVariantChoice
import com.example.download.DownloadEngine
import com.example.media.ManifestParsers
import com.example.util.UrlValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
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

    fun removeItem(tabId: String, itemId: String) {
        val tabMap = mediaByTab[tabId] ?: return
        synchronized(tabMap) {
            val keyToRemove = tabMap.entries.firstOrNull { it.value.id == itemId }?.key
            if (keyToRemove != null) tabMap.remove(keyToRemove)
        }
        val current = mediaByTab[tabId]?.values?.toList().orEmpty()
        publishTab(tabId, if (current.isEmpty()) DetectedMediaState.NO_MEDIA else DetectedMediaState.MEDIA_FOUND)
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
        settings: AppSettings,
        acceptHeader: String = "",
        userAgent: String? = null
    ) {
        if (!settings.videoDetectionEnabled) return
        if (!resourceUrl.startsWith("http://", true) && !resourceUrl.startsWith("https://", true)) return

        val lower = resourceUrl.lowercase(Locale.US)
        if (isIgnoredNoiseUrl(lower)) return

        // Never surface individual HLS/DASH stream chunks as standalone complete videos
        if (isStreamSegmentChunk(lower)) return

        val detectedExt = extractSupportedExtensionOrHint(lower, acceptHeader) ?: return
        val mime = mimeForExtension(detectedExt)
        val kind = classifyKind(mime, detectedExt)

        val normalizedKey = if (settings.deduplicateMedia) normalizeMediaKey(resourceUrl) else resourceUrl
        val tabMap = mediaByTab.getOrPut(tabId) { LinkedHashMap() }
        if (settings.deduplicateMedia && tabMap.containsKey(normalizedKey)) return

        val probeKey = "$tabId|$normalizedKey"
        if (!pendingProbes.add(probeKey)) return

        detectorScope.launch {
            try {
                val cookies = safeGetCookieHeader(resourceUrl, pageUrl)
                val headersJson = buildHeadersJson(pageUrl, cookies, userAgent)
                val probe = downloadEngine.probeRemoteResource(
                    url = resourceUrl,
                    refererUrl = pageUrl.takeIf { it.isNotBlank() },
                    customHeadersJson = headersJson
                )
                val finalMime = probe.mimeType?.takeIf { it.isNotBlank() && it != "application/octet-stream" } ?: mime
                val size = probe.contentLength.takeIf { it > 0 }

                val targetUrl = probe.finalUrl ?: resourceUrl
                val isHls = detectedExt == "m3u8" || finalMime.contains("mpegurl", true)
                val isDash = detectedExt == "mpd" || finalMime.contains("dash+xml", true)
                val isTs = detectedExt == "ts"

                if (!isHls && !isDash &&
                    kind != MediaFormatKind.SUBTITLE &&
                    !finalMime.startsWith("video/", true) &&
                    !finalMime.startsWith("audio/", true) &&
                    extractSupportedExtension(targetUrl.lowercase(Locale.US)) == null
                ) {
                    return@launch
                }

                if (settings.ignoreSmallMediaResources &&
                    kind != MediaFormatKind.SUBTITLE &&
                    !isHls && !isDash &&
                    size != null && size < MIN_MEDIA_SIZE_BYTES
                ) {
                    return@launch
                }

                var segmentCount: Int? = null
                var resolution: String? = null
                var durationMs: Long? = null
                var estimatedBytes: Long? = size
                var subVariants: List<String> = emptyList()
                var variants: List<MediaVariantChoice> = emptyList()
                var audioTrackUrl: String? = null
                var available = true
                var isEncrypted = false
                var note: String? = null
                var hasEmbeddedAudio = true

                if (isHls) {
                    val manifestText = fetchManifestText(targetUrl, pageUrl, cookies, userAgent)
                    if (manifestText != null) {
                        val parsed = ManifestParsers.parseHlsPlaylist(targetUrl, manifestText)
                        if (parsed.hasEncryption) {
                            available = false
                            isEncrypted = true
                            note = "Encrypted HLS stream (${parsed.encryptionMethod ?: "protected"}) requires server decryption keys."
                        }
                        if (parsed.isMasterPlaylist) {
                            variants = parsed.variants.mapIndexed { idx, v ->
                                val normRes = v.formattedResolution ?: UrlValidator.normalizeResolutionLabel(v.resolution)
                                val qLabel = normRes ?: (if (v.bandwidthBps > 0) "${v.bandwidthBps / 1000} kbps" else "Variant ${idx + 1}")
                                MediaVariantChoice(
                                    id = "hls_$idx",
                                    url = v.url,
                                    resolution = normRes,
                                    qualityLabel = qLabel,
                                    bandwidthBps = v.bandwidthBps,
                                    mimeType = "application/vnd.apple.mpegurl",
                                    audioTrackUrl = v.audioTrackUrl
                                )
                            }
                            subVariants = variants.map { it.qualityLabel }
                            val primaryVariant = parsed.variants.firstOrNull()
                            resolution = variants.firstOrNull { it.resolution != null }?.resolution
                            audioTrackUrl = primaryVariant?.audioTrackUrl

                            // Probe top variant playlist to retrieve segment count & duration for accurate UI preview
                            if (primaryVariant != null) {
                                val varText = fetchManifestText(primaryVariant.url, pageUrl, cookies, userAgent)
                                if (varText != null) {
                                    val varParsed = ManifestParsers.parseHlsPlaylist(primaryVariant.url, varText)
                                    segmentCount = varParsed.segmentUrls.size.takeIf { it > 0 }
                                    durationMs = varParsed.totalDurationMs.takeIf { it > 0 }
                                    if (varParsed.hasEncryption) {
                                        available = false
                                        isEncrypted = true
                                        note = "Encrypted HLS stream (${varParsed.encryptionMethod ?: "protected"}) requires server keys."
                                    }
                                    if (estimatedBytes == null && primaryVariant.bandwidthBps > 0 && durationMs != null) {
                                        estimatedBytes = (primaryVariant.bandwidthBps * durationMs) / 8000L
                                    }
                                }
                            }
                        } else {
                            segmentCount = parsed.segmentUrls.size.takeIf { it > 0 }
                            durationMs = parsed.totalDurationMs.takeIf { it > 0 }
                        }
                    }
                } else if (isDash) {
                    val xmlText = fetchManifestText(targetUrl, pageUrl, cookies, userAgent)
                    if (xmlText != null) {
                        val parsed = ManifestParsers.parseDashManifest(targetUrl, xmlText)
                        if (parsed.hasContentProtection) {
                            available = false
                            isEncrypted = true
                            note = "DRM-protected MPEG-DASH stream cannot be downloaded."
                        }
                        durationMs = parsed.durationMs.takeIf { it > 0 }
                        val videoReps = parsed.representations.filter {
                            !it.isAudioOnly && (it.mimeType.startsWith("video/", true) || (it.width != null && it.height != null))
                        }
                        val bestAudio = parsed.audioRepresentations.firstOrNull()
                        audioTrackUrl = bestAudio?.baseUrl
                        if (videoReps.isNotEmpty() && bestAudio == null) {
                            // Some DASH manifests only carry video AdaptationSets without audio muxed
                            hasEmbeddedAudio = videoReps.any { it.codecs?.contains("mp4a", true) == true }
                        }
                        variants = videoReps.mapIndexed { idx, rep ->
                            val normRes = UrlValidator.formatResolutionWithQuality(rep.width, rep.height)
                            val qLabel = normRes ?: (if (rep.bandwidthBps > 0) "${rep.bandwidthBps / 1000} kbps" else "Track ${idx + 1}")
                            MediaVariantChoice(
                                id = rep.id,
                                url = rep.baseUrl ?: targetUrl,
                                resolution = normRes,
                                qualityLabel = qLabel,
                                bandwidthBps = rep.bandwidthBps,
                                mimeType = rep.mimeType,
                                audioTrackUrl = bestAudio?.baseUrl
                            )
                        }
                        resolution = variants.firstOrNull { it.resolution != null }?.resolution
                        subVariants = variants.map { it.qualityLabel }.distinct()
                        val topRep = videoReps.firstOrNull()
                        if (estimatedBytes == null && topRep != null && topRep.bandwidthBps > 0 && durationMs != null) {
                            estimatedBytes = (topRep.bandwidthBps * durationMs) / 8000L
                        }
                        if (segmentCount == null) {
                            segmentCount = topRep?.segmentUrls?.size?.takeIf { it > 0 }
                        }
                    }
                }

                val fileName = UrlValidator.deriveFileName(
                    url = targetUrl,
                    contentDisposition = probe.contentDisposition,
                    mimeType = finalMime,
                    preferredTitle = pageTitle.takeIf { it.isNotBlank() }
                )

                val item = DetectedBrowserMedia(
                    id = UUID.randomUUID().toString(),
                    url = targetUrl,
                    pageUrl = pageUrl,
                    pageTitle = pageTitle.ifBlank { fileName },
                    fileName = fileName,
                    mimeType = finalMime,
                    kind = kind,
                    resolution = resolution,
                    durationMs = durationMs,
                    contentLengthBytes = estimatedBytes,
                    isDownloadAvailable = available,
                    unavailabilityNote = note,
                    segmentCount = segmentCount,
                    isTsOrHls = isHls || isTs,
                    subVariants = subVariants,
                    variants = variants,
                    sourceTypeLabel = when {
                        isHls -> "HLS"
                        isDash -> "DASH"
                        isTs -> "TS"
                        kind == MediaFormatKind.SUBTITLE -> "SUB"
                        kind == MediaFormatKind.AUDIO_ONLY -> "AUDIO"
                        else -> detectedExt.uppercase(Locale.US)
                    },
                    audioTrackUrl = audioTrackUrl,
                    requestHeadersJson = headersJson,
                    isEncrypted = isEncrypted,
                    hasEmbeddedAudio = hasEmbeddedAudio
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

    fun registerDomMediaJson(
        tabId: String,
        pageUrl: String,
        pageTitle: String,
        jsonArrayRaw: String,
        settings: AppSettings,
        userAgent: String? = null
    ) {
        if (!settings.videoDetectionEnabled) return
        val cleaned = jsonArrayRaw.trim().removeSurrounding("\"")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
        if (!cleaned.startsWith("[")) return

        runCatching {
            val arr = JSONArray(cleaned)
            val tabMap = mediaByTab.getOrPut(tabId) { LinkedHashMap() }
            var added = false
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val src = obj.optString("src").trim()
                if (!src.startsWith("http://", true) && !src.startsWith("https://", true)) continue
                if (isStreamSegmentChunk(src.lowercase(Locale.US))) continue
                val typeHint = obj.optString("type").trim()
                val tag = obj.optString("tag").trim().lowercase(Locale.US)
                val durationSec = obj.optDouble("duration", -1.0)
                val width = obj.optInt("width", 0)
                val height = obj.optInt("height", 0)

                val ext = extractSupportedExtensionOrHint(src.lowercase(Locale.US), typeHint)
                    ?: when (tag) {
                        "video" -> "mp4"
                        "audio" -> "mp3"
                        "track" -> "vtt"
                        else -> "mp4"
                    }
                val mime = typeHint.ifBlank { mimeForExtension(ext) }
                val kind = if (tag == "track") MediaFormatKind.SUBTITLE else classifyKind(mime, ext)
                val normalizedKey = if (settings.deduplicateMedia) normalizeMediaKey(src) else src
                val cookies = safeGetCookieHeader(src, pageUrl)
                val headersJson = buildHeadersJson(pageUrl, cookies, userAgent)

                synchronized(tabMap) {
                    val existing = tabMap[normalizedKey]
                    val fileName = UrlValidator.deriveFileName(src, null, mime, pageTitle.takeIf { it.isNotBlank() })
                    val resolution = UrlValidator.formatResolutionWithQuality(width, height) ?: existing?.resolution
                    val durMs = if (durationSec > 0.0 && !durationSec.isNaN()) (durationSec * 1000.0).toLong() else existing?.durationMs
                    if (existing != null) {
                        // Enrich metadata from DOM if network interceptor saw URL first without resolution/duration
                        if (existing.resolution == null && resolution != null || existing.durationMs == null && durMs != null) {
                            tabMap[normalizedKey] = existing.copy(
                                resolution = resolution,
                                durationMs = durMs
                            )
                            added = true
                        }
                        return@synchronized
                    }
                    tabMap[normalizedKey] = DetectedBrowserMedia(
                        id = UUID.randomUUID().toString(),
                        url = src,
                        pageUrl = pageUrl,
                        pageTitle = pageTitle.ifBlank { fileName },
                        fileName = fileName,
                        mimeType = mime,
                        kind = kind,
                        resolution = resolution,
                        durationMs = durMs,
                        contentLengthBytes = null,
                        isDownloadAvailable = true,
                        isTsOrHls = ext == "m3u8" || ext == "ts",
                        sourceTypeLabel = "HTML5",
                        requestHeadersJson = headersJson
                    )
                    added = true
                }
            }
            if (added) publishTab(tabId, DetectedMediaState.MEDIA_FOUND)
        }
    }

    fun registerDirectDownloadEvent(
        tabId: String,
        url: String,
        pageUrl: String,
        pageTitle: String,
        contentDisposition: String?,
        mimeType: String?,
        contentLength: Long,
        userAgent: String? = null
    ): DetectedBrowserMedia {
        val ext = extractSupportedExtension(url.lowercase(Locale.US)) ?: ""
        val resolvedMime = mimeType?.takeIf { it.isNotBlank() }
            ?: ext.takeIf { it.isNotBlank() }?.let { mimeForExtension(it) }
            ?: "application/octet-stream"
        val fileName = UrlValidator.deriveFileName(url, contentDisposition, resolvedMime, pageTitle.takeIf { it.isNotBlank() })
        val finalExt = fileName.substringAfterLast('.', ext).lowercase(Locale.US)
        val cookies = safeGetCookieHeader(url, pageUrl)
        val headersJson = buildHeadersJson(pageUrl, cookies, userAgent)
        val item = DetectedBrowserMedia(
            id = UUID.randomUUID().toString(),
            url = url,
            pageUrl = pageUrl,
            pageTitle = pageTitle.ifBlank { fileName },
            fileName = fileName,
            mimeType = resolvedMime,
            kind = classifyKind(resolvedMime, finalExt),
            contentLengthBytes = contentLength.takeIf { it > 0 },
            isDownloadAvailable = true,
            isTsOrHls = finalExt == "m3u8" || finalExt == "ts",
            sourceTypeLabel = finalExt.uppercase(Locale.US).ifBlank { "FILE" },
            requestHeadersJson = headersJson
        )
        val tabMap = mediaByTab.getOrPut(tabId) { LinkedHashMap() }
        synchronized(tabMap) {
            tabMap[normalizeMediaKey(url)] = item
        }
        publishTab(tabId, DetectedMediaState.MEDIA_FOUND)
        return item
    }

    private fun fetchManifestText(
        url: String,
        refererUrl: String?,
        cookieHeader: String?,
        userAgent: String?
    ): String? {
        return runCatching {
            val req = Request.Builder().url(url).apply {
                if (!refererUrl.isNullOrBlank()) header("Referer", refererUrl)
                if (!cookieHeader.isNullOrBlank()) header("Cookie", cookieHeader)
                if (!userAgent.isNullOrBlank()) header("User-Agent", userAgent)
            }.build()
            downloadEngine.okHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    private fun safeGetCookieHeader(url: String, pageUrl: String?): String? {
        return runCatching {
            val cm = CookieManager.getInstance()
            val uCookie = cm.getCookie(url)
            val pCookie = pageUrl?.let { cm.getCookie(it) }
            listOfNotNull(uCookie?.takeIf { it.isNotBlank() }, pCookie?.takeIf { it.isNotBlank() })
                .distinct()
                .joinToString("; ")
                .takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun buildHeadersJson(pageUrl: String?, cookie: String?, userAgent: String?): String? {
        val obj = JSONObject()
        if (!pageUrl.isNullOrBlank()) obj.put("Referer", pageUrl)
        if (!cookie.isNullOrBlank()) obj.put("Cookie", cookie)
        if (!userAgent.isNullOrBlank()) obj.put("User-Agent", userAgent)
        return if (obj.length() > 0) obj.toString() else null
    }

    private fun publishTab(tabId: String, status: DetectedMediaState) {
        val list = mediaByTab[tabId]?.let { synchronized(it) { it.values.toList() } }.orEmpty()
        _mediaStateByTab.value = _mediaStateByTab.value + (tabId to list)
        _detectionStatusByTab.value = _detectionStatusByTab.value + (tabId to status)
    }

    private fun normalizeMediaKey(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        return "${uri.scheme}://${uri.host}${uri.path}"
    }

    private fun isStreamSegmentChunk(lowerUrl: String): Boolean {
        val cleanPath = lowerUrl.substringBefore('?').substringBefore('#')
        if (cleanPath.endsWith(".m4s") || cleanPath.endsWith(".cmfv") || cleanPath.endsWith(".cmfa")) return true
        if (cleanPath.endsWith(".ts")) {
            val fileName = cleanPath.substringAfterLast('/')
            return fileName.contains("seg") ||
                fileName.contains("chunk") ||
                fileName.contains("frag") ||
                Regex("""^(?:part|index|media|video|audio)?[_-]?\d{1,6}\.ts$""").matches(fileName)
        }
        return false
    }

    private fun extractSupportedExtensionOrHint(lowerUrl: String, acceptHeader: String): String? {
        extractSupportedExtension(lowerUrl)?.let { return it }
        if (lowerUrl.contains("mime=video/mp4") || lowerUrl.contains("format=mp4")) return "mp4"
        if (lowerUrl.contains("mime=video/webm") || lowerUrl.contains("format=webm")) return "webm"
        if (lowerUrl.contains("mime=audio/mp4") || lowerUrl.contains("format=m4a")) return "m4a"
        if (lowerUrl.contains(".m3u8?") || lowerUrl.contains("format=m3u8")) return "m3u8"
        if (lowerUrl.contains(".mpd?") || lowerUrl.contains("format=mpd")) return "mpd"
        val acceptLower = acceptHeader.lowercase(Locale.US)
        return when {
            acceptLower.contains("application/vnd.apple.mpegurl") || acceptLower.contains("application/x-mpegurl") -> "m3u8"
            acceptLower.contains("application/dash+xml") -> "mpd"
            acceptLower.startsWith("video/mp4") -> "mp4"
            acceptLower.startsWith("video/webm") -> "webm"
            acceptLower.startsWith("audio/mpeg") -> "mp3"
            acceptLower.startsWith("audio/mp4") -> "m4a"
            else -> null
        }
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
            "ts" -> "video/mp2t"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "srt" -> "application/x-subrip"
            "vtt" -> "text/vtt"
            "m3u8" -> "application/vnd.apple.mpegurl"
            "mpd" -> "application/dash+xml"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    private fun classifyKind(mime: String, ext: String): MediaFormatKind = when {
        ext in setOf("srt", "vtt") || mime.contains("vtt") || mime.contains("subrip") ->
            MediaFormatKind.SUBTITLE
        mime.startsWith("video/") || ext in setOf("mp4", "webm", "m4v", "mov", "m3u8", "mpd", "ts") ->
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
        private const val MIN_MEDIA_SIZE_BYTES = 120L * 1024L
        private val SUPPORTED_MEDIA_EXTENSIONS = setOf(
            "mp4", "webm", "m4v", "mov", "ts",
            "mp3", "m4a", "aac", "wav", "ogg",
            "srt", "vtt",
            "m3u8", "mpd"
        )
    }
}
