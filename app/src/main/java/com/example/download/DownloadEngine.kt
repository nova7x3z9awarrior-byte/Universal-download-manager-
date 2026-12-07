package com.example.download

import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Base64
import com.example.data.local.dao.DownloadHistoryDao
import com.example.data.local.dao.DownloadSegmentDao
import com.example.data.local.dao.DownloadTaskDao
import com.example.data.local.entity.DownloadHistoryEntity
import com.example.data.local.entity.DownloadSegmentEntity
import com.example.data.local.entity.DownloadTaskEntity
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.preferences.AppSettings
import com.example.domain.model.DownloadStatus
import com.example.media.ManifestParsers
import com.example.media.MediaProcessingEngine
import com.example.platform.PlatformRegistry
import com.example.util.UrlValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class EnqueueDownloadRequest(
    val sourceUrl: String,
    val resolvedUrl: String,
    val title: String,
    val fileName: String,
    val mimeType: String,
    val platform: String,
    val thumbnailUrl: String? = null,
    val totalBytes: Long = -1L,
    val supportsRange: Boolean = false,
    val resolution: String? = null,
    val durationMs: Long? = null,
    val audioTrackUrl: String? = null,
    val subtitleUrl: String? = null,
    val subtitleLanguage: String? = null,
    val priority: Int = 0,
    val basicAuthHeader: String? = null,
    val isHiddenVault: Boolean = false,
    val scheduledAt: Long? = null,
    val convertTsToMp4Aac: Boolean = true,
    val sourcePageUrl: String = "",
    val refererUrl: String? = null,
    val customHeadersJson: String? = null,
    val parallelSegmentsOverride: Int? = null,
    val maxRetriesOverride: Int? = null,
    val destinationDirOverride: String? = null
)

data class RedownloadOptions(
    val fileName: String? = null,
    val destinationDir: String? = null,
    val isHiddenVault: Boolean? = null,
    val priority: Int? = null,
    val parallelSegmentsOverride: Int? = null,
    val maxRetriesOverride: Int? = null,
    val refererUrl: String? = null,
    val customHeadersJson: String? = null,
    val basicAuthHeader: String? = null,
    val convertTsToMp4Aac: Boolean? = null
)

data class TaskSettingsUpdate(
    val fileName: String,
    val isHiddenVault: Boolean,
    val destinationDir: String? = null,
    val priority: Int,
    val parallelSegmentsOverride: Int?,
    val maxRetriesOverride: Int?,
    val refererUrl: String?,
    val customHeadersJson: String?,
    val basicAuthHeader: String?,
    val convertTsToMp4Aac: Boolean
)

data class DownloadLiveProgress(
    val taskId: String,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val etaSeconds: Long,
    val status: DownloadStatus,
    val updatedAt: Long = System.currentTimeMillis()
)

