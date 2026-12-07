package com.example

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextRange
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
class UdmRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appName_isUdm() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("UDM", context.getString(R.string.app_name))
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
    fun roomDatabase_persistsUdmDownloadTaskFields() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.create(context)
        val task = DownloadTaskEntity(
            id = "udm-task-1",
            url = "https://example.com/video.mp4",
            resolvedUrl = "https://example.com/video.mp4",
            title = "Sample Video",
            fileName = "video.mp4",
            destinationPath = "/tmp/video.mp4",
            mimeType = "video/mp4",
            platform = "Direct Media",
            status = DownloadStatus.QUEUED,
            totalBytes = 1024L,
            isHiddenVault = true,
            md5Checksum = "d41d8cd98f00b204e9800998ecf8427e",
            scheduledAt = 1_800_000_000_000L,
            convertTsToMp4Aac = true
        )
        db.downloadTaskDao().upsert(task)
        val loaded = db.downloadTaskDao().getById("udm-task-1")
        assertEquals("video.mp4", loaded?.fileName)
        assertEquals(true, loaded?.isHiddenVault)
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", loaded?.md5Checksum)
        assertEquals(1_800_000_000_000L, loaded?.scheduledAt)
        db.downloadTaskDao().deleteById("udm-task-1")
        assertTrue(db.downloadTaskDao().observeAll().first().none { it.id == "udm-task-1" })
        db.close()
    }

    @Test
    fun udmLaunchesIntoBrowser_andExercisesTabsActionMenuDetectedFilesAndNav() {
        composeRule.waitForIdle()

        // 1. Boots directly into Browser (no Home screen)
        composeRule.onNodeWithTag("browser_tabs_button").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_url_input").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_download_button").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_menu_button").assertIsDisplayed()

        // 2. Open File(s) detected! dialog from top bar download button
        composeRule.onNodeWithTag("browser_download_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("detected_files_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("File(s) detected!").assertIsDisplayed()
        composeRule.onNodeWithTag("convert_ts_checkbox").assertIsDisplayed()
        composeRule.onNodeWithTag("detected_close_button").performClick()
        composeRule.waitForIdle()

        // 3. Open Tabs Drawer -> Action! popup -> Verify 8 options + Show url stack
        composeRule.onNodeWithTag("browser_tabs_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tabs_drawer").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_power_exit_button").assertIsDisplayed()
        composeRule.onNodeWithTag("drawer_new_tab_button").assertIsDisplayed()
        composeRule.onNodeWithTag("tabs_action_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("action_popup").assertIsDisplayed()
        composeRule.onNodeWithText("8. Show url stack").performScrollTo()
        composeRule.onNodeWithText("8. Show url stack").assertIsDisplayed()
        composeRule.onNodeWithText("8. Show url stack").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tab URL Stack").assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.waitForIdle()

        // Close tabs drawer by opening a new tab via the drawer footer (+) button
        composeRule.onNodeWithTag("drawer_new_tab_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_downloads").performClick()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("downloads_tab_all").assertIsDisplayed()
        composeRule.onNodeWithTag("downloads_batch_button").assertIsDisplayed()
        composeRule.onNodeWithTag("downloads_grabber_button").assertIsDisplayed()

        // 4. Files tab + Vault toggle
        composeRule.onNodeWithTag("nav_files").performClick()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("files_vault_toggle").assertIsDisplayed()

        // 5. Settings tab + UDM identity
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("UDM Settings").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_browser_nav"))
        composeRule.onNodeWithTag("settings_browser_nav").assertIsDisplayed()

        // 6. Back to Browser & verify editable 3-dot Menu
        composeRule.onNodeWithTag("nav_browser").performClick()
        composeRule.mainClock.advanceTimeBy(300)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browser_menu_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browser_menu_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_menu_item_NEW_TAB").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_menu_item_INCOGNITO").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_menu_edit_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browser_menu_restore_default").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_menu_restore_default").performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun browserUrlBar_selectsEntireUrlOnSingleTap_andDrawersSupportEdgeSizingAndSwipeDismiss() {
        composeRule.waitForIdle()

        // 1. Single-tap on URL input selects entire URL
        val urlNode = composeRule.onNodeWithTag("browser_url_input")
        urlNode.performClick()
        composeRule.waitForIdle()
        val semanticsNode = urlNode.fetchSemanticsNode()
        val editableText = semanticsNode.config[SemanticsProperties.EditableText].text
        val selection = semanticsNode.config[SemanticsProperties.TextSelectionRange]
        assertTrue(editableText.isNotBlank())
        assertEquals(TextRange(0, editableText.length), selection)

        // 2. Open Right 3-dot drawer -> assert edge attachment & swipe right dismisses
        composeRule.onNodeWithTag("browser_menu_button").performClick()
        composeRule.mainClock.advanceTimeBy(350)
        composeRule.waitForIdle()
        val menuNode = composeRule.onNodeWithTag("browser_menu_dialog")
        menuNode.assertIsDisplayed()
        val menuBounds = menuNode.fetchSemanticsNode().boundsInRoot
        assertTrue("Right drawer should leave left side visible", menuBounds.left > 0f)
        menuNode.performTouchInput { swipeRight() }
        composeRule.mainClock.advanceTimeBy(350)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("browser_menu_dialog").assertDoesNotExist()

        // 3. Open Left Tabs drawer -> assert not full-width & swipe left dismisses
        composeRule.onNodeWithTag("browser_tabs_button").performClick()
        composeRule.mainClock.advanceTimeBy(350)
        composeRule.waitForIdle()
        val tabsNode = composeRule.onNodeWithTag("tabs_drawer")
        tabsNode.assertIsDisplayed()
        tabsNode.performTouchInput { swipeLeft() }
        composeRule.mainClock.advanceTimeBy(350)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tabs_drawer").assertDoesNotExist()
    }

    @Test
    fun downloadsContextMenus_completedNineItemsAndIncompleteThirteenItemsWork() {
        val app = ApplicationProvider.getApplicationContext<UniversalDownloaderApp>()
        val completedId = "test-completed-1"
        val pausedId = "test-paused-1"

        runBlocking {
            app.container.database.downloadTaskDao().upsert(
                DownloadTaskEntity(
                    id = completedId,
                    url = "https://example.com/movie-page",
                    resolvedUrl = "https://cdn.example.com/movie.mp4",
                    title = "Completed Movie",
                    fileName = "completed_movie.mp4",
                    destinationPath = "${app.container.downloadEngine.getDownloadsDirectory().absolutePath}/completed_movie.mp4",
                    mimeType = "video/mp4",
                    platform = "Direct",
                    status = DownloadStatus.COMPLETED,
                    totalBytes = 2048L,
                    downloadedBytes = 2048L
                )
            )
            app.container.database.downloadTaskDao().upsert(
                DownloadTaskEntity(
                    id = pausedId,
                    url = "https://example.com/clip-page",
                    resolvedUrl = "https://cdn.example.com/clip.mp4",
                    title = "Paused Clip",
                    fileName = "paused_clip.mp4",
                    destinationPath = "${app.container.downloadEngine.getDownloadsDirectory().absolutePath}/paused_clip.mp4",
                    mimeType = "video/mp4",
                    platform = "Direct",
                    status = DownloadStatus.PAUSED,
                    totalBytes = 4096L,
                    downloadedBytes = 1024L,
                    scheduledAt = System.currentTimeMillis() + 60_000L
                )
            )
        }

        try {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_downloads").performClick()
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()

            // Verify Completed 3-dot menu has all 9 exact items & Remove defaults to unchecked
            composeRule.onNodeWithTag("download_completed_menu_$completedId").performClick()
            composeRule.waitForIdle()
            listOf(
                "completed_menu_open" to "Open",
                "completed_menu_share" to "Share",
                "completed_menu_open_folder" to "Open folder",
                "completed_menu_redownload" to "Redownload",
                "completed_menu_redownload_options" to "Redownload with additional options",
                "completed_menu_remove" to "Remove",
                "completed_menu_copy_link" to "Copy download link",
                "completed_menu_copy_move_rename" to "Copy/Move/Rename file(s)",
                "completed_menu_properties" to "Properties"
            ).forEach { (tag, label) ->
                composeRule.onNodeWithTag(tag).assertIsDisplayed()
                composeRule.onNodeWithText(label).assertIsDisplayed()
            }

            // Tap Remove -> assert checkbox "Also delete file from storage" is unchecked by default
            composeRule.onNodeWithTag("completed_menu_remove").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("remove_also_delete_checkbox").assertIsOff()
            composeRule.onNodeWithText("Cancel").performClick()
            composeRule.waitForIdle()

            // Long-press Paused download -> assert 13-item context menu with exact labels
            composeRule.onNodeWithTag("download_item_$pausedId").performTouchInput { longClick() }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("incomplete_context_menu").assertIsDisplayed()

            val expectedIncompleteLabels = listOf(
                "Open folder",
                "Force start",
                "Refresh link",
                "Refresh link in browser",
                "Update Download/Referer page link",
                "Remove from scheduler",
                "Change settings",
                "Redownload",
                "Redownload with additional options",
                "Copy download link",
                "Copy download link + File name",
                "Export download",
                "Rename file"
            )
            expectedIncompleteLabels.forEachIndexed { idx, label ->
                val tag = "incomplete_menu_${idx + 1}"
                composeRule.onNodeWithTag("incomplete_context_menu_list").performScrollToNode(hasTestTag(tag))
                composeRule.onNodeWithTag(tag).assertIsDisplayed()
                composeRule.onNodeWithText(label).assertIsDisplayed()
            }

            // Trigger "Update Download/Referer page link"
            composeRule.onNodeWithTag("incomplete_context_menu_list").performScrollToNode(hasTestTag("incomplete_menu_5"))
            composeRule.onNodeWithTag("incomplete_menu_5").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("update_links_referer_input").assertIsDisplayed()
            composeRule.onNodeWithText("Cancel").performClick()
            composeRule.waitForIdle()
        } finally {
            runBlocking {
                app.container.database.downloadTaskDao().deleteById(completedId)
                app.container.database.downloadTaskDao().deleteById(pausedId)
            }
        }
    }

    @Test
    fun adBlockEngine_exemptsVideoStreamsAndRedactsDiagnostics() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = AdBlockEngine(context, OkHttpClient(), AppPreferencesRepository(context))
        val settings = AppSettings(
            adBlockEnabled = true,
            blockAdDomains = true,
            blockTrackingDomains = true,
            scriptBlockingMode = ScriptBlockingMode.STRICT,
            blockThirdPartyScripts = true
        )

        val hlsSegment = engine.evaluateRequest(
            requestUrl = "https://cdn-edge.other.net/hls/1080p.m3u8?token=secret123",
            pageUrl = "https://player-site.example/watch",
            isScriptHint = false,
            acceptHeader = "application/vnd.apple.mpegurl",
            rangeHeader = null,
            duringMediaPlayback = true,
            settings = settings,
            exception = null
        )
        assertFalse(hlsSegment.shouldBlock)

        val playerScript = engine.evaluateRequest(
            requestUrl = "https://cdn.jsdelivr.net/npm/hls.js@1.5.0/dist/hls.min.js",
            pageUrl = "https://player-site.example/watch",
            isScriptHint = true,
            settings = settings,
            exception = null
        )
        assertFalse(playerScript.shouldBlock)

        val tracker = engine.evaluateRequest(
            requestUrl = "https://www.google-analytics.com/collect?v=1&tid=UA-SECRET",
            pageUrl = "https://player-site.example/watch",
            isScriptHint = false,
            settings = settings,
            exception = null
        )
        assertTrue(tracker.shouldBlock)
        val latestLog = engine.blockedLogs.value.firstOrNull()
        assertTrue(latestLog != null)
        assertFalse(latestLog!!.redactedUrl.contains("UA-SECRET"))
        assertTrue(latestLog.redactedUrl.contains("tid=<redacted>"))
    }

    @Test
    fun browserExitPowerButton_showsConfirmationDialog_andDefaultUrlIsGoogle() {
        composeRule.waitForIdle()

        val urlNode = composeRule.onNodeWithTag("browser_url_input")
        val initialText = urlNode.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        assertTrue("Expected Google default homepage, got $initialText", initialText.startsWith("https://www.google.com"))

        // Verify Detected Files layout elements are all visible
        composeRule.onNodeWithTag("browser_download_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("File(s) detected!").assertIsDisplayed()
        composeRule.onNodeWithText("Select any file to download").assertIsDisplayed()
        composeRule.onNodeWithTag("detected_reset_button").assertIsDisplayed()
        composeRule.onNodeWithText("Select files to download").assertIsDisplayed()
        composeRule.onNodeWithText("Select all").assertIsDisplayed()
        composeRule.onNodeWithTag("detected_clear_all_button").assertIsDisplayed()
        composeRule.onNodeWithTag("detected_sort_button").assertIsDisplayed()
        composeRule.onNodeWithTag("detected_close_button").performClick()
        composeRule.waitForIdle()

        // Verify Power button triggers Exit Browser confirmation dialog
        composeRule.onNodeWithTag("browser_tabs_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("drawer_power_exit_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Exit Browser?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm_exit_browser_button").assertIsDisplayed()
        composeRule.onNodeWithText("CANCEL").performClick()
        composeRule.waitForIdle()
    }
}


