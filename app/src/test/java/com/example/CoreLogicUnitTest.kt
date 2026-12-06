package com.example

import com.example.util.UrlValidationResult
import com.example.util.UrlValidator
import org.junit.Assert.assertEquals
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

        assertEquals("video.mp4", UrlValidator.deriveFileName(
            url = "https://example.com/dl?id=1",
            contentDisposition = """attachment; filename="video.mp4"""",
            mimeType = "video/mp4"
        ))

        assertEquals("1.5 MB", UrlValidator.formatBytes(1572864L))
        assertEquals("2.0 MB/s", UrlValidator.formatSpeed(2L * 1024L * 1024L))
        assertEquals("1m 05s", UrlValidator.formatEta(65L))
        assertEquals("1:05", UrlValidator.formatDuration(65_000L))
    }
}
