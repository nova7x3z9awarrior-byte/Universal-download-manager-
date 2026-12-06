package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.browser.AdBlockEngine
import com.example.browser.BlockReason
import com.example.data.local.AppDatabase
import com.example.data.local.entity.DownloadTaskEntity
import com.example.data.local.entity.WebsiteExceptionEntity
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.preferences.AppSettings
import com.example.domain.model.DownloadStatus
import com.example.domain.model.ScriptBlockingMode
import com.example.util.UrlValidationResult
import com.example.util.UrlValidator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UniversalDownloaderRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appName_isUniversalDownloader() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Universal Downloader", context.getString(R.string.app_name))
    }

    @Test
    fun urlValidator_rejectsUnsafeSchemesAndExtractsHttp() {
        val invalidJs = UrlValidator.validateHttpUrl("javascript:alert(1)")
        assertTrue(invalidJs is UrlValidationResult.Invalid)

        val valid = UrlValidator.validateHttpUrl("https://example.com/media/sample.mp4?dl=1")
        assertTrue(valid is UrlValidationResult.Valid)
        assertEquals("example.com", (valid as UrlValidationResult.Valid).host)

        val extracted = UrlValidator.extractFirstUrl("Check this out https://vimeo.com/123456 nice")
        assertEquals("https://vimeo.com/123456", extracted)
    }

    @Test
    fun adBlockEngine_blocksAdsAndRespectsWebsiteExceptions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = AdBlockEngine(context, OkHttpClient(), AppPreferencesRepository(context))
        val settings = AppSettings(
            adBlockEnabled = true,
            blockAdDomains = true,
            blockTrackingDomains = true,
            scriptBlockingMode = ScriptBlockingMode.STRICT,
            blockThirdPartyScripts = true
        )

        val adDecision = engine.evaluateRequest(
            requestUrl = "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
            pageUrl = "https://example.com/article",
            isScriptHint = true,
            settings = settings,
            exception = null
        )
        assertTrue(adDecision.shouldBlock)
        assertEquals(BlockReason.ADVERTISING, adDecision.reason)

        val thirdPartyScriptDecision = engine.evaluateRequest(
            requestUrl = "https://cdn.otherdomain.com/widget.js",
            pageUrl = "https://example.com/article",
            isScriptHint = true,
            settings = settings,
            exception = null
        )
        assertTrue(thirdPartyScriptDecision.shouldBlock)
        assertEquals(BlockReason.THIRD_PARTY_SCRIPT, thirdPartyScriptDecision.reason)

        val allowedByException = engine.evaluateRequest(
            requestUrl = "https://cdn.otherdomain.com/widget.js",
            pageUrl = "https://example.com/article",
            isScriptHint = true,
            settings = settings,
            exception = WebsiteExceptionEntity(domain = "example.com", allowThirdPartyScripts = true)
        )
        assertFalse(allowedByException.shouldBlock)
    }

    @Test
    fun roomDatabase_persistsDownloadTaskAcrossQueries() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.create(context)
        val task = DownloadTaskEntity(
            id = "test-task-1",
            url = "https://example.com/video.mp4",
            resolvedUrl = "https://example.com/video.mp4",
            title = "Sample Video",
            fileName = "video.mp4",
            destinationPath = "/tmp/video.mp4",
            mimeType = "video/mp4",
            platform = "Direct Media",
            status = DownloadStatus.QUEUED,
            totalBytes = 1024L
        )
        db.downloadTaskDao().upsert(task)
        val loaded = db.downloadTaskDao().getById("test-task-1")
        assertEquals("video.mp4", loaded?.fileName)
        assertEquals(DownloadStatus.QUEUED, loaded?.status)
        db.downloadTaskDao().deleteById("test-task-1")
        assertTrue(db.downloadTaskDao().observeAll().first().none { it.id == "test-task-1" })
        db.close()
    }

    @Test
    fun homeScreen_opensPasteLinkFirstAndNavigatesBetweenTabs() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("paste_link_input").assertIsDisplayed()
        composeRule.onNodeWithTag("analyze_download_button").assertIsDisplayed()

        composeRule.onNodeWithTag("paste_link_input").performTextInput("https://vimeo.com/76979871")
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_downloads").performClick()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("downloads_tab_all").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_files").performClick()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_browser_nav"))
        composeRule.onNodeWithTag("settings_browser_nav").assertIsDisplayed()
    }
}
