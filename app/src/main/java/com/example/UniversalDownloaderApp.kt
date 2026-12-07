package com.example

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import com.example.browser.AdBlockEngine
import com.example.data.local.AppDatabase
import com.example.data.preferences.AppPreferencesRepository
import com.example.download.DownloadEngine
import com.example.files.FileManagerRepository
import com.example.media.AndroidMediaProcessingEngine
import com.example.media.MediaProcessingEngine
import com.example.platform.PlatformRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val database: AppDatabase = AppDatabase.create(appContext)
    val preferencesRepository: AppPreferencesRepository = AppPreferencesRepository(appContext)
    val mediaProcessor: MediaProcessingEngine = AndroidMediaProcessingEngine()
    val okHttpClient: OkHttpClient = DownloadEngine.defaultOkHttpClient()

    lateinit var platformRegistry: PlatformRegistry
        private set

    val downloadEngine: DownloadEngine = DownloadEngine(
        context = appContext,
        taskDao = database.downloadTaskDao(),
        segmentDao = database.downloadSegmentDao(),
        historyDao = database.downloadHistoryDao(),
        preferencesRepository = preferencesRepository,
        mediaProcessor = mediaProcessor,
        platformRegistryProvider = { platformRegistry },
        okHttpClient = okHttpClient
    )

    init {
        platformRegistry = PlatformRegistry(
            okHttpClient = okHttpClient,
            downloadEngine = downloadEngine,
            mediaInfoDao = database.mediaInfoDao()
        )
    }

    val fileManagerRepository: FileManagerRepository = FileManagerRepository(
        context = appContext,
        downloadEngine = downloadEngine,
        taskDao = database.downloadTaskDao(),
        mediaProcessor = mediaProcessor
    )

    val adBlockEngine: AdBlockEngine = AdBlockEngine(
        context = appContext,
        okHttpClient = okHttpClient,
        preferencesRepository = preferencesRepository
    )

    val activeBrowserRefreshTaskId = MutableStateFlow<String?>(null)
    val pendingOpenFolderRequest = MutableStateFlow<Pair<String, Boolean>?>(null)
    val memoryTrimEvents = MutableSharedFlow<Int>(extraBufferCapacity = 4)
}

class UniversalDownloaderApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        appScope.launch {
            container.adBlockEngine.initialize()
            container.downloadEngine.recoverInterruptedDownloads()
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (::container.isInitialized) {
            container.memoryTrimEvents.tryEmit(level)
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (::container.isInitialized) {
            container.memoryTrimEvents.tryEmit(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
        }
    }
}
