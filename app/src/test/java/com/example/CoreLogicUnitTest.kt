package com.example

import com.example.domain.model.BrowserMenuItemId
import com.example.download.DownloadEngine
import com.example.media.ManifestParsers
import com.example.util.UrlValidationResult
import com.example.util.UrlValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicUnitTest {

    @Test
    fun urlValidator_handlesHttpAndHttpsAndRejectsUnsafeSchemes() {
        assertTrue(UrlValidator.validateHttpUrl("javascript:alert(1)") is UrlValidationResult.Invalid)
        assertTrue(UrlValidator.validateHttpUrl("file:///etc/passwd") is UrlValidationResult.Invalid)
        assertTrue(UrlValidator.validateHttpUrl("") is UrlValidationResult.Invalid)

        val https = UrlValidator.validateHttpUrl("https://cdn.example.com/media/clip.mp4?token=abc")
        assertTrue(https is UrlValidationResult.Valid)
        assertEquals("cdn.example.com", (https as UrlValidationResult.Valid).host)

        val autoHttps = UrlValidator.validateHttpUrl("example.org/file.zip")
        assertTrue(autoHttps is UrlValidationResult.Valid)
        assertEquals("https://example.org/file.zip", (autoHttps as UrlValidationResult.Valid).normalizedUrl)
    }

    @Test
    fun urlValidator_extractsAndFormatsMetadataCorrectly() {
        val extracted = UrlValidator.extractFirstUrl("Watch this: https://vimeo.com/76979871 #video")
        assertEquals("https://vimeo.com/76979871", extracted)

        assertNull(UrlValidator.extractFirstUrl("no url here"))

        assertEquals(
            "video.mp4",
            UrlValidator.deriveFileName(
                url = "https://example.com/dl?id=1",
                contentDisposition = """attachment; filename="video.mp4"""",
                mimeType = "video/mp4"
            )
        )

        assertEquals("1.5 MB", UrlValidator.formatBytes(1572864L))
        assertEquals("2.0 MB/s", UrlValidator.formatSpeed(2L * 1024L * 1024L))
        assertEquals("1m 05s", UrlValidator.formatEta(65L))
        assertEquals("1:05", UrlValidator.formatDuration(65_000L))
    }

    @Test
    fun manifestParsers_parsesHlsMasterAndMediaPlaylists() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1.4d401e"
            low/prog.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2500000,RESOLUTION=1920x1080,CODECS="avc1.640028"
            high/prog.m3u8
        """.trimIndent()

        val parsedMaster = ManifestParsers.parseHlsPlaylist("https://cdn.example.com/live/master.m3u8", master)
        assertTrue(parsedMaster.isMasterPlaylist)
        assertFalse(parsedMaster.hasEncryption)
        assertEquals(2, parsedMaster.variants.size)
        assertEquals("1920x1080", parsedMaster.variants.first().resolution)
        assertEquals("https://cdn.example.com/live/high/prog.m3u8", parsedMaster.variants.first().url)

        val media = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXT-X-MAP:URI="init.mp4"
            #EXTINF:4.5,
            seg_01.ts
            #EXTINF:5.5,
            seg_02.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val parsedMedia = ManifestParsers.parseHlsPlaylist("https://cdn.example.com/vod/list.m3u8", media)
        assertFalse(parsedMedia.isMasterPlaylist)
        assertEquals(2, parsedMedia.segmentUrls.size)
        assertEquals(10_000L, parsedMedia.totalDurationMs)
        assertEquals("https://cdn.example.com/vod/init.mp4", parsedMedia.initSegmentUrl)

        val encrypted = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="https://keys.example.com/k"
            #EXTINF:6.0,
            enc_01.ts
        """.trimIndent()
        assertTrue(ManifestParsers.parseHlsPlaylist("https://cdn.example.com/enc.m3u8", encrypted).hasEncryption)
    }

    @Test
    fun manifestParsers_parsesDashManifestAndContentProtection() {
        val mpd = """
            <MPD mediaPresentationDuration="PT1M30S">
              <Period>
                <AdaptationSet mimeType="video/mp4">
                  <Representation id="v1" bandwidth="1500000" width="1280" height="720" codecs="avc1.4d401f">
                    <BaseURL>video_720p.mp4</BaseURL>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()

        val info = ManifestParsers.parseDashManifest("https://cdn.example.com/dash/manifest.mpd", mpd)
        assertFalse(info.hasContentProtection)
        assertEquals(90_000L, info.durationMs)
        assertEquals(1, info.representations.size)
        assertEquals(1280, info.representations.first().width)
        assertEquals("https://cdn.example.com/dash/video_720p.mp4", info.representations.first().baseUrl)

        val drmMpd = """
            <MPD mediaPresentationDuration="PT10S">
              <Period>
                <AdaptationSet mimeType="video/mp4">
                  <ContentProtection schemeIdUri="urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed"/>
                  <Representation id="v1" bandwidth="1000000"/>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()
        assertTrue(ManifestParsers.parseDashManifest("https://cdn.example.com/drm.mpd", drmMpd).hasContentProtection)
    }

    @Test
    fun downloadEngine_expandsBatchPatternRanges() {
        val expanded = DownloadEngine.expandBatchPattern("https://cdn.example.com/ep-[01-03].mp4")
        assertEquals(
            listOf(
                "https://cdn.example.com/ep-01.mp4",
                "https://cdn.example.com/ep-02.mp4",
                "https://cdn.example.com/ep-03.mp4"
            ),
            expanded
        )
        assertEquals(listOf("https://example.com/single.zip"), DownloadEngine.expandBatchPattern("https://example.com/single.zip"))
    }

    @Test
    fun browserMenuItemId_parsesAndPreservesCustomOrder() {
        val customCsv = "SETTINGS,INCOGNITO,NEW_TAB"
        val parsed = BrowserMenuItemId.parseOrderCsv(customCsv)
        assertEquals(BrowserMenuItemId.defaultOrder.size, parsed.size)
        assertEquals(BrowserMenuItemId.SETTINGS, parsed[0])
        assertEquals(BrowserMenuItemId.INCOGNITO, parsed[1])
        assertEquals(BrowserMenuItemId.NEW_TAB, parsed[2])
        assertEquals(BrowserMenuItemId.defaultOrder.size, BrowserMenuItemId.toOrderCsv(parsed).split(',').size)
    }

    @Test
    fun urlValidator_normalizesRealVideoResolutionsAndRejectsUnknown() {
        assertEquals("1280×720 · 720p", UrlValidator.formatResolutionWithQuality(1280, 720))
        assertEquals("1920×1080 · 1080p", UrlValidator.formatResolutionWithQuality(1920, 1080))
        assertEquals("2560×1440 · 2K", UrlValidator.formatResolutionWithQuality(2560, 1440))
        assertEquals("3840×2160 · 4K", UrlValidator.formatResolutionWithQuality(3840, 2160))
        assertNull(UrlValidator.formatResolutionWithQuality(0, 720))
        assertNull(UrlValidator.formatResolutionWithQuality(-1, -1))

        assertEquals("1280×720 · 720p", UrlValidator.normalizeResolutionLabel("1280x720"))
        assertEquals("1920×1080 · 1080p", UrlValidator.normalizeResolutionLabel("1920×1080"))
        assertEquals(720, UrlValidator.extractHeightFromResolution("1280×720 · 720p"))
        assertEquals(2160, UrlValidator.extractHeightFromResolution("3840×2160 · 4K"))
        assertNull(UrlValidator.normalizeResolutionLabel("HD unknown"))
    }

    @Test
    fun downloadEngine_checksPartialCompatibilityAndHeadersAndExport() {
        assertTrue(
            DownloadEngine.isPartialCompatible(
                existingETag = "\"abc\"",
                existingLastModified = "Mon, 01 Jan 2026 00:00:00 GMT",
                existingTotalBytes = 5000L,
                newETag = "\"abc\"",
                newLastModified = "Mon, 01 Jan 2026 00:00:00 GMT",
                newTotalBytes = 5000L
            )
        )
        assertFalse(
            DownloadEngine.isPartialCompatible(
                existingETag = "\"abc\"",
                existingLastModified = null,
                existingTotalBytes = 5000L,
                newETag = "\"xyz\"",
                newLastModified = null,
                newTotalBytes = 5000L
            )
        )
        assertFalse(
            DownloadEngine.isPartialCompatible(
                existingETag = "\"abc\"",
                existingLastModified = null,
                existingTotalBytes = 5000L,
                newETag = "\"abc\"",
                newLastModified = null,
                newTotalBytes = 6000L
            )
        )
        assertFalse(
            DownloadEngine.isPartialCompatible(
                existingETag = null,
                existingLastModified = "Mon, 01 Jan 2026 00:00:00 GMT",
                existingTotalBytes = 5000L,
                newETag = null,
                newLastModified = "Tue, 02 Jan 2026 00:00:00 GMT",
                newTotalBytes = 5000L
            )
        )

        val headersFromLines = DownloadEngine.parseCustomHeaders("X-Auth: secret\nOrigin: https://site.test")
        assertEquals("secret", headersFromLines["X-Auth"])
        assertEquals("https://site.test", headersFromLines["Origin"])

        val task = com.example.data.local.entity.DownloadTaskEntity(
            id = "t1",
            url = "https://site.test/watch",
            resolvedUrl = "https://cdn.site.test/video.mp4",
            title = "Video",
            fileName = "video.mp4",
            destinationPath = "/downloads/video.mp4",
            mimeType = "video/mp4",
            platform = "Direct",
            status = com.example.domain.model.DownloadStatus.PAUSED,
            sourcePageUrl = "https://site.test/watch",
            refererUrl = "https://site.test/"
        )
        val exported = DownloadEngine.formatTaskExportText(task)
        assertTrue(exported.contains("File: video.mp4"))
        assertTrue(exported.contains("Download URL: https://site.test/watch"))
        assertTrue(exported.contains("Resolved URL: https://cdn.site.test/video.mp4"))
        assertTrue(exported.contains("Referer: https://site.test/"))
    }
}

