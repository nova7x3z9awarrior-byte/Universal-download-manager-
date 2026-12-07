package com.example

import android.content.ComponentCallbacks2
import android.content.Context
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import com.example.browser.AdBlockEngine
import com.example.browser.BrowserMediaDetector
import com.example.browser.NavigationDecision
import com.example.data.local.AppDatabase
import com.example.data.local.entity.DownloadTaskEntity
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.preferences.AppSettings
import com.example.domain.model.BackButtonBehavior
import com.example.domain.model.DownloadStatus
import com.example.download.DownloadEngine
import com.example.media.AndroidMediaProcessingEngine
import com.example.platform.PlatformRegistry
import com.example.ui.browser.BrowserBackAction
import com.example.ui.browser.BrowserViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UdmBehaviorRobolectricTest {

    @Test
    fun browserViewModel_backNavigationFollowsMruHistoryAndAllBehaviors() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<UniversalDownloaderApp>()
        val originalSettings = app.container.preferencesRepository.settings.first()
        val vm = BrowserViewModel(app.container)
        val collectorJob = launch { vm.settings.collect {} }

        try {
            app.container.preferencesRepository.update {
                it.copy(
                    homepageUrl = "https://www.google.com",
                    backButtonBehavior = BackButtonBehavior.PREVIOUS_TAB_THEN_EXIT,
                    rememberTabsOnExit = false
                )
            }
            withTimeout(5000) {
                while (vm.settings.value.backButtonBehavior != BackButtonBehavior.PREVIOUS_TAB_THEN_EXIT ||
                    vm.settings.value.rememberTabsOnExit
                ) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    delay(15)
                }
            }

            // 1. WebView history takes highest precedence
            assertEquals(
                BrowserBackAction.WebViewGoBack,
                vm.handleBackNavigation(canWebViewGoBackOverride = true)
            )

            // 2. MRU tab visit order: TabA -> TabB -> TabC -> revisit TabA -> switch TabC
            vm.closeAllTabs()
            val tabA = vm.activeTab().id
            val tabB = vm.createNewTab("https://example.org/b").id
            val tabC = vm.createNewTab("https://example.org/c").id
            vm.selectTab(tabA)
            vm.selectTab(tabC)

            val firstCloseAction = vm.handleBackNavigation(canWebViewGoBackOverride = false)
            assertTrue(firstCloseAction is BrowserBackAction.ClosedTabAndActivatedPrevious)
            val closed1 = firstCloseAction as BrowserBackAction.ClosedTabAndActivatedPrevious
            assertEquals(tabC, closed1.closedTabId)
            assertEquals(tabA, closed1.activatedTabId)
            assertEquals(tabA, vm.activeTabId.value)

            val secondCloseAction = vm.handleBackNavigation(canWebViewGoBackOverride = false)
            assertTrue(secondCloseAction is BrowserBackAction.ClosedTabAndActivatedPrevious)
            val closed2 = secondCloseAction as BrowserBackAction.ClosedTabAndActivatedPrevious
            assertEquals(tabA, closed2.closedTabId)
            assertEquals(tabB, closed2.activatedTabId)

            // 3. Final tab BackButtonBehavior = PREVIOUS_TAB_THEN_EXIT
            assertEquals(BrowserBackAction.ExitApp, vm.handleBackNavigation(canWebViewGoBackOverride = false))

            // 4. Final tab BackButtonBehavior = PREVIOUS_TAB_THEN_HOME
            app.container.preferencesRepository.update {
                it.copy(backButtonBehavior = BackButtonBehavior.PREVIOUS_TAB_THEN_HOME)
            }
            withTimeout(5000) {
                while (vm.settings.value.backButtonBehavior != BackButtonBehavior.PREVIOUS_TAB_THEN_HOME) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    delay(15)
                }
            }
            // Currently on https://example.org/b (not home) -> navigates home first
            assertEquals(BrowserBackAction.NavigateHome, vm.handleBackNavigation(canWebViewGoBackOverride = false))
            assertTrue(vm.activeTab().url.startsWith("https://www.google.com"))
            // Now already on home -> asks before exit
            assertEquals(BrowserBackAction.AskBeforeExit, vm.handleBackNavigation(canWebViewGoBackOverride = false))

            // 5. Final tab BackButtonBehavior = ASK_BEFORE_EXIT
            app.container.preferencesRepository.update {
                it.copy(backButtonBehavior = BackButtonBehavior.ASK_BEFORE_EXIT)
            }
            withTimeout(5000) {
                while (vm.settings.value.backButtonBehavior != BackButtonBehavior.ASK_BEFORE_EXIT) {
                    org.robolectric.shadows.ShadowLooper.idleMainLooper()
                    delay(15)
                }
            }
            assertEquals(BrowserBackAction.AskBeforeExit, vm.handleBackNavigation(canWebViewGoBackOverride = false))
        } finally {
            collectorJob.cancel()
            vm.closeAllTabs()
            app.container.preferencesRepository.update { originalSettings }
        }
    }

    @Test
    fun browserViewModel_boundsLruWebViewPoolAndTrimsOnMemoryPressure() {
        val app = ApplicationProvider.getApplicationContext<UniversalDownloaderApp>()
        val vm = BrowserViewModel(app.container)
        try {
            vm.closeAllTabs()
            val tabIds = mutableListOf(vm.activeTabId.value)
            repeat(5) { idx ->
                tabIds.add(vm.createNewTab("https://example.com/p$idx", selectImmediately = true).id)
            }
            tabIds.forEach { id ->
                vm.selectTab(id)
                vm.registerWebView(id, WebView(app))
            }

            assertTrue(
                "Alive WebViews (${vm.aliveWebViewCount()}) must stay <= ${BrowserViewModel.MAX_ALIVE_WEBVIEWS}",
                vm.aliveWebViewCount() <= BrowserViewModel.MAX_ALIVE_WEBVIEWS
            )

            @Suppress("DEPRECATION")
            vm.trimWebViewMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
            assertEquals(1, vm.aliveWebViewCount())
            assertNotNull(vm.getWebView(vm.activeTabId.value))
        } finally {
            vm.closeAllTabs()
        }
    }

    @Test
    fun browserMediaDetector_verifiesExtensionlessDomCandidatesWithRealHttpHeaders() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabase.create(context)
        val prefs = AppPreferencesRepository(context)
        val interceptorClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                when {
                    url.contains("/stream/123") -> Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Type", "video/mp4")
                        .header("Content-Length", "5242880")
                        .body("".toResponseBody("video/mp4".toMediaType()))
                        .build()
                    else -> Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .header("Content-Type", "text/html")
                        .header("Content-Length", "4096")
                        .body("<html></html>".toResponseBody("text/html".toMediaType()))
                        .build()
                }
            }
            .build()

        lateinit var registry: PlatformRegistry
        val engine = DownloadEngine(
            context = context,
            taskDao = db.downloadTaskDao(),
            segmentDao = db.downloadSegmentDao(),
            historyDao = db.downloadHistoryDao(),
            preferencesRepository = prefs,
            mediaProcessor = AndroidMediaProcessingEngine(),
            platformRegistryProvider = { registry },
            okHttpClient = interceptorClient
        )
        registry = PlatformRegistry(interceptorClient, engine, db.mediaInfoDao())
        val detector = BrowserMediaDetector(engine)

        try {
            val domJson = """
                [
                  {"src":"https://cdn.example.com/stream/123","type":"","tag":"video","duration":120.5,"width":1280,"height":720},
                  {"src":"https://cdn.example.com/fake/pixel","type":"","tag":"video","duration":-1,"width":0,"height":0}
                ]
            """.trimIndent()

            detector.registerDomMediaJson(
                tabId = "tab-probe",
                pageUrl = "https://example.com/watch",
                pageTitle = "Test Stream",
                jsonArrayRaw = domJson,
                settings = AppSettings(videoDetectionEnabled = true)
            )

            withTimeout(5000) {
                while ((detector.mediaStateByTab.value["tab-probe"] ?: emptyList()).isEmpty()) {
                    delay(25)
                }
            }
            // Wait briefly to confirm /fake/pixel does not trickle in afterward
            delay(150)

            val detected = detector.mediaStateByTab.value["tab-probe"].orEmpty()
            assertEquals(1, detected.size)
            assertEquals("https://cdn.example.com/stream/123", detected.first().url)
            assertEquals("video/mp4", detected.first().mimeType)
            assertEquals(5242880L, detected.first().contentLengthBytes)
            assertEquals("1280×720 · 720p", detected.first().resolution)
        } finally {
            db.close()
        }
    }

    @Test
    fun adBlockEngine_refreshUsesCooldownForceLkgFallbackAndNavigationClassification() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = AppPreferencesRepository(context)
        val originalSettings = prefs.settings.first()
        val requestCounter = AtomicInteger(0)
        var failRequests = false

        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                requestCounter.incrementAndGet()
                if (failRequests) {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(503)
                        .message("Service Unavailable")
                        .body("".toResponseBody("text/plain".toMediaType()))
                        .build()
                } else {
                    val body = """
                        # comment line
                        127.0.0.1 localhost
                        0.0.0.0 ads.customtest.example # inline comment
                        ||tracker.customtest.example^
                    """.trimIndent()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("text/plain".toMediaType()))
                        .build()
                }
            }
            .build()

        val engine = AdBlockEngine(context, client, prefs)

        try {
            // Host list parser strips localhost and inline comments cleanly
            val parsed = engine.parseAndValidateHostList(
                "0.0.0.0 localhost\n0.0.0.0 banner.test # tracker\n||popup.test^\ninvalid_host"
            )
            assertFalse(parsed.contains("localhost"))
            assertTrue(parsed.contains("banner.test"))
            assertTrue(parsed.contains("popup.test"))

            // Successful fetch populates rules & updates cache
            val firstRes = engine.refreshFilterLists(remoteListUrl = "https://filters.test/hosts.txt", force = true)
            assertTrue(firstRes.isSuccess)
            val blockedCustom = engine.evaluateRequest(
                requestUrl = "https://ads.customtest.example/banner.js",
                pageUrl = "https://news.example.org/story",
                isScriptHint = true,
                settings = AppSettings(adBlockEnabled = true, blockAdDomains = true, filterListsEnabled = true),
                exception = null
            )
            assertTrue(blockedCustom.shouldBlock)

            // Cooldown skips unnecessary network call when force = false and updated recently
            val countBeforeCooldown = requestCounter.get()
            val cooldownRes = engine.refreshFilterLists(remoteListUrl = null, force = false)
            assertTrue(cooldownRes.isSuccess)
            assertEquals(countBeforeCooldown, requestCounter.get())

            // force = true bypasses cooldown
            val forcedRes = engine.refreshFilterLists(remoteListUrl = null, force = true)
            assertTrue(forcedRes.isSuccess)
            assertTrue(requestCounter.get() > countBeforeCooldown)

            // Failing fetch falls back to Last Known Good rules
            failRequests = true
            val failedRes = engine.refreshFilterLists(remoteListUrl = "https://filters.test/hosts.txt", force = true)
            assertTrue(failedRes.isFailure)
            val stillBlockedAfterFailure = engine.evaluateRequest(
                requestUrl = "https://ads.customtest.example/banner.js",
                pageUrl = "https://news.example.org/story",
                isScriptHint = true,
                settings = AppSettings(adBlockEnabled = true, blockAdDomains = true, filterListsEnabled = true),
                exception = null
            )
            assertTrue(stillBlockedAfterFailure.shouldBlock)

            // Navigation redirect classification
            val activeSettings = AppSettings(adBlockEnabled = true, blockPopupWindows = true, popupAlertEnabled = true)
            assertEquals(
                NavigationDecision.ALLOW,
                engine.classifyNavigationRedirect(
                    sourceUrl = "https://video.example.com/watch",
                    destinationUrl = "https://cdn.example.com/next",
                    isRedirect = true,
                    hasGesture = false,
                    settings = activeSettings,
                    exception = null
                )
            )
            assertEquals(
                NavigationDecision.ALLOW,
                engine.classifyNavigationRedirect(
                    sourceUrl = "https://example.com/post",
                    destinationUrl = "https://partner.org/article",
                    isRedirect = false,
                    hasGesture = true,
                    settings = activeSettings,
                    exception = null
                )
            )
            assertEquals(
                NavigationDecision.BLOCK_SILENTLY,
                engine.classifyNavigationRedirect(
                    sourceUrl = "https://example.com/watch",
                    destinationUrl = "https://popads.net/go?id=1",
                    isRedirect = true,
                    hasGesture = true,
                    settings = activeSettings,
                    exception = null
                )
            )
            assertEquals(
                NavigationDecision.PROMPT_POPUP_ALERT,
                engine.classifyNavigationRedirect(
                    sourceUrl = "https://example.com/watch",
                    destinationUrl = "https://unsolicited-other.net/offer",
                    isRedirect = true,
                    hasGesture = false,
                    settings = activeSettings,
                    exception = null
                )
            )
        } finally {
            File(context.filesDir, "adblock_filters_cache.json").delete()
            File(context.filesDir, "adblock_filters_lkg.json").delete()
            prefs.update { originalSettings }
        }
    }

    @Test
    fun downloadEngine_emitsLiveProgressWithoutPerFrameDbThrashAndFlushesOnPersist() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<UniversalDownloaderApp>()
        val dao = app.container.database.downloadTaskDao()
        val taskId = "live-progress-test-task"

        try {
            dao.upsert(
                DownloadTaskEntity(
                    id = taskId,
                    url = "https://example.com/file.mp4",
                    resolvedUrl = "https://cdn.example.com/file.mp4",
                    title = "Live Test",
                    fileName = "live_test.mp4",
                    destinationPath = "${app.container.downloadEngine.getDownloadsDirectory().absolutePath}/live_test.mp4",
                    mimeType = "video/mp4",
                    platform = "Direct",
                    status = DownloadStatus.DOWNLOADING,
                    downloadedBytes = 0L,
                    totalBytes = 10_000_000L
                )
            )

            // First call populates baseline DB persist & liveProgress
            app.container.downloadEngine.reportProgress(
                taskId = taskId,
                downloadedBytes = 100_000L,
                totalBytes = 10_000_000L,
                speedBytesPerSec = 500_000L,
                etaSeconds = 19L,
                forcePersist = false
            )
            // Small incremental update (<5% and <2500ms): updates liveProgress immediately, throttles DB write
            app.container.downloadEngine.reportProgress(
                taskId = taskId,
                downloadedBytes = 150_000L,
                totalBytes = 10_000_000L,
                speedBytesPerSec = 650_000L,
                etaSeconds = 15L,
                forcePersist = false
            )

            val live = app.container.downloadEngine.liveProgress.value[taskId]
            assertNotNull(live)
            assertEquals(150_000L, live?.downloadedBytes)
            assertEquals(650_000L, live?.speedBytesPerSec)

            val dbBeforeFlush = dao.getById(taskId)
            assertEquals(100_000L, dbBeforeFlush?.downloadedBytes)

            // Force persist flushes final progress to Room
            app.container.downloadEngine.reportProgress(
                taskId = taskId,
                downloadedBytes = 2_000_000L,
                totalBytes = 10_000_000L,
                speedBytesPerSec = 800_000L,
                etaSeconds = 10L,
                forcePersist = true
            )
            val dbAfterFlush = dao.getById(taskId)
            assertEquals(2_000_000L, dbAfterFlush?.downloadedBytes)
        } finally {
            dao.deleteById(taskId)
        }
    }
}
