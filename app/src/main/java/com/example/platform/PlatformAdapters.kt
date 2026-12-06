package com.example.platform

import android.net.Uri
import android.webkit.MimeTypeMap
import com.example.data.local.dao.MediaInfoDao
import com.example.data.local.entity.MediaInfoEntity
import com.example.data.local.entity.SubtitleTrackEntity
import com.example.download.DownloadEngine
import com.example.domain.model.MediaFormatKind
import com.example.domain.model.MediaFormatOption
import com.example.domain.model.MediaInfo
import com.example.domain.model.SubtitleOption
import com.example.util.UrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID

interface PlatformAdapter {
    val platformName: String
    fun canHandle(url: String): Boolean
    suspend fun resolve(url: String): MediaInfo
    suspend fun getMetadata(url: String): MediaInfo = resolve(url)
    suspend fun getAvailableFormats(url: String): List<MediaFormatOption> = resolve(url).formats
    suspend fun refreshSource(url: String): MediaInfo = resolve(url)
}

class PlatformRegistry(
    private val okHttpClient: OkHttpClient,
    private val downloadEngine: DownloadEngine,
    private val mediaInfoDao: MediaInfoDao
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val adapters: List<PlatformAdapter> = listOf(
        YouTubeAdapter(okHttpClient),
        InstagramAdapter(okHttpClient),
        XAdapter(okHttpClient),
        FacebookAdapter(okHttpClient),
        TikTokAdapter(okHttpClient),
        RedditAdapter(okHttpClient),
        PinterestAdapter(okHttpClient),
        VimeoAdapter(okHttpClient),
        DirectHttpAdapter(okHttpClient, downloadEngine)
    )

    fun identifyPlatform(url: String): String {
        return adapters.firstOrNull { it.canHandle(url) }?.platformName ?: "Direct"
    }

    suspend fun resolve(url: String): MediaInfo {
        val adapter = adapters.firstOrNull { it.canHandle(url) }
            ?: DirectHttpAdapter(okHttpClient, downloadEngine)
        val info = adapter.resolve(url)
        persistMediaInfo(info)
        return info
    }

    suspend fun refreshSource(url: String): MediaInfo = resolve(url)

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
}

