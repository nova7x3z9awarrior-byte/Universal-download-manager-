package com.example.browser

import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import com.example.data.preferences.AppSettings
import com.example.domain.model.DetectedBrowserMedia
import com.example.domain.model.DetectedMediaState
import com.example.domain.model.MediaFormatKind
import com.example.domain.model.MediaSortMode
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class BrowserMediaDetector(
    private val downloadEngine: DownloadEngine
) {
    private val detectorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val probeSemaphore = Semaphore(MAX_CONCURRENT_PROBES)

    // Keyed by tabId -> normalizedUrl -> DetectedBrowserMedia
    private val mediaByTab = ConcurrentHashMap<String, LinkedHashMap<String, DetectedBrowserMedia>>()
    private val pendingProbes = ConcurrentHashMap.newKeySet<String>()
    private val tabGenerations = ConcurrentHashMap<String, AtomicLong>()
    private val scannedDomUrlsByTab = ConcurrentHashMap<String, MutableSet<String>>()

    private val _mediaStateByTab = MutableStateFlow<Map<String, List<DetectedBrowserMedia>>>(emptyMap())
    val mediaStateByTab: StateFlow<Map<String, List<DetectedBrowserMedia>>> = _mediaStateByTab.asStateFlow()

    private val _detectionStatusByTab = MutableStateFlow<Map<String, DetectedMediaState>>(emptyMap())
    val detectionStatusByTab: StateFlow<Map<String, DetectedMediaState>> = _detectionStatusByTab.asStateFlow()

    private fun generationFor(tabId: String): AtomicLong {
        return tabGenerations.getOrPut(tabId) { AtomicLong(0L) }
    }

    fun onPageStarted(tabId: String) {
        generationFor(tabId).incrementAndGet()
        mediaByTab[tabId] = LinkedHashMap()
        scannedDomUrlsByTab[tabId] = ConcurrentHashMap.newKeySet()
        publishTab(tabId, DetectedMediaState.DETECTING)
    }

    fun onPageFinished(tabId: String) {
        val current = mediaByTab[tabId]?.let { synchronized(it) { it.values.toList() } }.orEmpty()
        val state = if (current.isEmpty()) DetectedMediaState.NO_MEDIA else DetectedMediaState.MEDIA_FOUND
        publishTab(tabId, state)
    }

    fun clearTab(tabId: String) {
        generationFor(tabId).incrementAndGet()
        mediaByTab.remove(tabId)
        scannedDomUrlsByTab.remove(tabId)
        _mediaStateByTab.value = _mediaStateByTab.value - tabId
        _detectionStatusByTab.value = _detectionStatusByTab.value - tabId
    }

    fun removeItem(tabId: String, itemId: String) {
        val tabMap = mediaByTab[tabId] ?: return
        synchronized(tabMap) {
            val keyToRemove = tabMap.entries.firstOrNull { it.value.id == itemId }?.key
            if (keyToRemove != null) tabMap.remove(keyToRemove)
        }
        val current = mediaByTab[tabId]?.let { synchronized(it) { it.values.toList() } }.orEmpty()
        publishTab(tabId, if (current.isEmpty()) DetectedMediaState.NO_MEDIA else DetectedMediaState.MEDIA_FOUND)
    }

    fun clearAllHistory() {
        tabGenerations.values.forEach { it.incrementAndGet() }
        mediaByTab.clear()
        scannedDomUrlsByTab.clear()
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
        if (settings.adBlockEnabled && isLikelyAdMediaUrl(lower, pageUrl)) return

        // Never surface individual HLS/DASH stream chunks as standalone complete videos
        if (isStreamSegmentChunk(lower)) return

        val detectedExt = extractSupportedExtensionOrHint(lower, acceptHeader) ?: return
        val mime = mimeForExtension(detectedExt)
        val kind = classifyKind(mime, detectedExt)

        val normalizedKey = if (settings.deduplicateMedia) normalizeMediaKey(resourceUrl) else resourceUrl
        val tabMap = mediaByTab.getOrPut(tabId) { LinkedHashMap() }
        if (settings.deduplicateMedia && synchronized(tabMap) { tabMap.containsKey(normalizedKey) }) return

        val pageGeneration = generationFor(tabId).get()
        val probeKey = "$tabId|$pageGeneration|$normalizedKey"
        if (!pendingProbes.add(probeKey)) return

        detectorScope.launch {
            try {
                probeSemaphore.withPermit {
                    if (generationFor(tabId).get() != pageGeneration) return@withPermit

                    val cookies = safeGetCookieHeader(resourceUrl, pageUrl)
                    val headersJson = buildHeadersJson(pageUrl, cookies, userAgent)
                    val probe = downloadEngine.probeRemoteResource(
                        url = resourceUrl,
                        refererUrl = pageUrl.takeIf { it.isNotBlank() },
                        customHeadersJson = headersJson
                    )
                    if (generationFor(tabId).get() != pageGeneration) return@withPermit

                    val finalMime = probe.mimeType?.takeIf {
                        it.isNotBlank() && it != "application/octet-stream"
                    } ?: mime
                    val size = probe.contentLength.takeIf { it > 0 }

                    val targetUrl = probe.finalUrl ?: resourceUrl
                    val targetLower = targetUrl.lowercase(Locale.US)
                    if (isIgnoredNoiseUrl(targetLower)) return@withPermit
                    if (settings.adBlockEnabled && isLikelyAdMediaUrl(targetLower, pageUrl)) return@withPermit

                    val isHls = detectedExt == "m3u8" || finalMime.contains("mpegurl", true)
                    val isDash = detectedExt == "mpd" || finalMime.contains("dash+xml", true)
                    val isTs = detectedExt == "ts"

                    if (!isVerifiedDownloadableMime(finalMime, targetLower, kind, isHls, isDash)) {
                        return@withPermit
                    }

                    if (settings.ignoreSmallMediaResources &&
                        kind != MediaFormatKind.SUBTITLE &&
                        !isHls && !isDash &&
                        size != null && size < MIN_MEDIA_SIZE_BYTES
                    ) {
                        return@withPermit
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
                        if (generationFor(tabId).get() != pageGeneration) return@withPermit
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
                        if (generationFor(tabId).get() != pageGeneration) return@withPermit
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

                    if (generationFor(tabId).get() != pageGeneration) return@withPermit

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
                        if (generationFor(tabId).get() != pageGeneration) return@withPermit
                        if (!settings.deduplicateMedia || !tabMap.containsKey(normalizedKey)) {
                            tabMap[normalizedKey] = item
                        }
                    }
                    publishTab(tabId, DetectedMediaState.MEDIA_FOUND)
                }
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

        val pageGeneration = generationFor(tabId).get()
        val seenSet = scannedDomUrlsByTab.getOrPut(tabId) { ConcurrentHashMap.newKeySet() }

        runCatching {
            val arr = JSONArray(cleaned)
            val tabMap = mediaByTab.getOrPut(tabId) { LinkedHashMap() }
            var added = false
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val src = obj.optString("src").trim()
                if (!src.startsWith("http://", true) && !src.startsWith("https://", true)) continue

                val srcLower = src.lowercase(Locale.US)
                if (isIgnoredNoiseUrl(srcLower)) continue
                if (isStreamSegmentChunk(srcLower)) continue
                if (settings.adBlockEnabled && isLikelyAdMediaUrl(srcLower, pageUrl)) continue

                val typeHint = obj.optString("type").trim()
                val tag = obj.optString("tag").trim().lowercase(Locale.US)
                val durationSec = obj.optDouble("duration", -1.0)
                val width = obj.optInt("width", 0)
                val height = obj.optInt("height", 0)

                val normalizedKey = if (settings.deduplicateMedia) normalizeMediaKey(src) else src
                val resolutionHint = UrlValidator.formatResolutionWithQuality(width, height)
                val durHintMs = if (durationSec > 0.0 && !durationSec.isNaN()) (durationSec * 1000.0).toLong() else null

                // Enrich existing entry if network interceptor saw the URL before DOM metadata arrived
                var enrichedExisting = false
                synchronized(tabMap) {
                    val existing = tabMap[normalizedKey]
                    if (existing != null) {
                        val nextRes = resolutionHint ?: existing.resolution
                        val nextDur = durHintMs ?: existing.durationMs
                        if (nextRes != existing.resolution || nextDur != existing.durationMs) {
                            tabMap[normalizedKey] = existing.copy(resolution = nextRes, durationMs = nextDur)
                            added = true
                        }
                        enrichedExisting = true
                    }
                }
                if (enrichedExisting) continue

                val explicitExt = extractSupportedExtensionOrHint(srcLower, typeHint)
                if (explicitExt != null) {
                    val mime = typeHint.ifBlank { mimeForExtension(explicitExt) }
                    val kind = if (tag == "track") MediaFormatKind.SUBTITLE else classifyKind(mime, explicitExt)
                    val cookies = safeGetCookieHeader(src, pageUrl)
                    val headersJson = buildHeadersJson(pageUrl, cookies, userAgent)
                    val fileName = UrlValidator.deriveFileName(src, null, mime, pageTitle.takeIf { it.isNotBlank() })

                    synchronized(tabMap) {
                        if (generationFor(tabId).get() != pageGeneration) return@synchronized
                        if (!tabMap.containsKey(normalizedKey)) {
                            tabMap[normalizedKey] = DetectedBrowserMedia(
                                id = UUID.randomUUID().toString(),
                                url = src,
                                pageUrl = pageUrl,
                                pageTitle = pageTitle.ifBlank { fileName },
                                fileName = fileName,
                                mimeType = mime,
                                kind = kind,
                                resolution = resolutionHint,
                                durationMs = durHintMs,
                                contentLengthBytes = null,
                                isDownloadAvailable = true,
                                isTsOrHls = explicitExt == "m3u8" || explicitExt == "ts",
                                sourceTypeLabel = when (explicitExt) {
                                    "m3u8" -> "HLS"
                                    "mpd" -> "DASH"
                                    else -> explicitExt.uppercase(Locale.US)
                                },
                                requestHeadersJson = headersJson
                            )
                            added = true
                        }
                    }
                    seenSet.add(normalizedKey)
                } else if (tag in setOf("video", "audio", "track") && seenSet.add(normalizedKey)) {
                    // Never blindly assume .mp4/.mp3 for extensionless URLs — probe remote headers first
                    verifyUnknownDomMediaCandidate(
                        tabId = tabId,
                        pageGeneration = pageGeneration,
                        src = src,
                        normalizedKey = normalizedKey,
                        pageUrl = pageUrl,
                        pageTitle = pageTitle,
                        tag = tag,
                        typeHint = typeHint,
                        resolutionHint = resolutionHint,
                        durHintMs = durHintMs,
                        settings = settings,
                        userAgent = userAgent
                    )
                }
            }
            if (added) publishTab(tabId, DetectedMediaState.MEDIA_FOUND)
        }
    }

    private fun verifyUnknownDomMediaCandidate(
        tabId: String,
        pageGeneration: Long,
        src: String,
        normalizedKey: String,
        pageUrl: String,
        pageTitle: String,
        tag: String,
        typeHint: String,
        resolutionHint: String?,
        durHintMs: Long?,
        settings: AppSettings,
        userAgent: String?
    ) {
        val probeKey = "$tabId|$pageGeneration|dom|$normalizedKey"
        if (!pendingProbes.add(probeKey)) return

        detectorScope.launch {
            try {
                probeSemaphore.withPermit {
                    if (generationFor(tabId).get() != pageGeneration) return@withPermit
                    val cookies = safeGetCookieHeader(src, pageUrl)
                    val headersJson = buildHeadersJson(pageUrl, cookies, userAgent)
                    val probe = downloadEngine.probeRemoteResource(
                        url = src,
                        refererUrl = pageUrl.takeIf { it.isNotBlank() },
                        customHeadersJson = headersJson
                    )
                    if (generationFor(tabId).get() != pageGeneration) return@withPermit

                    val targetUrl = probe.finalUrl ?: src
                    val targetLower = targetUrl.lowercase(Locale.US)
                    if (isIgnoredNoiseUrl(targetLower)) return@withPermit
                    if (settings.adBlockEnabled && isLikelyAdMediaUrl(targetLower, pageUrl)) return@withPermit

                    val verifiedMime = probe.mimeType?.takeIf {
                        it.isNotBlank() && !it.equals("application/octet-stream", true)
                    } ?: typeHint.takeIf { it.isNotBlank() }

                    val extFromUrl = extractSupportedExtension(targetLower)
                    val resolvedMime = verifiedMime ?: extFromUrl?.let { mimeForExtension(it) } ?: return@withPermit
                    val resolvedLowerMime = resolvedMime.lowercase(Locale.US)

                    val isActualMedia = resolvedLowerMime.startsWith("video/") ||
                        resolvedLowerMime.startsWith("audio/") ||
                        resolvedLowerMime.contains("mpegurl") ||
                        resolvedLowerMime.contains("dash+xml") ||
                        (tag == "track" && (resolvedLowerMime.contains("vtt") || resolvedLowerMime.contains("subrip")))

                    if (!isActualMedia) return@withPermit

                    val size = probe.contentLength.takeIf { it > 0 }
                    val isHls = resolvedLowerMime.contains("mpegurl") || extFromUrl == "m3u8"
                    val isDash = resolvedLowerMime.contains("dash+xml") || extFromUrl == "mpd"
                    val kind = classifyKind(resolvedLowerMime, extFromUrl.orEmpty())

                    if (settings.ignoreSmallMediaResources &&
                        kind != MediaFormatKind.SUBTITLE &&
                        !isHls && !isDash &&
                        size != null && size < MIN_MEDIA_SIZE_BYTES
                    ) {
                        return@withPermit
                    }

                    val fileName = UrlValidator.deriveFileName(
                        url = targetUrl,
                        contentDisposition = probe.contentDisposition,
                        mimeType = resolvedMime,
                        preferredTitle = pageTitle.takeIf { it.isNotBlank() }
                    )

                    val item = DetectedBrowserMedia(
                        id = UUID.randomUUID().toString(),
                        url = targetUrl,
                        pageUrl = pageUrl,
                        pageTitle = pageTitle.ifBlank { fileName },
                        fileName = fileName,
                        mimeType = resolvedMime,
                        kind = kind,
                        resolution = resolutionHint,
                        durationMs = durHintMs,
                        contentLengthBytes = size,
                        isDownloadAvailable = true,
                        isTsOrHls = isHls || extFromUrl == "ts",
                        sourceTypeLabel = when {
                            isHls -> "HLS"
                            isDash -> "DASH"
                            else -> fileName.substringAfterLast('.', "").uppercase(Locale.US).ifBlank { "MEDIA" }
                        },
                        requestHeadersJson = headersJson
                    )

                    val tabMap = mediaByTab.getOrPut(tabId) { LinkedHashMap() }
                    synchronized(tabMap) {
                        if (generationFor(tabId).get() != pageGeneration) return@withPermit
                        if (!settings.deduplicateMedia || !tabMap.containsKey(normalizedKey)) {
                            tabMap[normalizedKey] = item
                        }
                    }
                    publishTab(tabId, DetectedMediaState.MEDIA_FOUND)
                }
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

    companion object {
        private const val MIN_MEDIA_SIZE_BYTES = 120L * 1024L
        private const val MAX_CONCURRENT_PROBES = 3
        private val SUPPORTED_MEDIA_EXTENSIONS = setOf(
            "mp4", "webm", "m4v", "mov", "ts",
            "mp3", "m4a", "aac", "wav", "ogg",
            "srt", "vtt",
            "m3u8", "mpd"
        )
        private val AD_MEDIA_HOST_KEYWORDS = listOf(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com",
            "popads.net", "popcash.net", "exoclick.com", "propellerads.com",
            "juicyads.com", "trafficjunky.net", "adsterra.com", "taboola.com", "outbrain.com"
        )

        fun sortMediaList(items: List<DetectedBrowserMedia>, mode: MediaSortMode): List<DetectedBrowserMedia> {
            return when (mode) {
                MediaSortMode.DEFAULT -> items
                MediaSortMode.FILENAME -> items.sortedBy { it.fileName.lowercase(Locale.US) }
                MediaSortMode.TYPE -> items.sortedBy { it.sourceTypeLabel.lowercase(Locale.US) }
                MediaSortMode.SIZE_DESC -> items.withIndex().sortedWith(
                    compareBy<IndexedValue<DetectedBrowserMedia>>(
                        { (it.value.contentLengthBytes ?: 0L) <= 0L },
                        { -(it.value.contentLengthBytes ?: 0L) },
                        { it.index }
                    )
                ).map { it.value }
                MediaSortMode.SIZE_ASC -> items.withIndex().sortedWith(
                    compareBy<IndexedValue<DetectedBrowserMedia>>(
                        { (it.value.contentLengthBytes ?: 0L) <= 0L },
                        { it.value.contentLengthBytes ?: Long.MAX_VALUE },
                        { it.index }
                    )
                ).map { it.value }
                MediaSortMode.RESOLUTION -> items.withIndex().sortedWith(
                    compareByDescending<IndexedValue<DetectedBrowserMedia>> {
                        UrlValidator.extractHeightFromResolution(it.value.resolution)
                    }.thenBy { it.index }
                ).map { it.value }
            }
        }

        fun isVerifiedDownloadableMime(
            finalMime: String,
            targetLowerUrl: String,
            kind: MediaFormatKind,
            isHls: Boolean,
            isDash: Boolean
        ): Boolean {
            val mimeLower = finalMime.lowercase(Locale.US)
            if (mimeLower.startsWith("text/html") ||
                mimeLower.startsWith("application/xhtml") ||
                mimeLower.startsWith("application/javascript") ||
                mimeLower.startsWith("text/javascript") ||
                mimeLower.startsWith("text/css") ||
                mimeLower.startsWith("application/json") ||
                mimeLower.startsWith("image/")
            ) {
                return false
            }
            return isHls ||
                isDash ||
                kind == MediaFormatKind.SUBTITLE ||
                mimeLower.startsWith("video/") ||
                mimeLower.startsWith("audio/") ||
                extractSupportedExtension(targetLowerUrl) != null
        }

        fun isLikelyAdMediaUrl(lowerUrl: String, pageUrl: String? = null): Boolean {
            val host = runCatching { URI(lowerUrl).host?.lowercase(Locale.US) }.getOrNull().orEmpty()
            val pageHost = pageUrl?.let { runCatching { URI(it).host?.lowercase(Locale.US) }.getOrNull() }.orEmpty()
            if (host.isNotBlank() && host == pageHost) return false
            if (AD_MEDIA_HOST_KEYWORDS.any { host.contains(it) || lowerUrl.contains(it) }) return true
            return lowerUrl.contains("/preroll") ||
                lowerUrl.contains("ad_tag=") ||
                lowerUrl.contains("vast_ad")
        }

        fun isStreamSegmentChunk(lowerUrl: String): Boolean {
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

        fun extractSupportedExtensionOrHint(lowerUrl: String, acceptHeader: String): String? {
            extractSupportedExtension(lowerUrl)?.let { return it }
            if (lowerUrl.contains("mime=video/mp4") || lowerUrl.contains("format=mp4")) return "mp4"
            if (lowerUrl.contains("mime=video/webm") || lowerUrl.contains("format=webm")) return "webm"
            if (lowerUrl.contains("mime=audio/mp4") || lowerUrl.contains("format=m4a")) return "m4a"
            if (lowerUrl.contains("mime=audio/mpeg") || lowerUrl.contains("format=mp3")) return "mp3"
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

        fun extractSupportedExtension(lowerUrl: String): String? {
            val cleanPath = lowerUrl.substringBefore('?').substringBefore('#')
            val ext = cleanPath.substringAfterLast('.', "")
            return if (ext in SUPPORTED_MEDIA_EXTENSIONS) ext else null
        }

        fun mimeForExtension(ext: String): String {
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
                else -> runCatching {
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                }.getOrNull() ?: "application/octet-stream"
            }
        }

        fun classifyKind(mime: String, ext: String): MediaFormatKind {
            val m = mime.lowercase(Locale.US)
            return when {
                ext in setOf("srt", "vtt") || m.contains("vtt") || m.contains("subrip") ->
                    MediaFormatKind.SUBTITLE
                m.startsWith("video/") || ext in setOf("mp4", "webm", "m4v", "mov", "m3u8", "mpd", "ts") ->
                    MediaFormatKind.VIDEO_WITH_AUDIO
                m.startsWith("audio/") || ext in setOf("mp3", "m4a", "aac", "wav", "ogg") ->
                    MediaFormatKind.AUDIO_ONLY
                else -> MediaFormatKind.OTHER
            }
        }

        fun isIgnoredNoiseUrl(lowerUrl: String): Boolean {
            val cleanPath = lowerUrl.substringBefore('?').substringBefore('#')
            return lowerUrl.contains("doubleclick") ||
                lowerUrl.contains("googlesyndication") ||
                lowerUrl.contains("analytics") ||
                lowerUrl.contains("pixel") ||
                lowerUrl.contains("beacon") ||
                cleanPath.endsWith(".html") ||
                cleanPath.endsWith(".htm") ||
                cleanPath.endsWith(".php") ||
                cleanPath.endsWith(".js") ||
                cleanPath.endsWith(".mjs") ||
                cleanPath.endsWith(".css") ||
                cleanPath.endsWith(".json") ||
                cleanPath.endsWith(".woff2") ||
                cleanPath.endsWith(".woff") ||
                cleanPath.endsWith(".ttf") ||
                cleanPath.endsWith(".png") ||
                cleanPath.endsWith(".jpg") ||
                cleanPath.endsWith(".jpeg") ||
                cleanPath.endsWith(".gif") ||
                cleanPath.endsWith(".svg") ||
                cleanPath.endsWith(".webp") ||
                cleanPath.endsWith(".ico")
        }
    }
}
