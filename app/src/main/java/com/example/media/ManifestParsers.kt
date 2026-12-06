package com.example.media

import com.example.domain.model.DashManifestInfo
import com.example.domain.model.DashRepresentationInfo
import com.example.domain.model.HlsManifestInfo
import com.example.domain.model.HlsVariantInfo
import com.example.util.UrlValidator
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory

object ManifestParsers {

    fun parseHlsPlaylist(manifestUrl: String, content: String): HlsManifestInfo {
        val lines = content.lineSequence().map { it.trim() }.toList()
        val variants = mutableListOf<HlsVariantInfo>()
        val segments = mutableListOf<String>()
        var hasEncryption = false
        var initSegmentUrl: String? = null
        var totalDurationSeconds = 0.0

        var pendingBandwidth = 0L
        var pendingResolution: String? = null
        var pendingCodecs: String? = null
        var expectVariantUrl = false
        var expectSegmentUrl = false

        for (line in lines) {
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-KEY", ignoreCase = true) -> {
                    val method = extractAttribute(line, "METHOD")
                    if (!method.isNullOrBlank() && !method.equals("NONE", ignoreCase = true)) {
                        hasEncryption = true
                    }
                }
                line.startsWith("#EXT-X-MAP", ignoreCase = true) -> {
                    val uriAttr = extractAttribute(line, "URI")
                    if (!uriAttr.isNullOrBlank()) {
                        initSegmentUrl = resolveUrl(manifestUrl, uriAttr)
                    }
                }
                line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true) -> {
                    pendingBandwidth = extractAttribute(line, "BANDWIDTH")?.toLongOrNull() ?: 0L
                    pendingResolution = extractAttribute(line, "RESOLUTION")
                    pendingCodecs = extractAttribute(line, "CODECS")
                    expectVariantUrl = true
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val dur = line.removePrefix("#EXTINF:").substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                    totalDurationSeconds += dur
                    expectSegmentUrl = true
                }
                line.startsWith("#") -> {
                    // Other directive tag
                }
                expectVariantUrl -> {
                    val resolved = resolveUrl(manifestUrl, line)
                    val normalizedRes = UrlValidator.normalizeResolutionLabel(pendingResolution)
                    val labelParts = listOfNotNull(
                        normalizedRes ?: pendingResolution,
                        if (pendingBandwidth > 0) "${pendingBandwidth / 1000} kbps" else null
                    )
                    variants.add(
                        HlsVariantInfo(
                            url = resolved,
                            bandwidthBps = pendingBandwidth,
                            resolution = pendingResolution,
                            formattedResolution = normalizedRes,
                            codecs = pendingCodecs,
                            label = labelParts.joinToString(" • ").ifBlank { "Variant Stream" }
                        )
                    )
                    expectVariantUrl = false
                    pendingBandwidth = 0L
                    pendingResolution = null
                    pendingCodecs = null
                }
                expectSegmentUrl -> {
                    segments.add(resolveUrl(manifestUrl, line))
                    expectSegmentUrl = false
                }
            }
        }

        return HlsManifestInfo(
            masterUrl = manifestUrl,
            isMasterPlaylist = variants.isNotEmpty(),
            hasEncryption = hasEncryption,
            variants = variants.sortedByDescending { it.bandwidthBps },
            segmentUrls = segments,
            totalDurationMs = (totalDurationSeconds * 1000.0).toLong(),
            initSegmentUrl = initSegmentUrl
        )
    }

    fun parseDashManifest(manifestUrl: String, xmlContent: String): DashManifestInfo {
        val representations = mutableListOf<DashRepresentationInfo>()
        var durationMs = 0L
        var hasContentProtection = false

        runCatching {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
            }
            val builder = factory.newDocumentBuilder()
            val doc = builder.parse(InputSource(StringReader(xmlContent)))
            val root = doc.documentElement

            if (root.tagName.equals("MPD", ignoreCase = true)) {
                val rawDur = root.getAttribute("mediaPresentationDuration")
                if (rawDur.isNotBlank()) {
                    durationMs = parseIso8601DurationMs(rawDur)
                }
            }

            if (doc.getElementsByTagName("ContentProtection").length > 0) {
                hasContentProtection = true
            }

            val repNodes = doc.getElementsByTagName("Representation")
            for (i in 0 until repNodes.length) {
                val rep = repNodes.item(i) as? Element ?: continue
                val parentAdaptation = rep.parentNode as? Element
                val adaptationMime = parentAdaptation?.getAttribute("mimeType")?.takeIf { it.isNotBlank() } ?: "video/mp4"
                val id = rep.getAttribute("id").ifBlank { "rep_${representations.size + 1}" }
                val mime = rep.getAttribute("mimeType").ifBlank { adaptationMime }
                val codecs = rep.getAttribute("codecs").takeIf { it.isNotBlank() }
                val bandwidth = rep.getAttribute("bandwidth").toLongOrNull() ?: 0L
                val width = rep.getAttribute("width").toIntOrNull()
                val height = rep.getAttribute("height").toIntOrNull()

                var baseUrl: String? = null
                val baseNodes = rep.getElementsByTagName("BaseURL")
                if (baseNodes.length > 0) {
                    val rawBase = baseNodes.item(0)?.textContent?.trim()
                    if (!rawBase.isNullOrBlank()) {
                        baseUrl = resolveUrl(manifestUrl, rawBase)
                    }
                }

                representations.add(
                    DashRepresentationInfo(
                        id = id,
                        mimeType = mime,
                        codecs = codecs,
                        bandwidthBps = bandwidth,
                        width = width,
                        height = height,
                        baseUrl = baseUrl
                    )
                )
            }
        }

        return DashManifestInfo(
            manifestUrl = manifestUrl,
            durationMs = durationMs,
            hasContentProtection = hasContentProtection,
            representations = representations.sortedByDescending { it.bandwidthBps }
        )
    }

    fun parseIso8601DurationMs(iso: String): Long {
        val regex = Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?""", RegexOption.IGNORE_CASE)
        val match = regex.find(iso.trim()) ?: return 0L
        val hours = match.groupValues[1].toDoubleOrNull() ?: 0.0
        val minutes = match.groupValues[2].toDoubleOrNull() ?: 0.0
        val seconds = match.groupValues[3].toDoubleOrNull() ?: 0.0
        return ((hours * 3600.0 + minutes * 60.0 + seconds) * 1000.0).toLong()
    }

    fun resolveUrl(baseUrl: String, relativeOrAbsolute: String): String {
        val trimmed = relativeOrAbsolute.trim()
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            return trimmed
        }
        return runCatching { URI(baseUrl).resolve(trimmed).toString() }.getOrDefault(trimmed)
    }

    private fun extractAttribute(line: String, key: String): String? {
        val quoted = Regex("""$key="([^"]*)"""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)
        if (quoted != null) return quoted
        return Regex("""$key=([^,\s]+)""", RegexOption.IGNORE_CASE).find(line)?.groupValues?.getOrNull(1)
    }
}
