package com.example.util

import android.webkit.MimeTypeMap
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

sealed interface UrlValidationResult {
    data class Valid(val normalizedUrl: String, val host: String) : UrlValidationResult
    data class Invalid(val reason: String) : UrlValidationResult
}

object UrlValidator {
    private val URL_REGEX = Regex(
        """https?://[^\s/$.?#].[^\s]*""",
        RegexOption.IGNORE_CASE
    )

    fun extractFirstUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val trimmed = text.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed.split(Regex("\\s+")).firstOrNull()
        }
        return URL_REGEX.find(trimmed)?.value
    }

    fun validateHttpUrl(rawInput: String): UrlValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return UrlValidationResult.Invalid("Enter or paste a URL to continue.")
        }
        val candidate = if (!trimmed.contains("://")) {
            "https://$trimmed"
        } else {
            trimmed
        }

        val uri = runCatching { URI(candidate) }.getOrNull()
            ?: return UrlValidationResult.Invalid("Malformed URL.")

        val scheme = uri.scheme?.lowercase(Locale.US)
        if (scheme != "http" && scheme != "https") {
            return UrlValidationResult.Invalid("Only HTTP and HTTPS URLs are supported.")
        }

        val host = uri.host?.lowercase(Locale.US)
        if (host.isNullOrBlank() || !host.contains('.')) {
            return UrlValidationResult.Invalid("Enter a valid domain URL.")
        }

        return UrlValidationResult.Valid(candidate, host)
    }

    private val NON_DOMAIN_FILE_EXTENSIONS = setOf(
        "txt", "pdf", "doc", "docx", "png", "jpg", "jpeg", "gif", "webp", "svg",
        "mp3", "mp4", "mkv", "webm", "m3u8", "mpd", "ts", "m4s", "aac", "wav",
        "zip", "rar", "7z", "tar", "gz", "apk", "exe", "bin",
        "kt", "java", "py", "cpp", "c", "h", "cs", "js", "jsx", "tsx",
        "json", "xml", "yaml", "yml", "md", "log", "csv", "sql", "ini", "toml"
    )

    private val HOST_LABEL_REGEX = Regex("^[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?$")
    private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    fun isLikelyWebUrl(rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
        if (trimmed.startsWith("http://", true) ||
            trimmed.startsWith("https://", true) ||
            trimmed.equals("about:blank", true)
        ) {
            return true
        }
        if (trimmed.contains("://") || trimmed.contains('@')) return false

        val hostPort = trimmed
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        if (hostPort.isEmpty() || hostPort.startsWith('.') || hostPort.endsWith('.')) return false

        val colonCount = hostPort.count { it == ':' }
        if (colonCount > 1) return false
        val host = hostPort.substringBefore(':')
        val portText = if (colonCount == 1) hostPort.substringAfter(':') else ""
        if (portText.isNotEmpty()) {
            val portNum = portText.toIntOrNull() ?: return false
            if (portNum !in 1..65535) return false
        }

        if (host.equals("localhost", ignoreCase = true)) return true

        val ipMatch = IPV4_REGEX.matchEntire(host)
        if (ipMatch != null) {
            return ipMatch.groupValues.drop(1).all { (it.toIntOrNull() ?: 999) in 0..255 }
        }

        if (!host.contains('.')) return false
        val labels = host.split('.')
        if (labels.size < 2 || labels.any { !HOST_LABEL_REGEX.matches(it) }) return false

        val tld = labels.last().lowercase(Locale.US)
        if (!tld.all { it in 'a'..'z' } || tld.length !in 2..24) return false

        val hasExplicitPathOrQuery = trimmed.contains('/') || trimmed.contains('?') || portText.isNotEmpty()
        if (!hasExplicitPathOrQuery && tld in NON_DOMAIN_FILE_EXTENSIONS) {
            return false
        }
        return true
    }

    fun buildNavigationOrSearchUrl(
        rawInput: String,
        searchUrlTemplate: String = "https://www.google.com/search?q=%s"
    ): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return trimmed
        if (trimmed.startsWith("http://", true) ||
            trimmed.startsWith("https://", true) ||
            trimmed.equals("about:blank", true)
        ) {
            return trimmed
        }
        if (isLikelyWebUrl(trimmed)) {
            val host = trimmed.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
            val scheme = if (host.equals("localhost", true) || IPV4_REGEX.matches(host)) "http" else "https"
            return "$scheme://$trimmed"
        }
        val encoded = java.net.URLEncoder.encode(trimmed, "UTF-8")
        return searchUrlTemplate.replace("%s", encoded)
    }

    fun extractDomain(url: String): String? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        return uri.host?.lowercase(Locale.US)?.removePrefix("www.")
    }

    fun deriveFileName(
        url: String,
        contentDisposition: String? = null,
        mimeType: String? = null,
        preferredTitle: String? = null
    ): String {
        // 1. Check RFC 5987 / standard Content-Disposition
        if (!contentDisposition.isNullOrBlank()) {
            val utf8Match = Regex("""filename\*\s*=\s*(?:UTF-8''|utf-8'')([^;\r\n]+)""")
                .find(contentDisposition)
            val rawName = utf8Match?.groupValues?.getOrNull(1)?.let {
                runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull()
            } ?: Regex("""filename\s*=\s*"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE)
                .find(contentDisposition)?.groupValues?.getOrNull(1)

            if (!rawName.isNullOrBlank()) {
                return sanitizeFileName(rawName)
            }
        }

        // 2. Extract from URL path
        val uri = runCatching { URI(url) }.getOrNull()
        val lastSegment = uri?.path
            ?.trimEnd('/')
            ?.substringAfterLast('/')
            ?.substringBefore('?')
            ?.substringBefore('#')
            ?.trim()

        val extFromMime = mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }

        if (!lastSegment.isNullOrBlank() && lastSegment.contains('.')) {
            return sanitizeFileName(lastSegment)
        }

        val base = sanitizeFileName(
            preferredTitle?.takeIf { it.isNotBlank() }
                ?: lastSegment?.takeIf { it.isNotBlank() }
                ?: "download_${System.currentTimeMillis()}"
        )

        val cleanBase = if (base.length > 80) base.take(80) else base
        return if (!extFromMime.isNullOrBlank() && !cleanBase.endsWith(".$extFromMime", true)) {
            "$cleanBase.$extFromMime"
        } else if (!cleanBase.contains('.')) {
            "$cleanBase.bin"
        } else {
            cleanBase
        }
    }

    fun sanitizeFileName(name: String): String {
        val cleaned = name.replace(Regex("""[\\/:*?"<>|\r\n\t]+"""), "_").trim()
        return cleaned.ifBlank { "download_${System.currentTimeMillis()}" }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "Unknown size"
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0) return "0 B/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0) return "--"
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return when {
            hrs > 0 -> String.format(Locale.US, "%dh %02dm", hrs, mins)
            mins > 0 -> String.format(Locale.US, "%dm %02ds", mins, secs)
            else -> String.format(Locale.US, "%ds", secs)
        }
    }

    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0) return ""
        val totalSec = durationMs / 1000
        val hrs = totalSec / 3600
        val mins = (totalSec % 3600) / 60
        val secs = totalSec % 60
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun formatResolutionWithQuality(width: Int?, height: Int?): String? {
        if (width == null || height == null || width <= 0 || height <= 0) return null
        val shortSide = minOf(width, height)
        val longSide = maxOf(width, height)
        val quality = when {
            shortSide >= 4320 || longSide >= 7680 -> "8K"
            shortSide >= 2160 || longSide >= 3840 -> "4K"
            shortSide >= 1440 || longSide >= 2560 -> "2K"
            shortSide >= 1080 -> "1080p"
            shortSide >= 720 -> "720p"
            shortSide >= 540 -> "540p"
            shortSide >= 480 -> "480p"
            shortSide >= 360 -> "360p"
            shortSide >= 240 -> "240p"
            else -> "${shortSide}p"
        }
        return "${width}×${height} · $quality"
    }

    fun normalizeResolutionLabel(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val match = Regex("""(\d{2,5})\s*[x×]\s*(\d{2,5})""", RegexOption.IGNORE_CASE).find(trimmed)
        if (match != null) {
            val w = match.groupValues[1].toIntOrNull()
            val h = match.groupValues[2].toIntOrNull()
            return formatResolutionWithQuality(w, h)
        }
        val pMatch = Regex("""^(\d{3,4})p$""", RegexOption.IGNORE_CASE).find(trimmed)
        if (pMatch != null) return "${pMatch.groupValues[1]}p"
        return null
    }

    fun extractHeightFromResolution(resolution: String?): Int {
        if (resolution.isNullOrBlank()) return 0
        val match = Regex("""(\d{2,5})\s*[x×]\s*(\d{2,5})""", RegexOption.IGNORE_CASE).find(resolution)
        if (match != null) {
            val w = match.groupValues[1].toIntOrNull() ?: 0
            val h = match.groupValues[2].toIntOrNull() ?: 0
            return minOf(w, h)
        }
        return Regex("""(\d{3,4})p""", RegexOption.IGNORE_CASE)
            .find(resolution)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }
}