class DownloadEngine(
    private val context: Context,
    private val taskDao: DownloadTaskDao,
    private val segmentDao: DownloadSegmentDao,
    private val historyDao: DownloadHistoryDao,
    private val preferencesRepository: AppPreferencesRepository,
    private val mediaProcessor: MediaProcessingEngine,
    private val platformRegistryProvider: () -> PlatformRegistry,
    val okHttpClient: OkHttpClient = defaultOkHttpClient()
) {
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val schedulerMutex = Mutex()
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _liveProgress = MutableStateFlow<Map<String, DownloadLiveProgress>>(emptyMap())
    val liveProgress: StateFlow<Map<String, DownloadLiveProgress>> = _liveProgress.asStateFlow()
    private val lastDbPersistMap = ConcurrentHashMap<String, Pair<Long, Long>>()

    init {
        registerNetworkRecoveryCallback()
    }

    fun observeTasks(): Flow<List<DownloadTaskEntity>> = taskDao.observeAll()

    fun observeTask(taskId: String): Flow<DownloadTaskEntity?> = taskDao.observeById(taskId)

    fun observeHistory(): Flow<List<DownloadHistoryEntity>> = historyDao.observeAll()

    internal suspend fun reportProgress(
        taskId: String,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long,
        etaSeconds: Long,
        status: DownloadStatus = DownloadStatus.DOWNLOADING,
        forcePersist: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        val entry = DownloadLiveProgress(
            taskId = taskId,
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            speedBytesPerSec = speedBytesPerSec,
            etaSeconds = etaSeconds,
            status = status,
            updatedAt = now
        )
        _liveProgress.update { current ->
            val existing = current[taskId]
            if (existing == entry) current else current + (taskId to entry)
        }

        val lastPersist = lastDbPersistMap[taskId]
        val elapsedMs = if (lastPersist != null) now - lastPersist.first else Long.MAX_VALUE
        val pctDelta = if (lastPersist != null && totalBytes > 0L) {
            (kotlin.math.abs(downloadedBytes - lastPersist.second) * 100L) / totalBytes
        } else 0L

        if (forcePersist ||
            lastPersist == null ||
            elapsedMs >= DB_PROGRESS_PERSIST_INTERVAL_MS ||
            pctDelta >= DB_PROGRESS_PERSIST_PERCENT
        ) {
            lastDbPersistMap[taskId] = now to downloadedBytes
            taskDao.updateProgress(taskId, downloadedBytes, totalBytes, speedBytesPerSec, etaSeconds, now)
        }
    }

    private suspend fun flushLiveProgressToDb(taskId: String) {
        val live = _liveProgress.value[taskId] ?: return
        lastDbPersistMap[taskId] = live.updatedAt to live.downloadedBytes
        taskDao.updateProgress(
            id = taskId,
            downloaded = live.downloadedBytes,
            total = live.totalBytes,
            speed = 0L,
            eta = -1L,
            updatedAt = System.currentTimeMillis()
        )
    }

    private fun clearLiveProgress(taskId: String) {
        lastDbPersistMap.remove(taskId)
        _liveProgress.update { current ->
            if (current.containsKey(taskId)) current - taskId else current
        }
    }

    fun getDownloadsDirectory(): File {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getHiddenVaultDirectory(): File {
        val dir = File(context.filesDir, ".udm_vault")
        if (!dir.exists()) dir.mkdirs()
        val nomedia = File(dir, ".nomedia")
        if (!nomedia.exists()) runCatching { nomedia.createNewFile() }
        return dir
    }

    fun getEffectiveDirectory(isHiddenVault: Boolean): File {
        return if (isHiddenVault) getHiddenVaultDirectory() else getDownloadsDirectory()
    }

    suspend fun enqueue(request: EnqueueDownloadRequest): String {
        val settings = preferencesRepository.settings.first()
        val useHiddenVault = request.isHiddenVault || settings.hiddenFolderEnabled
        val targetDir = when {
            useHiddenVault -> getHiddenVaultDirectory()
            !request.destinationDirOverride.isNullOrBlank() -> File(request.destinationDirOverride).apply { mkdirs() }
            else -> getDownloadsDirectory()
        }
        val desiredName = if (
            request.convertTsToMp4Aac &&
            (request.fileName.endsWith(".m3u8", true) || request.fileName.endsWith(".ts", true))
        ) {
            request.fileName.substringBeforeLast('.') + ".mp4"
        } else {
            request.fileName
        }

        val safeFileName = ensureUniqueFileName(targetDir, UrlValidator.sanitizeFileName(desiredName))
        val destFile = File(targetDir, safeFileName)
        val taskId = UUID.randomUUID().toString()

        val entity = DownloadTaskEntity(
            id = taskId,
            url = request.sourceUrl,
            resolvedUrl = request.resolvedUrl,
            title = request.title.ifBlank { safeFileName },
            fileName = safeFileName,
            destinationPath = destFile.absolutePath,
            mimeType = request.mimeType.ifBlank { "application/octet-stream" },
            platform = request.platform,
            thumbnailUrl = request.thumbnailUrl,
            status = DownloadStatus.QUEUED,
            totalBytes = request.totalBytes,
            supportsRange = request.supportsRange,
            resolution = request.resolution,
            durationMs = request.durationMs,
            audioTrackUrl = request.audioTrackUrl,
            subtitleUrl = request.subtitleUrl,
            subtitleLanguage = request.subtitleLanguage,
            requiresMediaProcessing = !request.audioTrackUrl.isNullOrBlank() ||
                request.resolvedUrl.contains(".m3u8", true),
            priority = request.priority,
            basicAuthHeader = request.basicAuthHeader,
            isHiddenVault = useHiddenVault,
            scheduledAt = request.scheduledAt,
            convertTsToMp4Aac = request.convertTsToMp4Aac,
            sourcePageUrl = request.sourcePageUrl.ifBlank { request.sourceUrl },
            refererUrl = request.refererUrl,
            customHeadersJson = request.customHeadersJson,
            parallelSegmentsOverride = request.parallelSegmentsOverride,
            maxRetriesOverride = request.maxRetriesOverride
        )

        taskDao.upsert(entity)
        val now = System.currentTimeMillis()
        if (request.scheduledAt != null && request.scheduledAt > now) {
            DownloadRecoveryWorker.scheduleDelayed(
                context = context,
                delayMs = request.scheduledAt - now,
                wifiOnly = settings.wifiOnlyDownloads
            )
        } else {
            scheduleNext()
            DownloadForegroundService.start(context)
        }
        return taskId
    }

    suspend fun enqueueBatch(requests: List<EnqueueDownloadRequest>): List<String> {
        val ids = mutableListOf<String>()
        requests.forEach { req ->
            ids.add(enqueue(req))
        }
        return ids
    }

    suspend fun pause(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
        flushLiveProgressToDb(taskId)
        clearLiveProgress(taskId)
        val task = taskDao.getById(taskId) ?: return
        if (task.status == DownloadStatus.DOWNLOADING ||
            task.status == DownloadStatus.QUEUED ||
            task.status == DownloadStatus.ANALYZING
        ) {
            taskDao.updateStatus(taskId, DownloadStatus.PAUSED)
        }
        scheduleNext()
    }

    suspend fun pauseAllActive() {
        val tasks = taskDao.getRecoverableTasks()
        tasks.forEach { task ->
            activeJobs.remove(task.id)?.cancel()
            flushLiveProgressToDb(task.id)
            clearLiveProgress(task.id)
            taskDao.updateStatus(task.id, DownloadStatus.PAUSED)
        }
    }

    suspend fun resume(taskId: String) {
        val task = taskDao.getById(taskId) ?: return
        if (task.status == DownloadStatus.PAUSED ||
            task.status == DownloadStatus.INCOMPLETE ||
            task.status == DownloadStatus.FAILED ||
            task.status == DownloadStatus.EXPIRED ||
            task.status == DownloadStatus.CANCELED
        ) {
            taskDao.upsert(
                task.copy(
                    status = DownloadStatus.QUEUED,
                    errorMessage = null,
                    scheduledAt = null,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    updatedAt = System.currentTimeMillis()
                )
            )
            scheduleNext()
            DownloadForegroundService.start(context)
        }
    }

    suspend fun forceStart(taskId: String) {
        val task = taskDao.getById(taskId) ?: return
        if (activeJobs.containsKey(taskId) && task.status == DownloadStatus.DOWNLOADING) return
        taskDao.upsert(
            task.copy(
                status = DownloadStatus.QUEUED,
                scheduledAt = null,
                errorMessage = null,
                priority = maxOf(task.priority, 10),
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                updatedAt = System.currentTimeMillis()
            )
        )
        scheduleNext(forceTaskId = taskId)
        DownloadForegroundService.start(context)
    }

    suspend fun removeFromScheduler(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
        val task = taskDao.getById(taskId) ?: return
        val nextStatus = when (task.status) {
            DownloadStatus.QUEUED, DownloadStatus.ANALYZING, DownloadStatus.DOWNLOADING, DownloadStatus.PROCESSING ->
                DownloadStatus.PAUSED
            else -> task.status
        }
        taskDao.upsert(
            task.copy(
                status = nextStatus,
                scheduledAt = null,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                updatedAt = System.currentTimeMillis()
            )
        )
        scheduleNext()
    }

    suspend fun retry(taskId: String) {
        val task = taskDao.getById(taskId) ?: return
        taskDao.upsert(
            task.copy(
                status = DownloadStatus.QUEUED,
                errorMessage = null,
                scheduledAt = null,
                retryCount = task.retryCount + 1,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                updatedAt = System.currentTimeMillis()
            )
        )
        scheduleNext()
        DownloadForegroundService.start(context)
    }

    suspend fun restart(taskId: String) {
        redownloadTask(taskId, options = null)
    }

    suspend fun redownloadTask(taskId: String, options: RedownloadOptions? = null) {
        activeJobs.remove(taskId)?.cancel()
        val task = taskDao.getById(taskId) ?: return
        cleanupTempFiles(task)
        runCatching { File(task.destinationPath).delete() }
        segmentDao.deleteForTask(taskId)

        val useVault = options?.isHiddenVault ?: task.isHiddenVault
        val targetDir = when {
            useVault -> getHiddenVaultDirectory()
            !options?.destinationDir.isNullOrBlank() -> File(options!!.destinationDir).apply { mkdirs() }
            else -> File(task.destinationPath).parentFile ?: getEffectiveDirectory(useVault)
        }
        val rawName = options?.fileName?.takeIf { it.isNotBlank() } ?: task.fileName
        val safeName = ensureUniqueFileName(targetDir, UrlValidator.sanitizeFileName(rawName))
        val newDestFile = File(targetDir, safeName)

        taskDao.upsert(
            task.copy(
                fileName = safeName,
                title = safeName.substringBeforeLast('.').ifBlank { safeName },
                destinationPath = newDestFile.absolutePath,
                isHiddenVault = useVault,
                priority = options?.priority ?: task.priority,
                parallelSegmentsOverride = options?.parallelSegmentsOverride ?: task.parallelSegmentsOverride,
                maxRetriesOverride = options?.maxRetriesOverride ?: task.maxRetriesOverride,
                refererUrl = options?.refererUrl ?: task.refererUrl,
                customHeadersJson = options?.customHeadersJson ?: task.customHeadersJson,
                basicAuthHeader = options?.basicAuthHeader ?: task.basicAuthHeader,
                convertTsToMp4Aac = options?.convertTsToMp4Aac ?: task.convertTsToMp4Aac,
                status = DownloadStatus.QUEUED,
                downloadedBytes = 0L,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                errorMessage = null,
                scheduledAt = null,
                md5Checksum = null,
                completedAt = null,
                updatedAt = System.currentTimeMillis()
            )
        )
        scheduleNext()
        DownloadForegroundService.start(context)
    }

    suspend fun updateTaskLinks(
        taskId: String,
        sourcePageUrl: String,
        resolvedUrl: String,
        refererUrl: String?
    ): Result<Unit> = runCatching {
        val task = taskDao.getById(taskId) ?: error("Task not found.")
        val cleanResolved = resolvedUrl.trim().ifBlank { task.resolvedUrl }
        val cleanPage = sourcePageUrl.trim()
        val urlChanged = cleanResolved != task.resolvedUrl
        taskDao.upsert(
            task.copy(
                url = cleanPage.ifBlank { task.url },
                sourcePageUrl = cleanPage,
                resolvedUrl = cleanResolved,
                refererUrl = refererUrl?.trim()?.takeIf { it.isNotBlank() },
                eTag = if (urlChanged) null else task.eTag,
                lastModified = if (urlChanged) null else task.lastModified,
                errorMessage = null,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateTaskSettings(taskId: String, update: TaskSettingsUpdate): Result<Unit> = runCatching {
        val task = taskDao.getById(taskId) ?: error("Task not found.")
        val sanitized = UrlValidator.sanitizeFileName(update.fileName)
        val currentFile = File(task.destinationPath)
        val targetDir = when {
            update.isHiddenVault -> getHiddenVaultDirectory()
            !update.destinationDir.isNullOrBlank() -> File(update.destinationDir).apply { mkdirs() }
            else -> getDownloadsDirectory()
        }
        val finalName = if (sanitized.contains('.')) sanitized else {
            val ext = currentFile.extension
            if (ext.isNotBlank()) "$sanitized.$ext" else sanitized
        }
        val targetFile = File(targetDir, finalName)
        if (currentFile.exists() && currentFile.absolutePath != targetFile.absolutePath) {
            targetFile.parentFile?.mkdirs()
            if (!currentFile.renameTo(targetFile)) {
                FileInputStream(currentFile).use { inp ->
                    FileOutputStream(targetFile).use { out -> inp.copyTo(out, 32 * 1024) }
                }
                currentFile.delete()
            }
        }
        taskDao.upsert(
            task.copy(
                fileName = finalName,
                title = finalName.substringBeforeLast('.').ifBlank { finalName },
                destinationPath = targetFile.absolutePath,
                isHiddenVault = update.isHiddenVault,
                priority = update.priority,
                parallelSegmentsOverride = update.parallelSegmentsOverride,
                maxRetriesOverride = update.maxRetriesOverride,
                refererUrl = update.refererUrl?.trim()?.takeIf { it.isNotBlank() },
                customHeadersJson = update.customHeadersJson?.trim()?.takeIf { it.isNotBlank() },
                basicAuthHeader = update.basicAuthHeader?.trim()?.takeIf { it.isNotBlank() },
                convertTsToMp4Aac = update.convertTsToMp4Aac,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun refreshExpiredSource(taskId: String): Result<String> {
        val task = taskDao.getById(taskId) ?: return Result.failure(IllegalArgumentException("Task not found"))
        taskDao.updateStatus(taskId, DownloadStatus.ANALYZING)
        return runCatching {
            val pageOrUrl = task.sourcePageUrl.ifBlank { task.url }
            val registry = platformRegistryProvider()
            val refreshedMedia = runCatching { registry.refreshSource(pageOrUrl) }.getOrNull()
            val candidateUrl = refreshedMedia?.formats?.let { fmts ->
                (fmts.firstOrNull { it.resolution == task.resolution } ?: fmts.firstOrNull())?.downloadUrl
            } ?: task.resolvedUrl

            val candidateAudio = refreshedMedia?.formats?.firstOrNull { it.downloadUrl == candidateUrl }?.requiresMergeWithAudioUrl
                ?: task.audioTrackUrl

            val settings = preferencesRepository.settings.first()
            val client = buildHttpClient(settings)
            val probe = probeRemoteResource(
                url = candidateUrl,
                basicAuthHeader = task.basicAuthHeader,
                refererUrl = task.refererUrl,
                customHeadersJson = task.customHeadersJson,
                client = client
            )

            if (probe.httpStatus in setOf(401, 403, 404, 410)) {
                error("HTTP ${probe.httpStatus}: Source link is expired or unauthorized.")
            }

            val compatible = isPartialCompatible(
                existingETag = task.eTag,
                existingLastModified = task.lastModified,
                existingTotalBytes = task.totalBytes,
                newETag = probe.eTag,
                newLastModified = probe.lastModified,
                newTotalBytes = probe.contentLength
            )
            val hasPartialData = task.downloadedBytes > 0L ||
                File(task.destinationPath).exists() ||
                segmentDao.getSegmentsForTask(taskId).isNotEmpty()

            val canResumePartial = hasPartialData && compatible && (probe.acceptsRanges || task.supportsRange)

            if (!canResumePartial && hasPartialData) {
                cleanupTempFiles(task)
                runCatching { File(task.destinationPath).delete() }
                segmentDao.deleteForTask(taskId)
            }

            taskDao.upsert(
                task.copy(
                    resolvedUrl = probe.finalUrl ?: candidateUrl,
                    audioTrackUrl = candidateAudio,
                    eTag = probe.eTag ?: task.eTag.takeIf { canResumePartial },
                    lastModified = probe.lastModified ?: task.lastModified.takeIf { canResumePartial },
                    totalBytes = if (probe.contentLength > 0) probe.contentLength else task.totalBytes,
                    supportsRange = probe.acceptsRanges,
                    downloadedBytes = if (canResumePartial) task.downloadedBytes else 0L,
                    status = DownloadStatus.QUEUED,
                    errorMessage = null,
                    scheduledAt = null,
                    updatedAt = System.currentTimeMillis()
                )
            )
            scheduleNext()
            DownloadForegroundService.start(context)
            if (canResumePartial) "Refreshed and resuming from partial progress" else "Refreshed link and restarted cleanly"
        }.onFailure { err ->
            val msg = err.message ?: "Failed to refresh expired link."
            val expiredStatus = if (msg.contains("403") || msg.contains("410") || msg.contains("expired", true)) {
                DownloadStatus.EXPIRED
            } else {
                DownloadStatus.FAILED
            }
            taskDao.upsert(
                task.copy(
                    status = expiredStatus,
                    errorMessage = msg,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun applyRefreshedUrlFromBrowser(
        taskId: String,
        newResolvedUrl: String,
        newSourcePageUrl: String? = null,
        refererUrl: String? = null,
        customHeadersJson: String? = null
    ): Result<Boolean> = runCatching {
        val task = taskDao.getById(taskId) ?: error("Target download task not found.")
        val settings = preferencesRepository.settings.first()
        val client = buildHttpClient(settings)
        val effectiveReferer = refererUrl ?: newSourcePageUrl ?: task.refererUrl
        val probe = probeRemoteResource(
            url = newResolvedUrl,
            basicAuthHeader = task.basicAuthHeader,
            refererUrl = effectiveReferer,
            customHeadersJson = customHeadersJson ?: task.customHeadersJson,
            client = client
        )

        val compatible = isPartialCompatible(
            existingETag = task.eTag,
            existingLastModified = task.lastModified,
            existingTotalBytes = task.totalBytes,
            newETag = probe.eTag,
            newLastModified = probe.lastModified,
            newTotalBytes = probe.contentLength
        )
        val hasPartial = task.downloadedBytes > 0L ||
            File(task.destinationPath).exists() ||
            segmentDao.getSegmentsForTask(taskId).isNotEmpty()
        val keepPartial = hasPartial && compatible && (probe.acceptsRanges || task.supportsRange)

        if (!keepPartial && hasPartial) {
            cleanupTempFiles(task)
            runCatching { File(task.destinationPath).delete() }
            segmentDao.deleteForTask(taskId)
        }

        taskDao.upsert(
            task.copy(
                resolvedUrl = probe.finalUrl ?: newResolvedUrl,
                sourcePageUrl = newSourcePageUrl?.takeIf { it.isNotBlank() } ?: task.sourcePageUrl,
                refererUrl = effectiveReferer,
                customHeadersJson = customHeadersJson ?: task.customHeadersJson,
                eTag = probe.eTag ?: task.eTag.takeIf { keepPartial },
                lastModified = probe.lastModified ?: task.lastModified.takeIf { keepPartial },
                totalBytes = if (probe.contentLength > 0) probe.contentLength else task.totalBytes,
                supportsRange = probe.acceptsRanges,
                downloadedBytes = if (keepPartial) task.downloadedBytes else 0L,
                status = DownloadStatus.QUEUED,
                errorMessage = null,
                scheduledAt = null,
                updatedAt = System.currentTimeMillis()
            )
        )
        scheduleNext()
        DownloadForegroundService.start(context)
        keepPartial
    }

    suspend fun copyTaskFileTo(taskId: String, targetDir: File): Result<File> = runCatching {
        val task = taskDao.getById(taskId) ?: error("Task not found.")
        val src = File(task.destinationPath)
        require(src.exists() && src.isFile) { "Downloaded file does not exist on storage." }
        if (!targetDir.exists()) targetDir.mkdirs()
        val safeName = ensureUniqueFileName(targetDir, src.name)
        val dest = File(targetDir, safeName)
        FileInputStream(src).use { inp ->
            FileOutputStream(dest).use { out -> inp.copyTo(out, 32 * 1024) }
        }
        dest
    }

    suspend fun moveTaskFileTo(taskId: String, targetDir: File, isHiddenVault: Boolean? = null): Result<File> = runCatching {
        val task = taskDao.getById(taskId) ?: error("Task not found.")
        val src = File(task.destinationPath)
        require(src.exists() && src.isFile) { "Downloaded file does not exist on storage." }
        if (!targetDir.exists()) targetDir.mkdirs()
        val safeName = ensureUniqueFileName(targetDir, src.name)
        val dest = File(targetDir, safeName)
        if (!src.renameTo(dest)) {
            FileInputStream(src).use { inp ->
                FileOutputStream(dest).use { out -> inp.copyTo(out, 32 * 1024) }
            }
            src.delete()
        }
        taskDao.upsert(
            task.copy(
                fileName = dest.name,
                title = dest.name.substringBeforeLast('.').ifBlank { dest.name },
                destinationPath = dest.absolutePath,
                isHiddenVault = isHiddenVault ?: (targetDir.absolutePath == getHiddenVaultDirectory().absolutePath),
                updatedAt = System.currentTimeMillis()
            )
        )
        dest
    }

    suspend fun cancel(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
        clearLiveProgress(taskId)
        val task = taskDao.getById(taskId) ?: return
        cleanupTempFiles(task)
        segmentDao.deleteForTask(taskId)
        taskDao.upsert(
            task.copy(
                status = DownloadStatus.CANCELED,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                updatedAt = System.currentTimeMillis()
            )
        )
        scheduleNext()
    }

    suspend fun renameTask(taskId: String, newFileName: String): Result<Unit> = runCatching {
        val task = taskDao.getById(taskId) ?: error("Task not found.")
        val sanitized = UrlValidator.sanitizeFileName(newFileName)
        val currentFile = File(task.destinationPath)
        val parent = currentFile.parentFile ?: getEffectiveDirectory(task.isHiddenVault)
        val finalName = if (sanitized.contains('.')) {
            sanitized
        } else {
            val ext = currentFile.extension
            if (ext.isNotBlank()) "$sanitized.$ext" else sanitized
        }
        val targetFile = File(parent, finalName)
        if (currentFile.exists() && currentFile.absolutePath != targetFile.absolutePath) {
            check(currentFile.renameTo(targetFile)) { "Could not rename file on storage." }
        }
        taskDao.updateRename(
            id = taskId,
            fileName = finalName,
            title = finalName.substringBeforeLast('.'),
            destinationPath = targetFile.absolutePath
        )
    }

    suspend fun deleteTask(taskId: String, deleteFile: Boolean) {
        activeJobs.remove(taskId)?.cancel()
        clearLiveProgress(taskId)
        val task = taskDao.getById(taskId)
        if (task != null) {
            cleanupTempFiles(task)
            if (deleteFile) {
                runCatching { File(task.destinationPath).delete() }
            }
        }
        segmentDao.deleteForTask(taskId)
        taskDao.deleteById(taskId)
        scheduleNext()
    }

    suspend fun updatePriority(taskId: String, priority: Int) {
        val task = taskDao.getById(taskId) ?: return
        taskDao.upsert(task.copy(priority = priority, updatedAt = System.currentTimeMillis()))
        scheduleNext()
    }

    suspend fun recoverInterruptedDownloads() {
        val settings = preferencesRepository.settings.first()
        val interrupted = taskDao.getRecoverableTasks()
        if (interrupted.isEmpty()) return
        val now = System.currentTimeMillis()

        interrupted.forEach { task ->
            if (activeJobs.containsKey(task.id)) return@forEach
            if (task.scheduledAt != null && task.scheduledAt > now) return@forEach
            if (settings.autoRetryOnNetworkRestore && task.supportsRange) {
                taskDao.updateStatus(task.id, DownloadStatus.QUEUED)
            } else if (task.status != DownloadStatus.QUEUED) {
                taskDao.updateStatus(task.id, DownloadStatus.PAUSED)
            }
        }
        scheduleNext()
    }

    suspend fun scheduleNext(forceTaskId: String? = null) = schedulerMutex.withLock {
        val settings = preferencesRepository.settings.first()
        if (settings.wifiOnlyDownloads && !isUnmeteredNetwork() && forceTaskId == null) {
            DownloadRecoveryWorker.schedule(context, wifiOnly = true)
            return@withLock
        }

        val now = System.currentTimeMillis()
        val allTasks = taskDao.observeAll().first()

        if (forceTaskId != null && !activeJobs.containsKey(forceTaskId)) {
            val forcedTask = allTasks.firstOrNull { it.id == forceTaskId }
            if (forcedTask != null && forcedTask.status == DownloadStatus.QUEUED) {
                val job = engineScope.launch {
                    runDownloadTask(forcedTask.id, settings)
                }
                activeJobs[forcedTask.id] = job
            }
        }

        val runningCount = activeJobs.size
        val availableSlots = (settings.maxConcurrentDownloads - runningCount).coerceAtLeast(0)
        if (availableSlots == 0) return@withLock

        val readyTasks = allTasks.filter {
            it.status == DownloadStatus.QUEUED &&
                !activeJobs.containsKey(it.id) &&
                (it.scheduledAt == null || it.scheduledAt <= now)
        }

        val futureTasks = allTasks.filter {
            it.status == DownloadStatus.QUEUED &&
                it.scheduledAt != null &&
                it.scheduledAt > now
        }
        if (futureTasks.isNotEmpty()) {
            val nextScheduled = futureTasks.minOf { it.scheduledAt ?: now }
            DownloadRecoveryWorker.scheduleDelayed(
                context = context,
                delayMs = (nextScheduled - now).coerceAtLeast(1_000L),
                wifiOnly = settings.wifiOnlyDownloads
            )
        }

        val queued = readyTasks
            .sortedWith(compareByDescending<DownloadTaskEntity> { it.priority }.thenBy { it.createdAt })
            .take(availableSlots)

        queued.forEach { task ->
            val job = engineScope.launch {
                runDownloadTask(task.id, settings)
            }
            activeJobs[task.id] = job
        }
    }

    private fun buildHttpClient(settings: AppSettings): OkHttpClient {
        if (!settings.proxyEnabled || settings.proxyHost.isBlank()) return okHttpClient
        val proxyType = if (settings.proxyType.equals("SOCKS", ignoreCase = true)) {
            Proxy.Type.SOCKS
        } else {
            Proxy.Type.HTTP
        }
        val proxy = Proxy(proxyType, InetSocketAddress(settings.proxyHost.trim(), settings.proxyPort.coerceIn(1, 65535)))
        return okHttpClient.newBuilder()
            .proxy(proxy)
            .build()
    }

    private suspend fun runDownloadTask(taskId: String, settings: AppSettings) {
        val client = buildHttpClient(settings)
        try {
            var task = taskDao.getById(taskId) ?: return
            taskDao.updateStatus(taskId, DownloadStatus.DOWNLOADING)

            val isHls = task.resolvedUrl.contains(".m3u8", true) ||
                task.mimeType.contains("mpegurl", true)
            val isDash = task.resolvedUrl.contains(".mpd", true) ||
                task.mimeType.contains("dash+xml", true)

            var finalDestFile = File(task.destinationPath)
            var finalMime = task.mimeType
            var totalBytes = task.totalBytes

            if (isHls) {
                finalDestFile = downloadHlsStream(task, finalDestFile, client, settings)
                if (finalDestFile.extension.equals("mp4", true)) {
                    finalMime = "video/mp4"
                } else if (finalDestFile.extension.equals("ts", true)) {
                    finalMime = "video/mp2t"
                }
                totalBytes = finalDestFile.length()
            } else if (isDash) {
                finalDestFile = downloadDashStream(task, finalDestFile, client, settings)
                if (finalDestFile.extension.equals("mp4", true)) {
                    finalMime = "video/mp4"
                }
                totalBytes = finalDestFile.length()
            } else {
                // 1. Probe metadata (HEAD or Range 0-0)
                val probe = probeRemoteResource(
                    url = task.resolvedUrl,
                    basicAuthHeader = task.basicAuthHeader,
                    refererUrl = task.refererUrl,
                    customHeadersJson = task.customHeadersJson,
                    client = client
                )
                if (probe.httpStatus in setOf(401, 403, 410)) {
                    error("HTTP ${probe.httpStatus}: Link expired or unauthorized.")
                }
                finalMime = probe.mimeType ?: task.mimeType
                totalBytes = if (probe.contentLength > 0) probe.contentLength else task.totalBytes
                val supportsRange = probe.acceptsRanges && totalBytes > 0

                task = task.copy(
                    totalBytes = totalBytes,
                    supportsRange = supportsRange,
                    mimeType = finalMime,
                    eTag = probe.eTag ?: task.eTag,
                    lastModified = probe.lastModified ?: task.lastModified,
                    status = DownloadStatus.DOWNLOADING,
                    updatedAt = System.currentTimeMillis()
                )
                taskDao.upsert(task)

                finalDestFile.parentFile?.mkdirs()

                // 2. Choose segmented vs single-stream download
                val effectiveSegments = (task.parallelSegmentsOverride ?: settings.parallelSegments).coerceIn(1, 16)
                val useParallelSegments = supportsRange &&
                    totalBytes >= MIN_PARALLEL_BYTES &&
                    effectiveSegments > 1 &&
                    !finalDestFile.exists()

                val targetVideoFile = if (!task.audioTrackUrl.isNullOrBlank()) {
                    File(finalDestFile.parentFile, "${task.id}_video.tmp")
                } else {
                    finalDestFile
                }

                if (useParallelSegments) {
                    downloadSegmented(task, targetVideoFile, totalBytes, effectiveSegments, client, settings)
                } else {
                    downloadSingleStream(task, targetVideoFile, supportsRange, client, settings)
                }

                // 3. Optional separate subtitle download
                if (!task.subtitleUrl.isNullOrBlank()) {
                    val subExt = if (task.subtitleUrl.contains(".vtt", true)) "vtt" else "srt"
                    val subFile = File(
                        finalDestFile.parentFile,
                        "${finalDestFile.nameWithoutExtension}.${task.subtitleLanguage ?: "sub"}.$subExt"
                    )
                    runCatching {
                        downloadSimpleToFile(
                            url = task.subtitleUrl,
                            outputFile = subFile,
                            basicAuth = task.basicAuthHeader,
                            refererUrl = task.refererUrl,
                            customHeadersJson = task.customHeadersJson,
                            client = client
                        )
                    }
                }

                // 4. Optional audio+video remuxing via MediaProcessingEngine
                if (!task.audioTrackUrl.isNullOrBlank()) {
                    taskDao.updateStatus(taskId, DownloadStatus.PROCESSING)
                    val audioTemp = File(finalDestFile.parentFile, "${task.id}_audio.tmp")
                    downloadSimpleToFile(
                        url = task.audioTrackUrl,
                        outputFile = audioTemp,
                        basicAuth = task.basicAuthHeader,
                        refererUrl = task.refererUrl,
                        customHeadersJson = task.customHeadersJson,
                        client = client
                    )
                    val mergeResult = mediaProcessor.mergeAudioAndVideo(targetVideoFile, audioTemp, finalDestFile)
                    runCatching { targetVideoFile.delete() }
                    runCatching { audioTemp.delete() }
                    mergeResult.getOrThrow()
                } else if (task.convertTsToMp4Aac && finalDestFile.extension.equals("ts", true)) {
                    taskDao.updateStatus(taskId, DownloadStatus.PROCESSING)
                    val mp4Out = File(finalDestFile.parentFile, "${finalDestFile.nameWithoutExtension}.mp4")
                    val remuxed = mediaProcessor.remuxTsOrSegmentsToMp4Aac(listOf(finalDestFile), mp4Out)
                    if (remuxed.isSuccess) {
                        runCatching { finalDestFile.delete() }
                        finalDestFile = mp4Out
                        finalMime = "video/mp4"
                    }
                }
            }

            // 5. Verify file integrity
            check(finalDestFile.exists() && finalDestFile.length() > 0L) {
                "Downloaded file verification failed."
            }
            if (!isHls && !isDash && totalBytes > 0 && task.audioTrackUrl.isNullOrBlank()) {
                check(finalDestFile.length() >= totalBytes) {
                    "Incomplete download: got ${finalDestFile.length()} of $totalBytes bytes."
                }
            }

            val inspection = if (finalMime.startsWith("video/") || finalMime.startsWith("audio/")) {
                mediaProcessor.inspectMedia(finalDestFile)
            } else null

            val md5 = mediaProcessor.computeMd5(finalDestFile)
            val finalSize = finalDestFile.length()
            val completedAt = System.currentTimeMillis()
            val updatedTask = taskDao.getById(taskId)?.copy(
                fileName = finalDestFile.name,
                destinationPath = finalDestFile.absolutePath,
                mimeType = finalMime,
                status = DownloadStatus.COMPLETED,
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                speedBytesPerSec = 0L,
                etaSeconds = 0L,
                resolution = inspection?.resolutionLabel ?: task.resolution,
                durationMs = inspection?.durationMs?.takeIf { it > 0 } ?: task.durationMs,
                md5Checksum = md5,
                completedAt = completedAt,
                updatedAt = completedAt,
                errorMessage = null
            )
            if (updatedTask != null) {
                taskDao.upsert(updatedTask)
                clearLiveProgress(taskId)
                historyDao.insert(
                    DownloadHistoryEntity(
                        taskId = updatedTask.id,
                        title = updatedTask.title,
                        fileName = updatedTask.fileName,
                        url = updatedTask.url,
                        platform = updatedTask.platform,
                        mimeType = updatedTask.mimeType,
                        fileSize = finalSize,
                        destinationPath = updatedTask.destinationPath,
                        completedAt = completedAt
                    )
                )
            }

            if (!task.isHiddenVault) {
                if (!settings.customDownloadTreeUri.isNullOrBlank()) {
                    runCatching { exportToSafTree(finalDestFile, finalMime, settings.customDownloadTreeUri) }
                }
                if (settings.exportToMediaStore) {
                    runCatching { exportToPublicMediaStore(finalDestFile, finalMime) }
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            withContext(NonCancellable) {
                flushLiveProgressToDb(taskId)
                clearLiveProgress(taskId)
            }
            throw ce
        } catch (e: Exception) {
            flushLiveProgressToDb(taskId)
            clearLiveProgress(taskId)
            val latest = taskDao.getById(taskId)
            if (latest != null && latest.status != DownloadStatus.PAUSED && latest.status != DownloadStatus.CANCELED) {
                val errMsg = e.message ?: "Download failed."
                val isExpired = errMsg.contains("403") || errMsg.contains("410") || errMsg.contains("expired", ignoreCase = true)
                val maxRetries = (latest.maxRetriesOverride ?: 0).coerceAtLeast(0)
                if (!isExpired && latest.retryCount < maxRetries && isNetworkConnected()) {
                    taskDao.upsert(
                        latest.copy(
                            status = DownloadStatus.QUEUED,
                            retryCount = latest.retryCount + 1,
                            speedBytesPerSec = 0L,
                            etaSeconds = -1L,
                            errorMessage = "Retrying (${latest.retryCount + 1}/$maxRetries): $errMsg",
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                } else {
                    taskDao.upsert(
                        latest.copy(
                            status = if (isExpired) DownloadStatus.EXPIRED else DownloadStatus.FAILED,
                            speedBytesPerSec = 0L,
                            etaSeconds = -1L,
                            errorMessage = errMsg,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    val settingsNow = preferencesRepository.settings.first()
                    if (settingsNow.autoRetryOnNetworkRestore && !isNetworkConnected()) {
                        DownloadRecoveryWorker.schedule(context, settingsNow.wifiOnlyDownloads)
                    }
                }
            }
        } finally {
            clearLiveProgress(taskId)
            activeJobs.remove(taskId)
            engineScope.launch { scheduleNext() }
        }
    }

    private suspend fun downloadHlsStream(
        task: DownloadTaskEntity,
        desiredDestFile: File,
        client: OkHttpClient,
        settings: AppSettings
    ): File = coroutineScope {
        val masterText = fetchText(task.resolvedUrl, task.basicAuthHeader, task.refererUrl, task.customHeadersJson, client)
        var parsed = ManifestParsers.parseHlsPlaylist(task.resolvedUrl, masterText)
        var companionAudioPlaylistUrl: String? = task.audioTrackUrl
        if (parsed.isMasterPlaylist) {
            val pickedVariant = parsed.variants.firstOrNull {
                !task.resolution.isNullOrBlank() &&
                    (it.formattedResolution == task.resolution || it.resolution == task.resolution)
            } ?: parsed.variants.firstOrNull()
                ?: error("HLS master playlist has no playable variants.")
            if (companionAudioPlaylistUrl.isNullOrBlank()) {
                companionAudioPlaylistUrl = pickedVariant.audioTrackUrl
            }
            val variantText = fetchText(pickedVariant.url, task.basicAuthHeader, task.refererUrl, task.customHeadersJson, client)
            parsed = ManifestParsers.parseHlsPlaylist(pickedVariant.url, variantText)
        }
        if (parsed.hasEncryption) {
            error("Encrypted HLS stream detected; server decryption keys are not bypassable.")
        }
        require(parsed.segmentUrls.isNotEmpty()) { "HLS playlist contains no downloadable media segments." }

        val parentDir = desiredDestFile.parentFile ?: getEffectiveDirectory(task.isHiddenVault)
        parentDir.mkdirs()

        val segFiles = mutableListOf<File>()
        if (!parsed.initSegmentUrl.isNullOrBlank()) {
            val initFile = File(parentDir, "${task.id}_init.seg")
            downloadSimpleToFile(
                url = parsed.initSegmentUrl!!,
                outputFile = initFile,
                basicAuth = task.basicAuthHeader,
                refererUrl = task.refererUrl,
                customHeadersJson = task.customHeadersJson,
                client = client
            )
            segFiles.add(initFile)
        }

        var downloadedBytesTotal = 0L
        val totalSegments = parsed.segmentUrls.size
        val startMs = System.currentTimeMillis()

        parsed.segmentUrls.forEachIndexed { idx, segUrl ->
            ensureActive()
            val segFile = File(parentDir, "${task.id}_hls_$idx.ts")
            if (!segFile.exists() || segFile.length() == 0L) {
                downloadSimpleToFile(
                    url = segUrl,
                    outputFile = segFile,
                    basicAuth = task.basicAuthHeader,
                    refererUrl = task.refererUrl,
                    customHeadersJson = task.customHeadersJson,
                    client = client,
                    speedLimitKbps = settings.speedLimitKbps
                )
            }
            downloadedBytesTotal += segFile.length()
            segFiles.add(segFile)

            val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).coerceAtLeast(1L)
            val speed = downloadedBytesTotal / elapsedSec
            val avgPerSeg = downloadedBytesTotal / (idx + 1)
            val estTotal = avgPerSeg * totalSegments
            val eta = if (speed > 0) ((estTotal - downloadedBytesTotal).coerceAtLeast(0L) / speed) else -1L
            reportProgress(
                taskId = task.id,
                downloadedBytes = downloadedBytesTotal,
                totalBytes = estTotal,
                speedBytesPerSec = speed,
                etaSeconds = eta,
                status = DownloadStatus.DOWNLOADING
            )
        }

        reportProgress(task.id, downloadedBytesTotal, downloadedBytesTotal, 0L, 0L, DownloadStatus.PROCESSING, forcePersist = true)
        taskDao.updateStatus(task.id, DownloadStatus.PROCESSING)
        val mp4Target = if (desiredDestFile.extension.equals("mp4", true)) {
            desiredDestFile
        } else {
            File(parentDir, "${desiredDestFile.nameWithoutExtension}.mp4")
        }

        // Download separate companion audio rendition if HLS master declared external AUDIO URI
        val audioSegFiles = mutableListOf<File>()
        if (!companionAudioPlaylistUrl.isNullOrBlank()) {
            runCatching {
                val audioM3u8 = fetchText(companionAudioPlaylistUrl, task.basicAuthHeader, task.refererUrl, task.customHeadersJson, client)
                val parsedAudio = ManifestParsers.parseHlsPlaylist(companionAudioPlaylistUrl, audioM3u8)
                if (!parsedAudio.hasEncryption && parsedAudio.segmentUrls.isNotEmpty()) {
                    parsedAudio.initSegmentUrl?.let { initUrl ->
                        val aInit = File(parentDir, "${task.id}_aud_init.seg")
                        downloadSimpleToFile(initUrl, aInit, task.basicAuthHeader, task.refererUrl, task.customHeadersJson, client)
                        audioSegFiles.add(aInit)
                    }
                    parsedAudio.segmentUrls.forEachIndexed { aIdx, aUrl ->
                        ensureActive()
                        val aSeg = File(parentDir, "${task.id}_aud_$aIdx.ts")
                        downloadSimpleToFile(aUrl, aSeg, task.basicAuthHeader, task.refererUrl, task.customHeadersJson, client)
                        audioSegFiles.add(aSeg)
                    }
                }
            }
        }

        if (task.convertTsToMp4Aac) {
            if (audioSegFiles.isNotEmpty()) {
                val tempVid = File(parentDir, "${task.id}_hls_vid.mp4")
                val tempAud = File(parentDir, "${task.id}_hls_aud.m4a")
                val vRemux = mediaProcessor.remuxTsOrSegmentsToMp4Aac(segFiles, tempVid)
                val aRemux = mediaProcessor.remuxTsOrSegmentsToMp4Aac(audioSegFiles, tempAud)
                if (vRemux.isSuccess && aRemux.isSuccess) {
                    val merged = mediaProcessor.mergeAudioAndVideo(tempVid, tempAud, mp4Target)
                    runCatching { tempVid.delete() }
                    runCatching { tempAud.delete() }
                    if (merged.isSuccess) {
                        segFiles.forEach { runCatching { it.delete() } }
                        audioSegFiles.forEach { runCatching { it.delete() } }
                        return@coroutineScope mp4Target
                    }
                }
                runCatching { tempVid.delete() }
                runCatching { tempAud.delete() }
                audioSegFiles.forEach { runCatching { it.delete() } }
            }

            val remuxed = mediaProcessor.remuxTsOrSegmentsToMp4Aac(segFiles, mp4Target)
            if (remuxed.isSuccess) {
                segFiles.forEach { runCatching { it.delete() } }
                return@coroutineScope mp4Target
            }
        }

        val outFile = File(parentDir, "${desiredDestFile.nameWithoutExtension}.ts")
        BufferedOutputStream(FileOutputStream(outFile, false), 64 * 1024).use { out ->
            val buf = ByteArray(64 * 1024)
            segFiles.forEach { seg ->
                FileInputStream(seg).use { inp ->
                    while (true) {
                        ensureActive()
                        val r = inp.read(buf)
                        if (r == -1) break
                        out.write(buf, 0, r)
                    }
                }
                runCatching { seg.delete() }
            }
            out.flush()
        }
        outFile
    }

    private suspend fun downloadDashStream(
        task: DownloadTaskEntity,
        desiredDestFile: File,
        client: OkHttpClient,
        settings: AppSettings
    ): File = coroutineScope {
        val mpdXml = fetchText(task.resolvedUrl, task.basicAuthHeader, task.refererUrl, task.customHeadersJson, client)
        val parsed = ManifestParsers.parseDashManifest(task.resolvedUrl, mpdXml)
        if (parsed.hasContentProtection) {
            error("DRM-protected MPEG-DASH stream cannot be downloaded.")
        }
        val videoRep = parsed.representations.firstOrNull()
            ?: error("DASH manifest contains no downloadable video tracks.")
        val audioRep = parsed.audioRepresentations.firstOrNull()
        val parentDir = desiredDestFile.parentFile ?: getEffectiveDirectory(task.isHiddenVault)
        parentDir.mkdirs()

        val mp4Target = if (desiredDestFile.extension.equals("mp4", true)) {
            desiredDestFile
        } else {
            File(parentDir, "${desiredDestFile.nameWithoutExtension}.mp4")
        }

        val videoOut = if (audioRep != null) File(parentDir, "${task.id}_dash_vid.mp4") else mp4Target
        if (!videoRep.baseUrl.isNullOrBlank() && videoRep.segmentUrls.isEmpty()) {
            downloadSimpleToFile(videoRep.baseUrl!!, videoOut, task.basicAuthHeader, task.refererUrl, task.customHeadersJson, client, settings.speedLimitKbps)
        } else {
            val urls = listOfNotNull(videoRep.initSegmentUrl) + videoRep.segmentUrls
            require(urls.isNotEmpty()) { "DASH representation has no BaseURL or segments." }
            BufferedOutputStream(FileOutputStream(videoOut, false), 64 * 1024).use { out ->
                urls.forEachIndexed { idx, u ->
                    ensureActive()
                    val tmp = File(parentDir, "${task.id}_dseg_$idx.tmp")
                    downloadSimpleToFile(u, tmp, task.basicAuthHeader, task.refererUrl, task.customHeadersJson, client, settings.speedLimitKbps)
                    FileInputStream(tmp).use { it.copyTo(out) }
                    runCatching { tmp.delete() }
                    reportProgress(
                        taskId = task.id,
                        downloadedBytes = videoOut.length(),
                        totalBytes = -1L,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        status = DownloadStatus.DOWNLOADING
                    )
                }
                out.flush()
            }
        }

        if (audioRep != null) {
            val audioOut = File(parentDir, "${task.id}_dash_aud.m4a")
            if (!audioRep.baseUrl.isNullOrBlank() && audioRep.segmentUrls.isEmpty()) {
                downloadSimpleToFile(audioRep.baseUrl!!, audioOut, task.basicAuthHeader, task.refererUrl, task.customHeadersJson, client)
            } else {
                val urls = listOfNotNull(audioRep.initSegmentUrl) + audioRep.segmentUrls
                BufferedOutputStream(FileOutputStream(audioOut, false), 64 * 1024).use { out ->
                    urls.forEachIndexed { idx, u ->
                        ensureActive()
                        val tmp = File(parentDir, "${task.id}_daseg_$idx.tmp")
                        downloadSimpleToFile(u, tmp, task.basicAuthHeader, task.refererUrl, task.customHeadersJson, client)
                        FileInputStream(tmp).use { it.copyTo(out) }
                        runCatching { tmp.delete() }
                    }
                    out.flush()
                }
            }
            taskDao.updateStatus(task.id, DownloadStatus.PROCESSING)
            val merged = mediaProcessor.mergeAudioAndVideo(videoOut, audioOut, mp4Target)
            runCatching { videoOut.delete() }
            runCatching { audioOut.delete() }
            return@coroutineScope merged.getOrThrow()
        }
        mp4Target
    }

    private fun fetchText(
        url: String,
        basicAuth: String?,
        refererUrl: String?,
        customHeadersJson: String?,
        client: OkHttpClient
    ): String {
        val req = Request.Builder().url(url).apply {
            applyRequestHeaders(this, basicAuth, refererUrl, customHeadersJson)
        }.build()
        client.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "HTTP ${resp.code} fetching manifest." }
            return resp.body?.string().orEmpty()
        }
    }

    private suspend fun downloadSingleStream(
        task: DownloadTaskEntity,
        destFile: File,
        supportsRange: Boolean,
        client: OkHttpClient,
        settings: AppSettings
    ) {
        val existingBytes = if (supportsRange && destFile.exists()) destFile.length() else 0L
        if (task.totalBytes > 0 && existingBytes == task.totalBytes) {
            reportProgress(task.id, existingBytes, task.totalBytes, 0L, 0L, DownloadStatus.DOWNLOADING, forcePersist = true)
            return
        }

        val reqBuilder = Request.Builder().url(task.resolvedUrl)
        applyRequestHeaders(reqBuilder, task.basicAuthHeader, task.refererUrl, task.customHeadersJson)
        if (existingBytes > 0L && supportsRange) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
            val ifRange = task.eTag ?: task.lastModified
            if (!ifRange.isNullOrBlank()) {
                reqBuilder.header("If-Range", ifRange)
            }
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
                error("HTTP ${response.code}: ${response.message}")
            }

            val isPartial = response.code == 206 && existingBytes > 0L
            val body = response.body ?: error("Empty response body.")
            val bodyLen = body.contentLength()
            val expectedTotal = when {
                isPartial && bodyLen > 0 -> existingBytes + bodyLen
                task.totalBytes > 0 -> task.totalBytes
                bodyLen > 0 -> bodyLen
                else -> -1L
            }

            var written = if (isPartial) existingBytes else 0L
            var lastTickTime = System.currentTimeMillis()
            var lastTickBytes = written
            var throttleWindowStart = System.currentTimeMillis()
            var throttleWindowBytes = 0L

            BufferedInputStream(body.byteStream(), 32 * 1024).use { input ->
                FileOutputStream(destFile, isPartial).use { fos ->
                    BufferedOutputStream(fos, 32 * 1024).use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            coroutineScope { ensureActive() }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            written += read

                            if (settings.speedLimitKbps > 0) {
                                throttleWindowBytes += read
                                val maxBytesPerSec = settings.speedLimitKbps * 1024L
                                val nowT = System.currentTimeMillis()
                                val expectedMs = (throttleWindowBytes * 1000L) / maxBytesPerSec.coerceAtLeast(1024L)
                                val actualMs = nowT - throttleWindowStart
                                if (expectedMs > actualMs) {
                                    delay((expectedMs - actualMs).coerceAtMost(500L))
                                }
                                if (nowT - throttleWindowStart >= 1000L) {
                                    throttleWindowStart = System.currentTimeMillis()
                                    throttleWindowBytes = 0L
                                }
                            }

                            val now = System.currentTimeMillis()
                            val elapsed = now - lastTickTime
                            if (elapsed >= UI_PROGRESS_TICK_MS) {
                                val deltaBytes = written - lastTickBytes
                                val speed = (deltaBytes * 1000L) / elapsed.coerceAtLeast(1L)
                                val eta = if (expectedTotal > 0 && speed > 0) {
                                    (expectedTotal - written).coerceAtLeast(0L) / speed
                                } else -1L
                                reportProgress(task.id, written, expectedTotal, speed, eta, DownloadStatus.DOWNLOADING)
                                lastTickTime = now
                                lastTickBytes = written
                            }
                        }
                        output.flush()
                    }
                }
            }
            reportProgress(task.id, written, expectedTotal.coerceAtLeast(written), 0L, 0L, DownloadStatus.DOWNLOADING, forcePersist = true)
        }
    }

    private suspend fun downloadSegmented(
        task: DownloadTaskEntity,
        destFile: File,
        totalBytes: Long,
        segmentCount: Int,
        client: OkHttpClient,
        settings: AppSettings
    ) = coroutineScope {
        val existingSegments = segmentDao.getSegmentsForTask(task.id)
        val segments = if (existingSegments.size == segmentCount) {
            existingSegments
        } else {
            segmentDao.deleteForTask(task.id)
            val chunkSize = totalBytes / segmentCount
            val created = (0 until segmentCount).map { idx ->
                val start = idx * chunkSize
                val end = if (idx == segmentCount - 1) totalBytes - 1 else (start + chunkSize - 1)
                val partFile = File(destFile.parentFile, "${task.id}.part$idx")
                DownloadSegmentEntity(
                    taskId = task.id,
                    segmentIndex = idx,
                    startByte = start,
                    endByte = end,
                    downloadedBytes = if (partFile.exists()) partFile.length() else 0L,
                    tempFilePath = partFile.absolutePath,
                    isCompleted = false
                )
            }
            segmentDao.insertAll(created)
            segmentDao.getSegmentsForTask(task.id)
        }

        val totalWritten = AtomicLong(segments.sumOf { it.downloadedBytes })
        val progressReporter = launch {
            var lastTime = System.currentTimeMillis()
            var lastBytes = totalWritten.get()
            while (true) {
                delay(UI_PROGRESS_TICK_MS)
                val now = System.currentTimeMillis()
                val current = totalWritten.get()
                val elapsed = (now - lastTime).coerceAtLeast(1L)
                val speed = ((current - lastBytes).coerceAtLeast(0L) * 1000L) / elapsed
                val eta = if (speed > 0) (totalBytes - current).coerceAtLeast(0L) / speed else -1L
                reportProgress(task.id, current, totalBytes, speed, eta, DownloadStatus.DOWNLOADING)
                lastTime = now
                lastBytes = current
            }
        }

        val perSegmentLimitKbps = if (settings.speedLimitKbps > 0) {
            (settings.speedLimitKbps / segmentCount.coerceAtLeast(1)).coerceAtLeast(8)
        } else 0

        try {
            val jobs = segments.map { segment ->
                async(Dispatchers.IO) {
                    val partFile = File(segment.tempFilePath)
                    val expectedSegLen = segment.endByte - segment.startByte + 1
                    val currentLen = if (partFile.exists()) partFile.length() else 0L
                    if (currentLen >= expectedSegLen) {
                        segmentDao.updateSegmentProgress(segment.id, expectedSegLen, true)
                        return@async
                    }

                    val rangeStart = segment.startByte + currentLen
                    val req = Request.Builder()
                        .url(task.resolvedUrl)
                        .header("Range", "bytes=$rangeStart-${segment.endByte}")
                        .apply {
                            applyRequestHeaders(this, task.basicAuthHeader, task.refererUrl, task.customHeadersJson)
                            val ifRange = task.eTag ?: task.lastModified
                            if (!ifRange.isNullOrBlank()) header("If-Range", ifRange)
                        }
                        .build()

                    client.newCall(req).execute().use { resp ->
                        if (resp.code != 206) {
                            error("Server returned HTTP ${resp.code} instead of 206 Partial Content.")
                        }
                        val body = resp.body ?: error("Empty segment body.")
                        BufferedInputStream(body.byteStream(), 32 * 1024).use { input ->
                            RandomAccessFile(partFile, "rw").use { raf ->
                                raf.seek(currentLen)
                                val buf = ByteArray(32 * 1024)
                                var segBytes = currentLen
                                var sinceDbUpdate = 0L
                                var winStart = System.currentTimeMillis()
                                var winBytes = 0L
                                try {
                                    while (true) {
                                        ensureActive()
                                        val r = input.read(buf)
                                        if (r == -1) break
                                        raf.write(buf, 0, r)
                                        segBytes += r
                                        sinceDbUpdate += r
                                        totalWritten.addAndGet(r.toLong())

                                        if (perSegmentLimitKbps > 0) {
                                            winBytes += r
                                            val nowT = System.currentTimeMillis()
                                            val expectedMs = (winBytes * 1000L) / (perSegmentLimitKbps * 1024L)
                                            val actualMs = nowT - winStart
                                            if (expectedMs > actualMs) {
                                                delay((expectedMs - actualMs).coerceAtMost(500L))
                                            }
                                            if (nowT - winStart >= 1000L) {
                                                winStart = System.currentTimeMillis()
                                                winBytes = 0L
                                            }
                                        }

                                        if (sinceDbUpdate >= SEGMENT_DB_FLUSH_BYTES) {
                                            segmentDao.updateSegmentProgress(segment.id, segBytes, false)
                                            sinceDbUpdate = 0L
                                        }
                                    }
                                } finally {
                                    withContext(NonCancellable) {
                                        segmentDao.updateSegmentProgress(segment.id, segBytes, segBytes >= expectedSegLen)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            jobs.awaitAll()
        } finally {
            progressReporter.cancel()
        }

        // Merge segments sequentially into destFile
        BufferedOutputStream(FileOutputStream(destFile, false), 64 * 1024).use { out ->
            val buf = ByteArray(64 * 1024)
            for (seg in segments.sortedBy { it.segmentIndex }) {
                val part = File(seg.tempFilePath)
                FileInputStream(part).use { inp ->
                    while (true) {
                        ensureActive()
                        val r = inp.read(buf)
                        if (r == -1) break
                        out.write(buf, 0, r)
                    }
                }
                runCatching { part.delete() }
            }
            out.flush()
        }
        segmentDao.deleteForTask(task.id)
        reportProgress(task.id, totalBytes, totalBytes, 0L, 0L, DownloadStatus.DOWNLOADING, forcePersist = true)
    }

    private suspend fun downloadSimpleToFile(
        url: String,
        outputFile: File,
        basicAuth: String? = null,
        refererUrl: String? = null,
        customHeadersJson: String? = null,
        client: OkHttpClient = okHttpClient,
        speedLimitKbps: Int = 0
    ) = coroutineScope {
        val req = Request.Builder().url(url).apply {
            applyRequestHeaders(this, basicAuth, refererUrl, customHeadersJson)
        }.build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} downloading auxiliary track.")
            val body = resp.body ?: error("Empty body.")
            BufferedInputStream(body.byteStream(), 32 * 1024).use { input ->
                BufferedOutputStream(FileOutputStream(outputFile, false), 32 * 1024).use { out ->
                    val buf = ByteArray(32 * 1024)
                    var winStart = System.currentTimeMillis()
                    var winBytes = 0L
                    while (true) {
                        ensureActive()
                        val r = input.read(buf)
                        if (r == -1) break
                        out.write(buf, 0, r)
                        if (speedLimitKbps > 0) {
                            winBytes += r
                            val nowT = System.currentTimeMillis()
                            val expectedMs = (winBytes * 1000L) / (speedLimitKbps * 1024L).coerceAtLeast(1024L)
                            val actualMs = nowT - winStart
                            if (expectedMs > actualMs) delay((expectedMs - actualMs).coerceAtMost(400L))
                            if (nowT - winStart >= 1000L) {
                                winStart = System.currentTimeMillis()
                                winBytes = 0L
                            }
                        }
                    }
                    out.flush()
                }
            }
        }
    }

    data class ProbeResult(
        val contentLength: Long = -1L,
        val acceptsRanges: Boolean = false,
        val mimeType: String? = null,
        val eTag: String? = null,
        val lastModified: String? = null,
        val contentDisposition: String? = null,
        val finalUrl: String? = null,
        val httpStatus: Int = 200
    )

    fun probeRemoteResource(
        url: String,
        basicAuthHeader: String? = null,
        refererUrl: String? = null,
        customHeadersJson: String? = null,
        client: OkHttpClient = okHttpClient
    ): ProbeResult {
        val headReq = Request.Builder().url(url).head().apply {
            applyRequestHeaders(this, basicAuthHeader, refererUrl, customHeadersJson)
        }.build()
        runCatching {
            client.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    return parseProbeHeaders(resp, url)
                }
                if (resp.code in setOf(401, 403, 410)) {
                    return ProbeResult(httpStatus = resp.code, finalUrl = resp.request.url.toString())
                }
            }
        }

        // Fallback: Range 0-0 GET for servers that disallow HEAD
        val rangeReq = Request.Builder().url(url).header("Range", "bytes=0-0").apply {
            applyRequestHeaders(this, basicAuthHeader, refererUrl, customHeadersJson)
        }.build()
        return runCatching {
            client.newCall(rangeReq).execute().use { resp ->
                if (resp.isSuccessful || resp.code == 206) {
                    val contentRange = resp.header("Content-Range")
                    val totalFromRange = contentRange?.substringAfterLast('/')?.toLongOrNull() ?: -1L
                    val parsed = parseProbeHeaders(resp, url)
                    parsed.copy(
                        contentLength = if (totalFromRange > 0) totalFromRange else parsed.contentLength,
                        acceptsRanges = resp.code == 206 || parsed.acceptsRanges
                    )
                } else {
                    ProbeResult(httpStatus = resp.code, finalUrl = resp.request.url.toString())
                }
            }
        }.getOrDefault(ProbeResult())
    }

    private fun parseProbeHeaders(resp: Response, fallbackUrl: String): ProbeResult {
        val contentLength = resp.header("Content-Length")?.toLongOrNull() ?: -1L
        val acceptRanges = resp.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true
        val mimeType = resp.header("Content-Type")?.substringBefore(';')?.trim()
        return ProbeResult(
            contentLength = contentLength,
            acceptsRanges = acceptRanges,
            mimeType = mimeType,
            eTag = resp.header("ETag"),
            lastModified = resp.header("Last-Modified"),
            contentDisposition = resp.header("Content-Disposition"),
            finalUrl = resp.request.url.toString().ifBlank { fallbackUrl },
            httpStatus = resp.code
        )
    }

    private fun applyRequestHeaders(
        builder: Request.Builder,
        basicAuthHeader: String?,
        refererUrl: String?,
        customHeadersJson: String?
    ) {
        val parsed = parseCustomHeaders(customHeadersJson)
        var hasUserAgent = false
        var hasCookie = false
        var hasReferer = false
        parsed.forEach { (k, v) ->
            if (k.isNotBlank() && v.isNotBlank()) {
                if (k.equals("User-Agent", ignoreCase = true)) hasUserAgent = true
                if (k.equals("Cookie", ignoreCase = true)) hasCookie = true
                if (k.equals("Referer", ignoreCase = true)) hasReferer = true
                builder.header(k, v)
            }
        }
        if (!basicAuthHeader.isNullOrBlank()) {
            builder.header("Authorization", basicAuthHeader)
        }
        if (!hasReferer && !refererUrl.isNullOrBlank()) {
            builder.header("Referer", refererUrl)
        }
        if (!hasUserAgent) {
            builder.header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"
            )
        }
        if (!hasCookie) {
            val cookieStr = runCatching {
                val cm = android.webkit.CookieManager.getInstance()
                val reqUrl = builder.build().url.toString()
                cm.getCookie(reqUrl) ?: refererUrl?.let { cm.getCookie(it) }
            }.getOrNull()
            if (!cookieStr.isNullOrBlank()) {
                builder.header("Cookie", cookieStr)
            }
        }
    }

    private fun exportToSafTree(file: File, mimeType: String, treeUriString: String) {
        val treeUri = Uri.parse(treeUriString)
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val createdUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            mimeType.ifBlank { "application/octet-stream" },
            file.name
        ) ?: return
        context.contentResolver.openOutputStream(createdUri)?.use { out ->
            FileInputStream(file).use { inp ->
                inp.copyTo(out, bufferSize = 32 * 1024)
            }
        }
    }

    private fun exportToPublicMediaStore(file: File, mimeType: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/UDM")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        resolver.openOutputStream(uri)?.use { out ->
            FileInputStream(file).use { inp ->
                inp.copyTo(out, bufferSize = 32 * 1024)
            }
        }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
    }

    private fun cleanupTempFiles(task: DownloadTaskEntity) {
        val parent = File(task.destinationPath).parentFile ?: getEffectiveDirectory(task.isHiddenVault)
        parent.listFiles()?.forEach { f ->
            if (f.name.startsWith("${task.id}.part") ||
                f.name.startsWith("${task.id}_video") ||
                f.name.startsWith("${task.id}_audio") ||
                f.name.startsWith("${task.id}_hls_") ||
                f.name.startsWith("${task.id}_init")
            ) {
                runCatching { f.delete() }
            }
        }
    }

    private fun ensureUniqueFileName(dir: File, desiredName: String): String {
        var candidate = desiredName
        var counter = 1
        val dotIdx = desiredName.lastIndexOf('.')
        val base = if (dotIdx > 0) desiredName.substring(0, dotIdx) else desiredName
        val ext = if (dotIdx > 0) desiredName.substring(dotIdx) else ""
        while (File(dir, candidate).exists()) {
            candidate = "${base}_($counter)$ext"
            counter++
        }
        return candidate
    }

    private fun isNetworkConnected(): Boolean {
        val cm = connectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isUnmeteredNetwork(): Boolean {
        val cm = connectivityManager ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    private fun registerNetworkRecoveryCallback() {
        val cm = connectivityManager ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    engineScope.launch {
                        val settings = preferencesRepository.settings.first()
                        if (settings.autoRetryOnNetworkRestore) {
                            scheduleNext()
                        }
                    }
                }
            })
        }
    }

    companion object {
        private const val MIN_PARALLEL_BYTES = 4L * 1024L * 1024L
        const val UI_PROGRESS_TICK_MS = 450L
        const val DB_PROGRESS_PERSIST_INTERVAL_MS = 2500L
        const val DB_PROGRESS_PERSIST_PERCENT = 5L
        private const val SEGMENT_DB_FLUSH_BYTES = 1024L * 1024L

        fun isPartialCompatible(
            existingETag: String?,
            existingLastModified: String?,
            existingTotalBytes: Long,
            newETag: String?,
            newLastModified: String?,
            newTotalBytes: Long
        ): Boolean {
            if (existingTotalBytes > 0 && newTotalBytes > 0 && existingTotalBytes != newTotalBytes) {
                return false
            }
            if (!existingETag.isNullOrBlank() && !newETag.isNullOrBlank()) {
                return existingETag.trim() == newETag.trim()
            }
            if (!existingLastModified.isNullOrBlank() && !newLastModified.isNullOrBlank()) {
                return existingLastModified.trim() == newLastModified.trim()
            }
            return true
        }

        fun parseCustomHeaders(raw: String?): Map<String, String> {
            if (raw.isNullOrBlank()) return emptyMap()
            val trimmed = raw.trim()
            if (trimmed.startsWith("{")) {
                return runCatching {
                    val obj = org.json.JSONObject(trimmed)
                    buildMap {
                        obj.keys().forEach { key ->
                            val value = obj.optString(key, "").trim()
                            if (key.isNotBlank() && value.isNotBlank()) put(key.trim(), value)
                        }
                    }
                }.getOrDefault(emptyMap())
            }
            return trimmed.lineSequence()
                .mapNotNull { line ->
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        val k = line.substring(0, idx).trim()
                        val v = line.substring(idx + 1).trim()
                        if (k.isNotBlank() && v.isNotBlank()) k to v else null
                    } else null
                }
                .toMap()
        }

        fun formatTaskExportText(task: DownloadTaskEntity): String {
            return buildString {
                appendLine("UDM Download Export")
                appendLine("File: ${task.fileName}")
                appendLine("Title: ${task.title}")
                appendLine("Status: ${task.status.name}")
                appendLine("Download URL: ${task.url}")
                appendLine("Resolved URL: ${task.resolvedUrl}")
                if (task.sourcePageUrl.isNotBlank()) appendLine("Source Page: ${task.sourcePageUrl}")
                if (!task.refererUrl.isNullOrBlank()) appendLine("Referer: ${task.refererUrl}")
                appendLine("Size: ${if (task.totalBytes > 0) UrlValidator.formatBytes(task.totalBytes) else "Unknown"} (${task.downloadedBytes} bytes downloaded)")
                appendLine("MIME: ${task.mimeType}")
                appendLine("Path: ${task.destinationPath}")
                if (!task.md5Checksum.isNullOrBlank()) appendLine("MD5: ${task.md5Checksum}")
            }.trim()
        }

        fun buildBasicAuthHeader(username: String, password: String): String? {
            if (username.isBlank() && password.isBlank()) return null
            val raw = "$username:$password"
            return "Basic " + Base64.encodeToString(raw.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }

        fun expandBatchPattern(pattern: String): List<String> {
            val trimmed = pattern.trim()
            if (trimmed.isBlank()) return emptyList()
            val match = Regex("""\[(\d+)-(\d+)]""").find(trimmed)
                ?: return listOf(trimmed)
            val startRaw = match.groupValues[1]
            val endRaw = match.groupValues[2]
            val start = startRaw.toIntOrNull() ?: return listOf(trimmed)
            val end = endRaw.toIntOrNull() ?: return listOf(trimmed)
            if (end < start || (end - start) > 200) return listOf(trimmed)
            val padWidth = if (startRaw.startsWith("0") && startRaw.length > 1) startRaw.length else 0
            return (start..end).map { idx ->
                val num = if (padWidth > 0) idx.toString().padStart(padWidth, '0') else idx.toString()
                trimmed.replaceRange(match.range, num)
            }
        }

        fun defaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(35, TimeUnit.SECONDS)
                .writeTimeout(35, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .build()
        }
    }
}
