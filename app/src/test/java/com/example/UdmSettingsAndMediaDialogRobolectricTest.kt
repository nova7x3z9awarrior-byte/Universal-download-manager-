package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.domain.model.AccentColorOption
import com.example.domain.model.BackButtonBehavior
import com.example.domain.model.DetectedBrowserMedia
import com.example.domain.model.DetectedMediaState
import com.example.domain.model.MediaFormatKind
import com.example.domain.model.ThemeMode
import com.example.ui.browser.DetectedFilesDialog
import com.example.ui.theme.UdmTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class UdmDetectedFilesUiRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun detectedFilesDialog_defaultsToSizeDescAndBindsDownloadPopupStrictlyToTappedItem() {
        val smallClip = DetectedBrowserMedia(
            id = "small-audio",
            url = "https://cdn.example.com/audio.mp3",
            pageUrl = "https://example.com/watch",
            pageTitle = "Audio Track",
            fileName = "audio_track.mp3",
            mimeType = "audio/mpeg",
            kind = MediaFormatKind.AUDIO_ONLY,
            contentLengthBytes = 512_000L,
            sourceTypeLabel = "MP3"
        )
        val largeVideo = DetectedBrowserMedia(
            id = "large-video",
            url = "https://cdn.example.com/movie_1080p.mp4",
            pageUrl = "https://example.com/watch",
            pageTitle = "Full Feature Video",
            fileName = "full_feature_1080p.mp4",
            mimeType = "video/mp4",
            kind = MediaFormatKind.VIDEO_WITH_AUDIO,
            resolution = "1920×1080 · 1080p",
            contentLengthBytes = 150_000_000L,
            sourceTypeLabel = "MP4"
        )

        var queuedItem: DetectedBrowserMedia? = null
        var queuedVault = false

        composeRule.setContent {
            UdmTheme(themeMode = ThemeMode.LIGHT, accentColor = AccentColorOption.BLUE) {
                DetectedFilesDialog(
                    mediaList = listOf(smallClip, largeVideo),
                    detectionState = DetectedMediaState.MEDIA_FOUND,
                    defaultConvertTsToMp4Aac = true,
                    onDownloadItem = { item, _, toVault ->
                        queuedItem = item
                        queuedVault = toVault
                    },
                    onDownloadSelected = { _, _ -> },
                    onRemoveItem = {},
                    onClearAll = {},
                    onRescanDom = {},
                    onClose = {}
                )
            }
        }

        composeRule.waitForIdle()

        // Default sort must place largest item at top above smaller item
        composeRule.onNodeWithTag("detected_media_list").performScrollToNode(hasTestTag("detected_item_small-audio"))
        composeRule.onNodeWithTag("detected_media_list").performScrollToNode(hasTestTag("detected_item_large-video"))
        val largeBounds = composeRule.onNodeWithTag("detected_item_large-video").fetchSemanticsNode().boundsInRoot
        val smallBounds = composeRule.onNodeWithTag("detected_item_small-audio").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Largest item (${largeBounds.top}) should render above smaller item (${smallBounds.top})",
            largeBounds.top < smallBounds.top
        )

        // Tap largest item -> strictly bound download popup opens with matching URL/filename
        composeRule.onNodeWithTag("detected_item_large-video").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("detected_media_download_popup").assertIsDisplayed()
        composeRule.onNodeWithTag("detected_popup_url", useUnmergedTree = true)
            .assertTextEquals("https://cdn.example.com/movie_1080p.mp4")

        // Edit filename, toggle Hidden Vault, and confirm download
        composeRule.onNodeWithTag("detected_download_filename_input").performTextReplacement("custom_movie.mp4")
        composeRule.onNodeWithText("Hidden Vault").performClick()
        composeRule.onNodeWithTag("detected_confirm_download_button").performClick()
        composeRule.waitForIdle()

        assertEquals("https://cdn.example.com/movie_1080p.mp4", queuedItem?.url)
        assertEquals("custom_movie.mp4", queuedItem?.fileName)
        assertTrue(queuedVault)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class UdmSettingsPersistenceRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun settingsScreen_switchesThemeModeAccentAndBackButtonBehavior() {
        val app = ApplicationProvider.getApplicationContext<UniversalDownloaderApp>()
        val original = runBlocking { app.container.preferencesRepository.settings.first() }

        try {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_settings").performClick()
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()

            // Switch Theme to Dark and Accent to Emerald
            composeRule.onNodeWithTag("settings_theme_dark").performClick()
            composeRule.onNodeWithTag("settings_accent_emerald").performClick()
            composeRule.waitForIdle()

            runBlocking {
                withTimeout(4000) {
                    while (true) {
                        val s = app.container.preferencesRepository.settings.first()
                        if (s.themeMode == ThemeMode.DARK && s.accentColor == AccentColorOption.EMERALD) break
                        delay(20)
                    }
                }
            }

            // Open Browser Settings and change BackButtonBehavior
            composeRule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_browser_nav"))
            composeRule.onNodeWithTag("settings_browser_nav").performClick()
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("browser_settings_list")
                .performScrollToNode(hasTestTag("back_behavior_previous_tab_then_home"))
            composeRule.onNodeWithTag("back_behavior_previous_tab_then_home").performClick()
            composeRule.waitForIdle()

            runBlocking {
                withTimeout(4000) {
                    while (app.container.preferencesRepository.settings.first().backButtonBehavior != BackButtonBehavior.PREVIOUS_TAB_THEN_HOME) {
                        delay(20)
                    }
                }
            }

            // Navigate back from Browser Settings and verify bottom bar returns cleanly to Browser
            composeRule.onNodeWithContentDescription("Back").performClick()
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_browser").performClick()
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("browser_url_input").assertIsDisplayed()
        } finally {
            runBlocking { app.container.preferencesRepository.update { original } }
        }
    }
}
