package com.example.platform

import android.net.Uri
import android.webkit.MimeTypeMap
import com.example.data.local.dao.MediaInfoDao
import com.example.data.local.entity.MediaInfoEntity
import com.example.data.local.entity.SubtitleTrackEntity
import com.example.domain.model.MediaFormatKind
import com.example.domain.model.MediaFormatOption
import com.example.domain.model.MediaInfo
import com.example.domain.model.SubtitleOption
import com.example.download.DownloadEngine
import com.example.util.UrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.util.Locale
import java.util.UUID

/**
 * Modular direct resource and webpage media-tag resolver for UDM.
 * Avoids platform-specific unauthorized scrapers or DRM circumvention.
 */
class PlatformRegistry(
    private val okHttpClient: OkHttpClient,
    private val downloadEngine: DownloadEngine,
    private val mediaInfoDao: MediaInfoDao
) {
    private val json = Json { ignoreUnknownKeys = true }

    fun identifyPlatform(url: String): String {
        val host = UrlValidator.extractDomain(url) ?: return "Web"
        return host
    }

    suspend fun resolve(url: String): MediaInfo = withContext(Dispatchers.IO) {
        val probe = downloadEngine.probeRemoteResource(url)
        val mime = probe.mimeType?.lowercase(Locale.US) ?: guessMimeFromUrl(url)
        val resolvedUrl = probe.finalUrl ?: url

        val info = if (mime.contains("text/html")) {
            val html = HtmlMetadataParser.fetchBoundedHtml(okHttpClient, resolvedUrl)
            if (html != null) {
                val title = HtmlMetadataParser.extractTitle(html, "Web Resource")
                val thumb = HtmlMetadataParser.extractThumbnail(html, resolvedUrl)
                val mediaUrls = HtmlMetadataParser.extractPublicMediaUrls(html, resolvedUrl)
                val subtitles = HtmlMetadataParser.extractSubtitles(html, resolvedUrl)
                val formats = mediaUrls.mapIndexed { idx, mediaUrl ->
                    val mediaProbe = downloadEngine.probeRemoteResource(mediaUrl)
                    val mediaMime = mediaProbe.mimeType ?: guessMimeFromUrl(mediaUrl)
                    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mediaMime)
                        ?: MimeTypeMap.getFileExtensionFromUrl(mediaUrl).ifBlank { "mp4" }
                    MediaFormatOption(
                        id = "web_media_$idx",
                        label = "${classifyKindLabel(mediaMime)} (${ext.uppercase(Locale.US)})",
                        container = ext.uppercase(Locale.US),
                        mimeType = mediaMime,
                        downloadUrl = mediaProbe.finalUrl ?: mediaUrl,
                        kind = classifyKind(mediaMime),
                        estimatedSizeBytes = mediaProbe.contentLength.takeIf { it > 0 }
                    )
                }
                MediaInfo(
                    id = UUID.randomUUID().toString(),
                    sourceUrl = url,
                    title = title,
                    platform = identifyPlatform(resolvedUrl),
                    thumbnailUrl = thumb,
                    isAvailable = formats.isNotEmpty(),
                    unavailabilityReason = if (formats.isEmpty()) {
                        "No directly accessible media tags were found on this webpage."
                    } else null,
                    formats = formats,
                    subtitles = subtitles
                )
            } else {
                MediaInfo(
                    id = UUID.randomUUID().toString(),
                    sourceUrl = url,
                    title = "Web Resource",
                    platform = identifyPlatform(resolvedUrl),
                    isAvailable = false,
                    unavailabilityReason = "Unable to inspect webpage metadata.",
                    formats = emptyList()
                )
            }
        } else {
            val fileName = UrlValidator.deriveFileName(
                url = resolvedUrl,
                contentDisposition = probe.contentDisposition,
                mimeType = mime
            )
            val ext = fileName.substringAfterLast('.', "").uppercase(Locale.US).ifBlank { "FILE" }
            val kind = classifyKind(mime)
            MediaInfo(
                id = UUID.randomUUID().toString(),
                sourceUrl = url,
                title = fileName,
                platform = identifyPlatform(resolvedUrl),
                supportsRange = probe.acceptsRanges,
                isAvailable = true,
                formats = listOf(
                    MediaFormatOption(
                        id = "direct_0",
                        label = "${classifyKindLabel(mime)} ($ext)",
                        container = ext,
                        mimeType = mime,
                        downloadUrl = resolvedUrl,
                        kind = kind,
                        estimatedSizeBytes = probe.contentLength.takeIf { it > 0 }
                    )
                )
            )
        }

        persistMediaInfo(info)
        info
    }

    suspend fun refreshSource(url: String): MediaInfo = resolve(url)

    suspend fun grabStaticResourcesFromPage(pageUrl: String): List<GrabbedWebResource> = withContext(Dispatchers.IO) {
        val html = HtmlMetadataParser.fetchBoundedHtml(okHttpClient, pageUrl) ?: return@withContext emptyList()
        HtmlMetadataParser.extractAllStaticResources(html, pageUrl)
    }

    private suspend fun persistMediaInfo(info: MediaInfo) {
        runCatching {
            mediaInfoDao.upsert(
                MediaInfoEntity(
                    id = info.id,
                    sourceUrl = info.sourceUrl,
                    title = info.title,
                    thumbnailUrl = info.thumbnailUrl,
                    durationMs = info.durationMs,
                    platform = info.platform,
                    isAvailable = info.isAvailable,
                    expiresAt = info.expiresAt,
                    formatsJson = json.encodeToString(info.formats)
                )
            )
            if (info.subtitles.isNotEmpty()) {
                mediaInfoDao.insertSubtitles(
                    info.subtitles.map { sub ->
                        SubtitleTrackEntity(
                            mediaId = info.id,
                            languageCode = sub.languageCode,
                            languageLabel = sub.languageLabel,
                            format = sub.format,
                            url = sub.url,
                            isEmbedded = sub.isEmbedded
                        )
                    }
                )
            }
        }
    }

    private fun guessMimeFromUrl(url: String): String {
        val ext = MimeTypeMap.getFileExtensionFromUrl(url.substringBefore('?')).lowercase(Locale.US)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    private fun classifyKind(mime: String): MediaFormatKind = when {
        mime.startsWith("video/") -> MediaFormatKind.VIDEO_WITH_AUDIO
        mime.startsWith("audio/") -> MediaFormatKind.AUDIO_ONLY
        mime.startsWith("image/") -> MediaFormatKind.IMAGE
        mime.startsWith("text/") || mime.contains("pdf") || mime.contains("document") -> MediaFormatKind.DOCUMENT
        mime.contains("zip") || mime.contains("rar") || mime.contains("tar") || mime.contains("7z") || mime.contains("gzip") -> MediaFormatKind.ARCHIVE
        else -> MediaFormatKind.OTHER
    }

    private fun classifyKindLabel(mime: String): String = when (classifyKind(mime)) {
        MediaFormatKind.VIDEO_WITH_AUDIO -> "Video"
        MediaFormatKind.AUDIO_ONLY -> "Audio"
        MediaFormatKind.IMAGE -> "Image"
        MediaFormatKind.DOCUMENT -> "Document"
        MediaFormatKind.ARCHIVE -> "Archive"
        else -> "File"
    }
}

