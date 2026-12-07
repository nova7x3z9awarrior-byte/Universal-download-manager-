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

    @Test
    fun urlValidator_routesGoogleSearchQueriesVsDirectUrls() {
        assertFalse(UrlValidator.isLikelyWebUrl("kotlin flows tutorial"))
        assertFalse(UrlValidator.isLikelyWebUrl("version 2.0"))
        assertFalse(UrlValidator.isLikelyWebUrl("node.js"))
        assertFalse(UrlValidator.isLikelyWebUrl("main.kt"))
        assertTrue(UrlValidator.isLikelyWebUrl("example.com"))
        assertTrue(UrlValidator.isLikelyWebUrl("localhost:8080"))
        assertTrue(UrlValidator.isLikelyWebUrl("192.168.1.10/status"))

        assertEquals(
            "https://www.google.com/search?q=kotlin+flows+tutorial",
            UrlValidator.buildNavigationOrSearchUrl("kotlin flows tutorial")
        )
        assertEquals(
            "https://www.google.com/search?q=node.js",
            UrlValidator.buildNavigationOrSearchUrl("node.js")
        )
        assertEquals(
            "https://example.com/watch?v=1",
            UrlValidator.buildNavigationOrSearchUrl("example.com/watch?v=1")
        )
        assertEquals(
            "http://localhost:8080",
            UrlValidator.buildNavigationOrSearchUrl("localhost:8080")
        )
    }

    @Test
    fun manifestParsers_parsesHlsCompanionAudioAndDashSegmentTemplate() {
        val hlsWithAudio = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud-hi",NAME="English",DEFAULT=YES,URI="audio/eng.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=3200000,RESOLUTION=1920x1080,AUDIO="aud-hi"
            video/1080p.m3u8
        """.trimIndent()
        val parsedHls = ManifestParsers.parseHlsPlaylist("https://cdn.example.com/hls/master.m3u8", hlsWithAudio)
        assertTrue(parsedHls.isMasterPlaylist)
        assertEquals(1, parsedHls.variants.size)
        assertEquals("aud-hi", parsedHls.variants.first().audioGroupId)
        assertEquals("https://cdn.example.com/hls/audio/eng.m3u8", parsedHls.variants.first().audioTrackUrl)

        val dashWithAudio = """
            <MPD mediaPresentationDuration="PT20S">
              <Period>
                <AdaptationSet mimeType="video/mp4">
                  <SegmentTemplate initialization="v_init.mp4" media="v_seg_${'$'}Number${'$'}.m4s" startNumber="1" timescale="1000" duration="10000"/>
                  <Representation id="v1080" bandwidth="2500000" width="1920" height="1080"/>
                </AdaptationSet>
                <AdaptationSet mimeType="audio/mp4" lang="en">
                  <Representation id="a128" bandwidth="128000">
                    <BaseURL>audio_en.m4a</BaseURL>
                  </Representation>
                </AdaptationSet>
              </Period>
            </MPD>
        """.trimIndent()
        val parsedDash = ManifestParsers.parseDashManifest("https://cdn.example.com/dash/stream.mpd", dashWithAudio)
        assertEquals(1, parsedDash.representations.size)
        assertEquals(1, parsedDash.audioRepresentations.size)
        assertEquals("https://cdn.example.com/dash/audio_en.m4a", parsedDash.audioRepresentations.first().baseUrl)
        assertEquals("https://cdn.example.com/dash/v_init.mp4", parsedDash.representations.first().initSegmentUrl)
        assertEquals(listOf("https://cdn.example.com/dash/v_seg_1.m4s", "https://cdn.example.com/dash/v_seg_2.m4s"), parsedDash.representations.first().segmentUrls)
    }

    @Test
    fun browserMediaDetector_sortsSizeDescendingLargestFirstAndUnknownLast() {
        val small = com.example.domain.model.DetectedBrowserMedia(
            id = "small",
            url = "https://cdn.example.com/small.mp4",
            pageUrl = "https://example.com",
            pageTitle = "Small",
            fileName = "small.mp4",
            mimeType = "video/mp4",
            kind = com.example.domain.model.MediaFormatKind.VIDEO_WITH_AUDIO,
            contentLengthBytes = 500_000L
        )
        val unknown = com.example.domain.model.DetectedBrowserMedia(
            id = "unknown",
            url = "https://cdn.example.com/stream.m3u8",
            pageUrl = "https://example.com",
            pageTitle = "Unknown",
            fileName = "stream.m3u8",
            mimeType = "application/vnd.apple.mpegurl",
            kind = com.example.domain.model.MediaFormatKind.VIDEO_WITH_AUDIO,
            contentLengthBytes = null
        )
        val large = com.example.domain.model.DetectedBrowserMedia(
            id = "large",
            url = "https://cdn.example.com/large.mp4",
            pageUrl = "https://example.com",
            pageTitle = "Large",
            fileName = "large.mp4",
            mimeType = "video/mp4",
            kind = com.example.domain.model.MediaFormatKind.VIDEO_WITH_AUDIO,
            contentLengthBytes = 25_000_000L
        )

        val sortedDesc = com.example.browser.BrowserMediaDetector.sortMediaList(
            listOf(small, unknown, large),
            com.example.domain.model.MediaSortMode.SIZE_DESC
        )
        assertEquals(listOf("large", "small", "unknown"), sortedDesc.map { it.id })

        val sortedAsc = com.example.browser.BrowserMediaDetector.sortMediaList(
            listOf(large, unknown, small),
            com.example.domain.model.MediaSortMode.SIZE_ASC
        )
        assertEquals(listOf("small", "large", "unknown"), sortedAsc.map { it.id })
    }

    @Test
    fun browserMediaDetector_classifiesMediaSegmentsAndAdUrlsAccurately() {
        assertTrue(com.example.browser.BrowserMediaDetector.isStreamSegmentChunk("https://cdn.example.com/hls/seg_00012.ts"))
        assertTrue(com.example.browser.BrowserMediaDetector.isStreamSegmentChunk("https://cdn.example.com/dash/video_1.m4s?token=x"))
        assertFalse(com.example.browser.BrowserMediaDetector.isStreamSegmentChunk("https://cdn.example.com/movies/full_movie.ts"))

        assertTrue(com.example.browser.BrowserMediaDetector.isLikelyAdMediaUrl("https://doubleclick.net/video/preroll.mp4", "https://example.com/watch"))
        assertTrue(com.example.browser.BrowserMediaDetector.isLikelyAdMediaUrl("https://other.cdn/preroll/promo.mp4", "https://example.com/watch"))
        assertFalse(com.example.browser.BrowserMediaDetector.isLikelyAdMediaUrl("https://video-cdn.example.net/stream/720p.mp4", "https://example.com/watch"))

        assertFalse(
            com.example.browser.BrowserMediaDetector.isVerifiedDownloadableMime(
                finalMime = "text/html",
                targetLowerUrl = "https://example.com/player",
                kind = com.example.domain.model.MediaFormatKind.VIDEO_WITH_AUDIO,
                isHls = false,
                isDash = false
            )
        )
        assertFalse(
            com.example.browser.BrowserMediaDetector.isVerifiedDownloadableMime(
                finalMime = "application/javascript",
                targetLowerUrl = "https://example.com/app",
                kind = com.example.domain.model.MediaFormatKind.OTHER,
                isHls = false,
                isDash = false
            )
        )
        assertTrue(
            com.example.browser.BrowserMediaDetector.isVerifiedDownloadableMime(
                finalMime = "video/mp4",
                targetLowerUrl = "https://cdn.example.com/watch?id=99",
                kind = com.example.domain.model.MediaFormatKind.VIDEO_WITH_AUDIO,
                isHls = false,
                isDash = false
            )
        )
    }

    @Test
    fun appThemeAndSettings_defaultToLightBlueAndBuildDistinctPalettes() {
        val defaults = com.example.data.preferences.AppSettings()
        assertEquals(com.example.domain.model.ThemeMode.LIGHT, defaults.themeMode)
        assertEquals(com.example.domain.model.AccentColorOption.BLUE, defaults.accentColor)
        assertEquals(com.example.domain.model.BackButtonBehavior.PREVIOUS_TAB_THEN_EXIT, defaults.backButtonBehavior)

        val lightBlue = com.example.ui.theme.buildUdmColors(
            isDark = false,
            accentOption = com.example.domain.model.AccentColorOption.BLUE
        )
        assertFalse(lightBlue.isDark)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFFFFFF), lightBlue.bgMain)
        assertEquals(androidx.compose.ui.graphics.Color.White, lightBlue.onAccent)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF2196F3), lightBlue.accent)

        val darkEmerald = com.example.ui.theme.buildUdmColors(
            isDark = true,
            accentOption = com.example.domain.model.AccentColorOption.EMERALD
        )
        assertTrue(darkEmerald.isDark)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF000000), darkEmerald.bgMain)
        assertEquals(androidx.compose.ui.graphics.Color.White, darkEmerald.onAccent)
        assertEquals(
            androidx.compose.ui.graphics.Color(com.example.domain.model.AccentColorOption.EMERALD.primaryHex),
            darkEmerald.accent
        )
    }
}


