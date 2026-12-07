package com.example.media

import com.example.domain.model.DashManifestInfo
import com.example.domain.model.DashRepresentationInfo
import com.example.domain.model.HlsManifestInfo
import com.example.domain.model.HlsRenditionInfo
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
        val renditions = mutableListOf<HlsRenditionInfo>()
        val segments = mutableListOf<String>()
        var hasEncryption = false
        var encryptionMethod: String? = null
        var initSegmentUrl: String? = null
        var totalDurationSeconds = 0.0

        var pendingBandwidth = 0L
        var pendingResolution: String? = null
        var pendingCodecs: String? = null
        var pendingAudioGroup: String? = null
        var expectVariantUrl = false
        var expectSegmentUrl = false

        for (line in lines) {
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-KEY", ignoreCase = true) -> {
                    val method = extractAttribute(line, "METHOD")
                    if (!method.isNullOrBlank() && !method.equals("NONE", ignoreCase = true)) {
                        hasEncryption = true
                        encryptionMethod = method
                    }
                }
                line.startsWith("#EXT-X-MAP", ignoreCase = true) -> {
                    val uriAttr = extractAttribute(line, "URI")
                    if (!uriAttr.isNullOrBlank()) {
                        initSegmentUrl = resolveUrl(manifestUrl, uriAttr)
                    }
                }
                line.startsWith("#EXT-X-MEDIA", ignoreCase = true) -> {
                    val type = extractAttribute(line, "TYPE")?.uppercase() ?: ""
                    val groupId = extractAttribute(line, "GROUP-ID").orEmpty()
                    val name = extractAttribute(line, "NAME").orEmpty()
                    val lang = extractAttribute(line, "LANGUAGE")
                    val uriAttr = extractAttribute(line, "URI")
                    val isDefault = extractAttribute(line, "DEFAULT")?.equals("YES", ignoreCase = true) == true
                    if (type.isNotBlank()) {
                        renditions.add(
                            HlsRenditionInfo(
                                type = type,
                                groupId = groupId,
                                name = name.ifBlank { lang ?: type },
                                language = lang,
                                uri = uriAttr?.let { resolveUrl(manifestUrl, it) },
                                isDefault = isDefault
                            )
                        )
                    }
                }
                line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true) -> {
                    pendingBandwidth = extractAttribute(line, "BANDWIDTH")?.toLongOrNull() ?: 0L
                    pendingResolution = extractAttribute(line, "RESOLUTION")
                    pendingCodecs = extractAttribute(line, "CODECS")
                    pendingAudioGroup = extractAttribute(line, "AUDIO")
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
                            label = labelParts.joinToString(" • ").ifBlank { "Variant Stream" },
                            audioGroupId = pendingAudioGroup
                        )
                    )
                    expectVariantUrl = false
                    pendingBandwidth = 0L
                    pendingResolution = null
                    pendingCodecs = null
                    pendingAudioGroup = null
                }
                expectSegmentUrl -> {
                    segments.add(resolveUrl(manifestUrl, line))
                    expectSegmentUrl = false
                }
            }
        }

        // Attach companion audio rendition URI to variants when audioGroupId is present
        val audioRenditions = renditions.filter { it.type == "AUDIO" && !it.uri.isNullOrBlank() }
        val resolvedVariants = variants.map { v ->
            val matchedAudio = v.audioGroupId?.let { gid ->
                audioRenditions.firstOrNull { it.groupId == gid && it.isDefault }
                    ?: audioRenditions.firstOrNull { it.groupId == gid }
            } ?: audioRenditions.firstOrNull { it.isDefault }
            v.copy(audioTrackUrl = matchedAudio?.uri)
        }

        return HlsManifestInfo(
            masterUrl = manifestUrl,
            isMasterPlaylist = resolvedVariants.isNotEmpty(),
            hasEncryption = hasEncryption,
            encryptionMethod = encryptionMethod,
            variants = resolvedVariants.sortedByDescending { it.bandwidthBps },
            renditions = renditions,
            segmentUrls = segments,
            totalDurationMs = (totalDurationSeconds * 1000.0).toLong(),
            initSegmentUrl = initSegmentUrl
        )
    }

    fun parseDashManifest(manifestUrl: String, xmlContent: String): DashManifestInfo {
        val representations = mutableListOf<DashRepresentationInfo>()
        val audioRepresentations = mutableListOf<DashRepresentationInfo>()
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
                val adaptationContentType = parentAdaptation?.getAttribute("contentType")?.lowercase().orEmpty()
                val adaptationLang = parentAdaptation?.getAttribute("lang")?.takeIf { it.isNotBlank() }

                val id = rep.getAttribute("id").ifBlank { "rep_${representations.size + audioRepresentations.size + 1}" }
                val mime = rep.getAttribute("mimeType").ifBlank { adaptationMime }
                val codecs = rep.getAttribute("codecs").takeIf { it.isNotBlank() }
                val bandwidth = rep.getAttribute("bandwidth").toLongOrNull() ?: 0L
                val width = rep.getAttribute("width").toIntOrNull()
                val height = rep.getAttribute("height").toIntOrNull()
                val isAudio = mime.startsWith("audio/", true) || adaptationContentType == "audio"

                var baseUrl: String? = null
                val repBaseNodes = rep.getElementsByTagName("BaseURL")
                if (repBaseNodes.length > 0) {
                    val rawBase = repBaseNodes.item(0)?.textContent?.trim()
                    if (!rawBase.isNullOrBlank()) {
                        baseUrl = resolveUrl(manifestUrl, rawBase)
                    }
                } else {
                    val adaptBaseNodes = parentAdaptation?.getElementsByTagName("BaseURL")
                    if (adaptBaseNodes != null && adaptBaseNodes.length > 0) {
                        val rawBase = adaptBaseNodes.item(0)?.textContent?.trim()
                        if (!rawBase.isNullOrBlank()) {
                            baseUrl = resolveUrl(manifestUrl, rawBase)
                        }
                    }
                }

                // Resolve SegmentTemplate if BaseURL is absent
                val segTemplate = findChildOrParentElement(rep, parentAdaptation, "SegmentTemplate")
                var initUrl: String? = null
                val segUrls = mutableListOf<String>()
                if (segTemplate != null) {
                    val initTpl = segTemplate.getAttribute("initialization")
                    if (initTpl.isNotBlank()) {
                        initUrl = resolveUrl(
                            baseUrl ?: manifestUrl,
                            substituteTemplateVars(initTpl, id, bandwidth, 0, 0)
                        )
                    }
                    val mediaTpl = segTemplate.getAttribute("media")
                    val startNumber = segTemplate.getAttribute("startNumber").toIntOrNull() ?: 1
                    val timescale = segTemplate.getAttribute("timescale").toLongOrNull()?.coerceAtLeast(1L) ?: 1L
                    val segDur = segTemplate.getAttribute("duration").toLongOrNull() ?: 0L

                    val timelineNodes = segTemplate.getElementsByTagName("S")
                    if (mediaTpl.isNotBlank() && timelineNodes.length > 0) {
                        var timeCursor = 0L
                        var numberCursor = startNumber
                        for (tIdx in 0 until timelineNodes.length) {
                            val sElem = timelineNodes.item(tIdx) as? Element ?: continue
                            val tAttr = sElem.getAttribute("t").toLongOrNull()
                            if (tAttr != null) timeCursor = tAttr
                            val dAttr = sElem.getAttribute("d").toLongOrNull() ?: segDur
                            val rAttr = sElem.getAttribute("r").toIntOrNull() ?: 0
                            val repeats = rAttr.coerceIn(0, 500)
                            for (repStep in 0..repeats) {
                                val resolvedSeg = resolveUrl(
                                    baseUrl ?: manifestUrl,
                                    substituteTemplateVars(mediaTpl, id, bandwidth, numberCursor, timeCursor)
                                )
                                segUrls.add(resolvedSeg)
                                numberCursor++
                                timeCursor += dAttr
                            }
                        }
                    } else if (mediaTpl.isNotBlank() && segDur > 0L && durationMs > 0L) {
                        val totalTicks = (durationMs * timescale) / 1000L
                        val count = (totalTicks / segDur).toInt().coerceIn(1, 500)
                        for (idx in 0 until count) {
                            val num = startNumber + idx
                            val t = idx * segDur
                            segUrls.add(
                                resolveUrl(
                                    baseUrl ?: manifestUrl,
                                    substituteTemplateVars(mediaTpl, id, bandwidth, num, t)
                                )
                            )
                        }
                    }
                }

                val info = DashRepresentationInfo(
                    id = id,
                    mimeType = mime,
                    codecs = codecs,
                    bandwidthBps = bandwidth,
                    width = width,
                    height = height,
                    baseUrl = baseUrl,
                    isAudioOnly = isAudio,
                    language = adaptationLang,
                    segmentUrls = segUrls,
                    initSegmentUrl = initUrl
                )
                if (isAudio) {
                    audioRepresentations.add(info)
                } else {
                    representations.add(info)
                }
            }
        }

        return DashManifestInfo(
            manifestUrl = manifestUrl,
            durationMs = durationMs,
            hasContentProtection = hasContentProtection,
            representations = representations.sortedByDescending { it.bandwidthBps },
            audioRepresentations = audioRepresentations.sortedByDescending { it.bandwidthBps }
        )
    }

    private fun findChildOrParentElement(rep: Element, parent: Element?, tagName: String): Element? {
        val repNodes = rep.getElementsByTagName(tagName)
        if (repNodes.length > 0) return repNodes.item(0) as? Element
        val parentNodes = parent?.getElementsByTagName(tagName)
        if (parentNodes != null && parentNodes.length > 0) return parentNodes.item(0) as? Element
        return null
    }

    private fun substituteTemplateVars(
        template: String,
        repId: String,
        bandwidth: Long,
        number: Int,
        time: Long
    ): String {
        return template
            .replace("\$RepresentationID$", repId)
            .replace("\$Bandwidth$", bandwidth.toString())
            .replace("\$Number$", number.toString())
            .replace("\$Time$", time.toString())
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