internal object HtmlMetadataParser {
    private val OG_TITLE = Regex("""<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val TITLE_TAG = Regex("""<title[^>]*>([^<]+)</title>""", RegexOption.IGNORE_CASE)
    private val OG_IMAGE = Regex("""<meta[^>]+property=["']og:image(?::secure_url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val OG_VIDEO = Regex("""<meta[^>]+property=["']og:video(?::secure_url|:url)?["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val VIDEO_SRC = Regex("""<(?:video|source)[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val AUDIO_SRC = Regex("""<audio[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val TRACK_TAG = Regex("""<track[^>]+kind=["'](?:subtitles|captions)["'][^>]*>""", RegexOption.IGNORE_CASE)
    private val ATTR_SRC = Regex("""src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_LANG = Regex("""srclang=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_LABEL = Regex("""label=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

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
                source.request(128L * 1024L)
                val bytes = source.buffer.readByteArray(minOf(source.buffer.size, 128L * 1024L))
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

    fun extractSubtitles(html: String, baseUrl: String): List<SubtitleOption> {
        val subs = mutableListOf<SubtitleOption>()
        TRACK_TAG.findAll(html).forEachIndexed { idx, match ->
            val tag = match.value
            val rawSrc = ATTR_SRC.find(tag)?.groupValues?.getOrNull(1) ?: return@forEachIndexed
            val resolved = resolveRelativeUrl(baseUrl, rawSrc) ?: return@forEachIndexed
            val langCode = ATTR_LANG.find(tag)?.groupValues?.getOrNull(1) ?: "en"
            val label = ATTR_LABEL.find(tag)?.groupValues?.getOrNull(1) ?: langCode.uppercase()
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
        if (clean.isEmpty() || clean.startsWith("blob:") || clean.startsWith("data:")) return null
        if (clean.startsWith("http://", true) || clean.startsWith("https://", true)) return clean
        val base = runCatching { Uri.parse(baseUrl) }.getOrNull() ?: return null
        if (clean.startsWith("//")) return "${base.scheme}:$clean"
        return runCatching {
            java.net.URI(baseUrl).resolve(clean).toString()
        }.getOrNull()
    }
}

class YouTubeAdapter(private val okHttpClient: OkHttpClient) : PlatformAdapter {
    override val platformName = "YouTube"

    override fun canHandle(url: String): Boolean {
        val host = UrlValidator.extractDomain(url) ?: return false
        return host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be"
    }

    override suspend fun resolve(url: String): MediaInfo = withContext(Dispatchers.IO) {
        var title = "YouTube Video"
        var thumb: String? = null
        runCatching {
            val encoded = URLEncoder.encode(url, "UTF-8")
            val req = Request.Builder()
                .url("https://www.youtube.com/oembed?url=$encoded&format=json")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    title = obj.optString("title", title)
                    thumb = obj.optString("thumbnail_url").takeIf { it.isNotBlank() }
                }
            }
        }
        MediaInfo(
            id = UUID.randomUUID().toString(),
            sourceUrl = url,
            title = title,
            platform = platformName,
            thumbnailUrl = thumb,
            isAvailable = false,
            unavailabilityReason = "Unauthorized YouTube stream extraction is disabled to comply with platform terms and DRM policy. Use authorized direct media links.",
            formats = emptyList()
        )
    }
}

abstract class PublicSocialAdapter(
    override val platformName: String,
    private val domains: Set<String>,
    private val okHttpClient: OkHttpClient
) : PlatformAdapter {

    override fun canHandle(url: String): Boolean {
        val host = UrlValidator.extractDomain(url) ?: return false
        return domains.any { host == it || host.endsWith(".$it") }
    }

    override suspend fun resolve(url: String): MediaInfo = withContext(Dispatchers.IO) {
        val html = HtmlMetadataParser.fetchBoundedHtml(okHttpClient, url)
        if (html == null) {
            return@withContext MediaInfo(
                id = UUID.randomUUID().toString(),
                sourceUrl = url,
                title = "$platformName Media",
                platform = platformName,
                isAvailable = false,
                unavailabilityReason = "$platformName requires authentication or restricted public metadata access for this link. Open it in the Built-in Browser to inspect permitted media.",
                formats = emptyList()
            )
        }

        val title = HtmlMetadataParser.extractTitle(html, "$platformName Media")
        val thumb = HtmlMetadataParser.extractThumbnail(html, url)
        val mediaUrls = HtmlMetadataParser.extractPublicMediaUrls(html, url)
        val subtitles = HtmlMetadataParser.extractSubtitles(html, url)

        val formats = mediaUrls.mapIndexed { idx, mediaUrl ->
            val ext = MimeTypeMap.getFileExtensionFromUrl(mediaUrl).lowercase().ifBlank { "mp4" }
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "video/mp4"
            val kind = if (mime.startsWith("audio/")) MediaFormatKind.AUDIO_ONLY else MediaFormatKind.VIDEO_WITH_AUDIO
            MediaFormatOption(
                id = "${platformName.lowercase()}_$idx",
                label = if (kind == MediaFormatKind.AUDIO_ONLY) "Audio (${ext.uppercase()})" else "Public Video (${ext.uppercase()})",
                container = ext.uppercase(),
                mimeType = mime,
                downloadUrl = mediaUrl,
                kind = kind
            )
        }

        MediaInfo(
            id = UUID.randomUUID().toString(),
            sourceUrl = url,
            title = title,
            platform = platformName,
            thumbnailUrl = thumb,
            isAvailable = formats.isNotEmpty(),
            unavailabilityReason = if (formats.isEmpty()) {
                "$platformName did not expose a direct public media stream for this URL without sign-in or DRM bypass."
            } else null,
            formats = formats,
            subtitles = subtitles
        )
    }
}

class InstagramAdapter(client: OkHttpClient) :
    PublicSocialAdapter("Instagram", setOf("instagram.com", "instagr.am"), client)

class XAdapter(client: OkHttpClient) :
    PublicSocialAdapter("X", setOf("x.com", "twitter.com"), client)

class FacebookAdapter(client: OkHttpClient) :
    PublicSocialAdapter("Facebook", setOf("facebook.com", "fb.watch", "m.facebook.com"), client)

class TikTokAdapter(client: OkHttpClient) :
    PublicSocialAdapter("TikTok", setOf("tiktok.com", "vm.tiktok.com"), client)

class PinterestAdapter(client: OkHttpClient) :
    PublicSocialAdapter("Pinterest", setOf("pinterest.com", "pin.it"), client)

class RedditAdapter(private val okHttpClient: OkHttpClient) : PlatformAdapter {
    override val platformName = "Reddit"

    override fun canHandle(url: String): Boolean {
        val host = UrlValidator.extractDomain(url) ?: return false
        return host == "reddit.com" || host.endsWith(".reddit.com") || host == "redd.it" || host == "v.redd.it"
    }

    override suspend fun resolve(url: String): MediaInfo = withContext(Dispatchers.IO) {
        val html = HtmlMetadataParser.fetchBoundedHtml(okHttpClient, url)
        val title = html?.let { HtmlMetadataParser.extractTitle(it, "Reddit Media") } ?: "Reddit Media"
        val thumb = html?.let { HtmlMetadataParser.extractThumbnail(it, url) }
        val mediaUrls = html?.let { HtmlMetadataParser.extractPublicMediaUrls(it, url) }.orEmpty()
        val formats = mediaUrls.mapIndexed { idx, mediaUrl ->
            val ext = MimeTypeMap.getFileExtensionFromUrl(mediaUrl).lowercase().ifBlank { "mp4" }
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "video/mp4"
            MediaFormatOption(
                id = "reddit_$idx",
                label = "Public Stream (${ext.uppercase()})",
                container = ext.uppercase(),
                mimeType = mime,
                downloadUrl = mediaUrl,
                kind = MediaFormatKind.VIDEO_WITH_AUDIO
            )
        }
        MediaInfo(
            id = UUID.randomUUID().toString(),
            sourceUrl = url,
            title = title,
            platform = platformName,
            thumbnailUrl = thumb,
            isAvailable = formats.isNotEmpty(),
            unavailabilityReason = if (formats.isEmpty()) {
                "No direct unauthenticated media stream found on this Reddit page. Try opening in the Built-in Browser."
            } else null,
            formats = formats
        )
    }
}

class VimeoAdapter(private val okHttpClient: OkHttpClient) : PlatformAdapter {
    override val platformName = "Vimeo"

    override fun canHandle(url: String): Boolean {
        val host = UrlValidator.extractDomain(url) ?: return false
        return host == "vimeo.com" || host.endsWith(".vimeo.com")
    }

    override suspend fun resolve(url: String): MediaInfo = withContext(Dispatchers.IO) {
        var title = "Vimeo Video"
        var thumb: String? = null
        var durationMs = 0L
        runCatching {
            val encoded = URLEncoder.encode(url, "UTF-8")
            val req = Request.Builder()
                .url("https://vimeo.com/api/oembed.json?url=$encoded")
                .build()
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    title = obj.optString("title", title)
                    thumb = obj.optString("thumbnail_url").takeIf { it.isNotBlank() }
                    durationMs = obj.optLong("duration", 0L) * 1000L
                }
            }
        }

        val html = HtmlMetadataParser.fetchBoundedHtml(okHttpClient, url)
        val mediaUrls = html?.let { HtmlMetadataParser.extractPublicMediaUrls(it, url) }.orEmpty()
        val formats = mediaUrls.mapIndexed { idx, mediaUrl ->
            MediaFormatOption(
                id = "vimeo_$idx",
                label = "Public Video Stream",
                container = "MP4",
                mimeType = "video/mp4",
                downloadUrl = mediaUrl,
                kind = MediaFormatKind.VIDEO_WITH_AUDIO
            )
        }
        MediaInfo(
            id = UUID.randomUUID().toString(),
            sourceUrl = url,
            title = title,
            platform = platformName,
            thumbnailUrl = thumb,
            durationMs = durationMs,
            isAvailable = formats.isNotEmpty(),
            unavailabilityReason = if (formats.isEmpty()) {
                "Vimeo metadata loaded, but direct stream download is restricted on this video."
            } else null,
            formats = formats
        )
    }
}

class DirectHttpAdapter(
    private val okHttpClient: OkHttpClient,
    private val downloadEngine: DownloadEngine
) : PlatformAdapter {
    override val platformName = "Direct"

    override fun canHandle(url: String): Boolean =
        url.startsWith("http://", true) || url.startsWith("https://", true)

    override suspend fun resolve(url: String): MediaInfo = withContext(Dispatchers.IO) {
        val probe = downloadEngine.probeRemoteResource(url)
        val mime = probe.mimeType?.lowercase() ?: guessMimeFromUrl(url)
        val resolvedUrl = probe.finalUrl ?: url

        if (mime.contains("text/html")) {
            val html = HtmlMetadataParser.fetchBoundedHtml(okHttpClient, resolvedUrl)
            if (html != null) {
                val title = HtmlMetadataParser.extractTitle(html, "Web Media")
                val thumb = HtmlMetadataParser.extractThumbnail(html, resolvedUrl)
                val mediaUrls = HtmlMetadataParser.extractPublicMediaUrls(html, resolvedUrl)
                val subtitles = HtmlMetadataParser.extractSubtitles(html, resolvedUrl)
                val formats = mediaUrls.mapIndexed { idx, mediaUrl ->
                    val mediaProbe = downloadEngine.probeRemoteResource(mediaUrl)
                    val mediaMime = mediaProbe.mimeType ?: guessMimeFromUrl(mediaUrl)
                    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mediaMime)
                        ?: MimeTypeMap.getFileExtensionFromUrl(mediaUrl).ifBlank { "mp4" }
                    MediaFormatOption(
                        id = "html_media_$idx",
                        label = "${classifyKindLabel(mediaMime)} (${ext.uppercase()})",
                        container = ext.uppercase(),
                        mimeType = mediaMime,
                        downloadUrl = mediaProbe.finalUrl ?: mediaUrl,
                        kind = classifyKind(mediaMime),
                        estimatedSizeBytes = mediaProbe.contentLength.takeIf { it > 0 }
                    )
                }
                return@withContext MediaInfo(
                    id = UUID.randomUUID().toString(),
                    sourceUrl = url,
                    title = title,
                    platform = "Web",
                    thumbnailUrl = thumb,
                    isAvailable = formats.isNotEmpty(),
                    unavailabilityReason = if (formats.isEmpty()) {
                        "This URL points to a web page with no direct downloadable media tags. Open it in the Built-in Browser to detect dynamically loaded media."
                    } else null,
                    formats = formats,
                    subtitles = subtitles
                )
            }
        }

        val fileName = UrlValidator.deriveFileName(
            url = resolvedUrl,
            contentDisposition = probe.contentDisposition,
            mimeType = mime
        )
        val ext = fileName.substringAfterLast('.', "").uppercase().ifBlank { "FILE" }
        val kind = classifyKind(mime)
        val label = "${classifyKindLabel(mime)} ($ext)"

        MediaInfo(
            id = UUID.randomUUID().toString(),
            sourceUrl = url,
            title = fileName,
            platform = if (kind == MediaFormatKind.VIDEO_WITH_AUDIO || kind == MediaFormatKind.AUDIO_ONLY) "Direct Media" else "Direct File",
            supportsRange = probe.acceptsRanges,
            isAvailable = true,
            formats = listOf(
                MediaFormatOption(
                    id = "direct_0",
                    label = label,
                    container = ext,
                    mimeType = mime,
                    downloadUrl = resolvedUrl,
                    kind = kind,
                    estimatedSizeBytes = probe.contentLength.takeIf { it > 0 }
                )
            )
        )
    }

    private fun guessMimeFromUrl(url: String): String {
        val ext = MimeTypeMap.getFileExtensionFromUrl(url.substringBefore('?')).lowercase()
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