data class GrabbedWebResource(
    val url: String,
    val fileName: String,
    val category: String,
    val mimeType: String
)

internal object HtmlMetadataParser {
    private val OG_TITLE = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val TITLE_TAG = Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
    private val OG_IMAGE = Regex("""<meta[^>]+property=["']og:image(?::secure_url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val OG_VIDEO = Regex("""<meta[^>]+property=["']og:video(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val VIDEO_SRC = Regex("""<(?:video|source)[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val AUDIO_SRC = Regex("""<audio[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val IMG_SRC = Regex("""<img[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val HREF_LINK = Regex("""<a[^>]+href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val TRACK_TAG = Regex("""<track[^>]+kind=["'](?:subtitles|captions)["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val ATTR_SRC = Regex("""src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_LANG = Regex("""srclang=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_LABEL = Regex("""label=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

    private val STATIC_FILE_EXTS = setOf(
        "mp4", "webm", "m4v", "mov", "mp3", "m4a", "aac", "wav", "ogg",
        "m3u8", "mpd", "srt", "vtt",
        "jpg", "jpeg", "png", "webp", "gif", "svg",
        "pdf", "zip", "rar", "7z", "tar", "gz", "txt", "csv", "json", "apk"
    )

    fun fetchBoundedHtml(client: OkHttpClient, url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Mobile Safari/537.36")
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val contentType = resp.header("Content-Type") ?: ""
                if (!contentType.contains("html", ignoreCase = true)) return null
                val source = resp.body?.source() ?: return null
                source.request(256L * 1024L)
                val bytes = source.buffer.readByteArray(minOf(source.buffer.size, 256L * 1024L))
                String(bytes, Charsets.UTF_8)
            }
        }.getOrNull()
    }

    fun extractTitle(html: String, fallback: String): String {
        val raw = OG_TITLE.find(html)?.groupValues?.getOrNull(1)
            ?: TITLE_TAG.find(html)?.groupValues?.getOrNull(1)
            ?: fallback
        return raw.replace("&amp;", "&").replace("&quot;", "\"").trim()
    }

    fun extractThumbnail(html: String, baseUrl: String): String? {
        val raw = OG_IMAGE.find(html)?.groupValues?.getOrNull(1) ?: return null
        return resolveRelativeUrl(baseUrl, raw)
    }

    fun extractPublicMediaUrls(html: String, baseUrl: String): List<String> {
        val found = linkedSetOf<String>()
        OG_VIDEO.findAll(html).forEach { m ->
            resolveRelativeUrl(baseUrl, m.groupValues[1])?.let(found::add)
        }
        VIDEO_SRC.findAll(html).forEach { m ->
            resolveRelativeUrl(baseUrl, m.groupValues[1])?.let(found::add)
        }
        AUDIO_SRC.findAll(html).forEach { m ->
            resolveRelativeUrl(baseUrl, m.groupValues[1])?.let(found::add)
        }
        return found.filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
    }

    fun extractAllStaticResources(html: String, baseUrl: String): List<GrabbedWebResource> {
        val results = linkedMapOf<String, GrabbedWebResource>()

        fun addCandidate(raw: String, fallbackCategory: String? = null) {
            val resolved = resolveRelativeUrl(baseUrl, raw) ?: return
            if (!resolved.startsWith("http://", true) && !resolved.startsWith("https://", true)) return
            val pathClean = resolved.substringBefore('?').substringBefore('#')
            val ext = pathClean.substringAfterLast('.', "").lowercase(Locale.US)
            if (fallbackCategory == null && ext !in STATIC_FILE_EXTS) return
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (fallbackCategory) {
                "Video" -> "video/mp4"
                "Audio" -> "audio/mpeg"
                "Image" -> "image/jpeg"
                else -> "application/octet-stream"
            }
            val cat = fallbackCategory ?: when {
                ext in setOf("mp4", "webm", "m4v", "mov", "m3u8", "mpd") -> "Video"
                ext in setOf("mp3", "m4a", "aac", "wav", "ogg") -> "Audio"
                ext in setOf("srt", "vtt") -> "Subtitles"
                ext in setOf("jpg", "jpeg", "png", "webp", "gif", "svg") -> "Image"
                ext in setOf("zip", "rar", "7z", "tar", "gz", "apk") -> "Archive"
                else -> "Document"
            }
            val fileName = UrlValidator.deriveFileName(resolved, mimeType = mime)
            results.putIfAbsent(resolved, GrabbedWebResource(resolved, fileName, cat, mime))
        }

        OG_VIDEO.findAll(html).forEach { addCandidate(it.groupValues[1], "Video") }
        VIDEO_SRC.findAll(html).forEach { addCandidate(it.groupValues[1], "Video") }
        AUDIO_SRC.findAll(html).forEach { addCandidate(it.groupValues[1], "Audio") }
        IMG_SRC.findAll(html).forEach { addCandidate(it.groupValues[1], "Image") }
        HREF_LINK.findAll(html).forEach { addCandidate(it.groupValues[1], null) }

        return results.values.toList()
    }

    fun extractSubtitles(html: String, baseUrl: String): List<SubtitleOption> {
        val subs = mutableListOf<SubtitleOption>()
        TRACK_TAG.findAll(html).forEachIndexed { idx, match ->
            val tag = match.value
            val rawSrc = ATTR_SRC.find(tag)?.groupValues?.getOrNull(1) ?: return@forEachIndexed
            val resolved = resolveRelativeUrl(baseUrl, rawSrc) ?: return@forEachIndexed
            val langCode = ATTR_LANG.find(tag)?.groupValues?.getOrNull(1) ?: "en"
            val label = ATTR_LABEL.find(tag)?.groupValues?.getOrNull(1) ?: langCode.uppercase(Locale.US)
            val fmt = if (resolved.contains(".vtt", true)) "VTT" else "SRT"
            subs.add(
                SubtitleOption(
                    id = "sub_$idx",
                    languageCode = langCode,
                    languageLabel = label,
                    format = fmt,
                    url = resolved,
                    isEmbedded = false
                )
            )
        }
        return subs
    }

    private fun resolveRelativeUrl(baseUrl: String, candidate: String): String? {
        val clean = candidate.trim()
        if (clean.isEmpty() || clean.startsWith("blob:") || clean.startsWith("data:") || clean.startsWith("javascript:")) return null
        if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) return clean
        val base = runCatching { URI(baseUrl) }.getOrNull() ?: return null
        if (clean.startsWith("//")) return "${base.scheme}:$clean"
        return runCatching {
            URI(baseUrl).resolve(clean).toString()
        }.getOrNull()
    }
}
