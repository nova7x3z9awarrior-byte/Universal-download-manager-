package com.example.download

import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.local.dao.DownloadHistoryDao
import com.example.data.local.dao.DownloadSegmentDao
import com.example.data.local.dao.DownloadTaskDao
import com.example.data.local.entity.DownloadHistoryEntity
import com.example.data.local.entity.DownloadSegmentEntity
import com.example.data.local.entity.DownloadTaskEntity
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.preferences.AppSettings
import com.example.domain.model.DownloadStatus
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
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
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
    val priority: Int = 0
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

    init {
        registerNetworkRecoveryCallback()
    }

    fun observeTasks(): Flow<List<DownloadTaskEntity>> = taskDao.observeAll()

    fun observeTask(taskId: String): Flow<DownloadTaskEntity?> = taskDao.observeById(taskId)

    fun observeHistory(): Flow<List<DownloadHistoryEntity>> = historyDao.observeAll()

    fun getDownloadsDirectory(): File {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun enqueue(request: EnqueueDownloadRequest): String {
        val downloadsDir = getDownloadsDirectory()
        val safeFileName = ensureUniqueFileName(downloadsDir, UrlValidator.sanitizeFileName(request.fileName))
        val destFile = File(downloadsDir, safeFileName)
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
            requiresMediaProcessing = !request.audioTrackUrl.isNullOrBlank(),
            priority = request.priority
        )

        taskDao.upsert(entity)
        scheduleNext()
        DownloadForegroundService.start(context)
        return taskId
    }

    suspend fun pause(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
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
            taskDao.updateStatus(task.id, DownloadStatus.PAUSED)
        }
    }

    suspend fun resume(taskId: String) {
        val task = taskDao.getById(taskId) ?: return
        if (task.status == DownloadStatus.PAUSED || task.status == DownloadStatus.FAILED || task.status == DownloadStatus.CANCELED) {
            taskDao.upsert(
                task.copy(
                    status = DownloadStatus.QUEUED,
                    errorMessage = null,
                    speedBytesPerSec = 0L,
                    etaSeconds = -1L,
                    updatedAt = System.currentTimeMillis()
                )
            )
            scheduleNext()
            DownloadForegroundService.start(context)
        }
    }

    suspend fun retry(taskId: String) {
        val task = taskDao.getById(taskId) ?: return
        taskDao.upsert(
            task.copy(
                status = DownloadStatus.QUEUED,
                errorMessage = null,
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
        activeJobs.remove(taskId)?.cancel()
        val task = taskDao.getById(taskId) ?: return
        cleanupTempFiles(task)
        runCatching { File(task.destinationPath).delete() }
        segmentDao.deleteForTask(taskId)
        taskDao.upsert(
            task.copy(
                status = DownloadStatus.QUEUED,
                downloadedBytes = 0L,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                errorMessage = null,
                updatedAt = System.currentTimeMillis()
            )
        )
        scheduleNext()
        DownloadForegroundService.start(context)
    }

    suspend fun refreshExpiredSource(taskId: String): Result<Unit> {
        val task = taskDao.getById(taskId) ?: return Result.failure(IllegalArgumentException("Task not found"))
        taskDao.updateStatus(taskId, DownloadStatus.ANALYZING)
        return runCatching {
            val registry = platformRegistryProvider()
            val refreshed = registry.refreshSource(task.url)
            val bestOption = refreshed.formats.firstOrNull { it.resolution == task.resolution }
                ?: refreshed.formats.firstOrNull()
                ?: error("No valid download stream returned on refresh.")
            taskDao.upsert(
                task.copy(
                    resolvedUrl = bestOption.downloadUrl,
                    audioTrackUrl = bestOption.requiresMergeWithAudioUrl ?: task.audioTrackUrl,
                    eTag = null,
                    lastModified = null,
                    status = DownloadStatus.QUEUED,
                    errorMessage = null,
                    updatedAt = System.currentTimeMillis()
                )
            )
            scheduleNext()
            DownloadForegroundService.start(context)
        }.onFailure { err ->
            taskDao.upsert(
                task.copy(
                    status = DownloadStatus.FAILED,
                    errorMessage = err.message ?: "Failed to refresh expired link.",
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun cancel(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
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
        val parent = currentFile.parentFile ?: getDownloadsDirectory()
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

        interrupted.forEach { task ->
            if (activeJobs.containsKey(task.id)) return@forEach
            if (settings.autoRetryOnNetworkRestore && task.supportsRange) {
                taskDao.updateStatus(task.id, DownloadStatus.QUEUED)
            } else if (task.status != DownloadStatus.QUEUED) {
                taskDao.updateStatus(task.id, DownloadStatus.PAUSED)
            }
        }
        scheduleNext()
    }

    suspend fun scheduleNext() = schedulerMutex.withLock {
        val settings = preferencesRepository.settings.first()
        if (settings.wifiOnlyDownloads && !isUnmeteredNetwork()) {
            DownloadRecoveryWorker.schedule(context, wifiOnly = true)
            return@withLock
        }

        val allTasks = taskDao.observeAll().first()
        val runningCount = activeJobs.size
        val availableSlots = (settings.maxConcurrentDownloads - runningCount).coerceAtLeast(0)
        if (availableSlots == 0) return@withLock

        val queued = allTasks
            .filter { it.status == DownloadStatus.QUEUED && !activeJobs.containsKey(it.id) }
            .sortedWith(compareByDescending<DownloadTaskEntity> { it.priority }.thenBy { it.createdAt })
            .take(availableSlots)

        queued.forEach { task ->
            val job = engineScope.launch {
                runDownloadTask(task.id, settings)
            }
            activeJobs[task.id] = job
        }
    }

    private suspend fun runDownloadTask(taskId: String, settings: AppSettings) {
        try {
            var task = taskDao.getById(taskId) ?: return
            taskDao.updateStatus(taskId, DownloadStatus.DOWNLOADING)

            // 1. Probe metadata (HEAD or Range 0-0)
            val probe = probeRemoteResource(task.resolvedUrl)
            val resolvedMime = probe.mimeType ?: task.mimeType
            val totalBytes = if (probe.contentLength > 0) probe.contentLength else task.totalBytes
            val supportsRange = probe.acceptsRanges && totalBytes > 0

            task = task.copy(
                totalBytes = totalBytes,
                supportsRange = supportsRange,
                mimeType = resolvedMime,
                eTag = probe.eTag ?: task.eTag,
                lastModified = probe.lastModified ?: task.lastModified,
                status = DownloadStatus.DOWNLOADING,
                updatedAt = System.currentTimeMillis()
            )
            taskDao.upsert(task)

            val destFile = File(task.destinationPath)
            destFile.parentFile?.mkdirs()

            // 2. Choose segmented vs single-stream download
            val useParallelSegments = supportsRange &&
                totalBytes >= MIN_PARALLEL_BYTES &&
                settings.parallelSegments > 1 &&
                !destFile.exists()

            val targetVideoFile = if (!task.audioTrackUrl.isNullOrBlank()) {
                File(destFile.parentFile, "${task.id}_video.tmp")
            } else {
                destFile
            }

            if (useParallelSegments) {
                downloadSegmented(task, targetVideoFile, totalBytes, settings.parallelSegments)
            } else {
                downloadSingleStream(task, targetVideoFile, supportsRange)
            }

            // 3. Optional separate subtitle download
            if (!task.subtitleUrl.isNullOrBlank()) {
                val subExt = if (task.subtitleUrl.contains(".vtt", true)) "vtt" else "srt"
                val subFile = File(
                    destFile.parentFile,
                    "${destFile.nameWithoutExtension}.${task.subtitleLanguage ?: "sub"}.$subExt"
                )
                runCatching { downloadSimpleToFile(task.subtitleUrl, subFile) }
            }

            // 4. Optional audio+video remuxing via MediaProcessingEngine
            if (!task.audioTrackUrl.isNullOrBlank()) {
                taskDao.updateStatus(taskId, DownloadStatus.PROCESSING)
                val audioTemp = File(destFile.parentFile, "${task.id}_audio.tmp")
                downloadSimpleToFile(task.audioTrackUrl, audioTemp)
                val mergeResult = mediaProcessor.mergeAudioAndVideo(targetVideoFile, audioTemp, destFile)
                runCatching { targetVideoFile.delete() }
                runCatching { audioTemp.delete() }
                mergeResult.getOrThrow()
            }

            // 5. Verify file integrity
            check(destFile.exists() && destFile.length() > 0L) {
                "Downloaded file verification failed."
            }
            if (totalBytes > 0 && task.audioTrackUrl.isNullOrBlank()) {
                check(destFile.length() >= totalBytes) {
                    "Incomplete download: got ${destFile.length()} of $totalBytes bytes."
                }
            }

            val inspection = if (resolvedMime.startsWith("video/") || resolvedMime.startsWith("audio/")) {
                mediaProcessor.inspectMedia(destFile)
            } else null

            val finalSize = destFile.length()
            val completedAt = System.currentTimeMillis()
            val updatedTask = taskDao.getById(taskId)?.copy(
                status = DownloadStatus.COMPLETED,
                downloadedBytes = finalSize,
                totalBytes = finalSize,
                speedBytesPerSec = 0L,
                etaSeconds = 0L,
                resolution = inspection?.resolutionLabel ?: task.resolution,
                durationMs = inspection?.durationMs?.takeIf { it > 0 } ?: task.durationMs,
                completedAt = completedAt,
                updatedAt = completedAt,
                errorMessage = null
            )
            if (updatedTask != null) {
                taskDao.upsert(updatedTask)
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

            if (settings.exportToMediaStore) {
                runCatching { exportToPublicMediaStore(destFile, resolvedMime) }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            val latest = taskDao.getById(taskId)
            if (latest != null && latest.status != DownloadStatus.PAUSED && latest.status != DownloadStatus.CANCELED) {
                taskDao.upsert(
                    latest.copy(
                        status = DownloadStatus.FAILED,
                        speedBytesPerSec = 0L,
                        etaSeconds = -1L,
                        errorMessage = e.message ?: "Download failed.",
                        updatedAt = System.currentTimeMillis()
                    )
                )
                val settingsNow = preferencesRepository.settings.first()
                if (settingsNow.autoRetryOnNetworkRestore && !isNetworkConnected()) {
                    DownloadRecoveryWorker.schedule(context, settingsNow.wifiOnlyDownloads)
                }
            }
        } finally {
            activeJobs.remove(taskId)
            engineScope.launch { scheduleNext() }
        }
    }

    private suspend fun downloadSingleStream(
        task: DownloadTaskEntity,
        destFile: File,
        supportsRange: Boolean
    ) {
        val existingBytes = if (supportsRange && destFile.exists()) destFile.length() else 0L
        if (task.totalBytes > 0 && existingBytes == task.totalBytes) {
            taskDao.updateProgress(task.id, existingBytes, task.totalBytes, 0L, 0L)
            return
        }

        val reqBuilder = Request.Builder().url(task.resolvedUrl)
        if (existingBytes > 0L && supportsRange) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
            val ifRange = task.eTag ?: task.lastModified
            if (!ifRange.isNullOrBlank()) {
                reqBuilder.header("If-Range", ifRange)
            }
        }

        okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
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

                            val now = System.currentTimeMillis()
                            val elapsed = now - lastTickTime
                            if (elapsed >= 400L) {
                                val deltaBytes = written - lastTickBytes
                                val speed = (deltaBytes * 1000L) / elapsed.coerceAtLeast(1L)
                                val eta = if (expectedTotal > 0 && speed > 0) {
                                    (expectedTotal - written).coerceAtLeast(0L) / speed
                                } else -1L
                                taskDao.updateProgress(task.id, written, expectedTotal, speed, eta, now)
                                lastTickTime = now
                                lastTickBytes = written
                            }
                        }
                        output.flush()
                    }
                }
            }
            taskDao.updateProgress(task.id, written, expectedTotal.coerceAtLeast(written), 0L, 0L)
        }
    }

    private suspend fun downloadSegmented(
        task: DownloadTaskEntity,
        destFile: File,
        totalBytes: Long,
        segmentCount: Int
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
                kotlinx.coroutines.delay(450L)
                val now = System.currentTimeMillis()
                val current = totalWritten.get()
                val elapsed = (now - lastTime).coerceAtLeast(1L)
                val speed = ((current - lastBytes).coerceAtLeast(0L) * 1000L) / elapsed
                val eta = if (speed > 0) (totalBytes - current).coerceAtLeast(0L) / speed else -1L
                taskDao.updateProgress(task.id, current, totalBytes, speed, eta, now)
                lastTime = now
                lastBytes = current
            }
        }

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
                            val ifRange = task.eTag ?: task.lastModified
                            if (!ifRange.isNullOrBlank()) header("If-Range", ifRange)
                        }
                        .build()

                    okHttpClient.newCall(req).execute().use { resp ->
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
                                while (true) {
                                    ensureActive()
                                    val r = input.read(buf)
                                    if (r == -1) break
                                    raf.write(buf, 0, r)
                                    segBytes += r
                                    sinceDbUpdate += r
                                    totalWritten.addAndGet(r.toLong())
                                    if (sinceDbUpdate >= 256 * 1024) {
                                        segmentDao.updateSegmentProgress(segment.id, segBytes, false)
                                        sinceDbUpdate = 0L
                                    }
                                }
                                segmentDao.updateSegmentProgress(segment.id, segBytes, segBytes >= expectedSegLen)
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
        taskDao.updateProgress(task.id, totalBytes, totalBytes, 0L, 0L)
    }

    private suspend fun downloadSimpleToFile(url: String, outputFile: File) = coroutineScope {
        val req = Request.Builder().url(url).build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code} downloading auxiliary track.")
            val body = resp.body ?: error("Empty body.")
            BufferedInputStream(body.byteStream(), 32 * 1024).use { input ->
                BufferedOutputStream(FileOutputStream(outputFile, false), 32 * 1024).use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        ensureActive()
                        val r = input.read(buf)
                        if (r == -1) break
                        out.write(buf, 0, r)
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
        val finalUrl: String? = null
    )

    fun probeRemoteResource(url: String): ProbeResult {
        val headReq = Request.Builder().url(url).head().build()
        runCatching {
            okHttpClient.newCall(headReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    return parseProbeHeaders(resp, url)
                }
            }
        }

        // Fallback: Range 0-0 GET for servers that disallow HEAD
        val rangeReq = Request.Builder().url(url).header("Range", "bytes=0-0").build()
        return runCatching {
            okHttpClient.newCall(rangeReq).execute().use { resp ->
                if (resp.isSuccessful || resp.code == 206) {
                    val contentRange = resp.header("Content-Range")
                    val totalFromRange = contentRange?.substringAfterLast('/')?.toLongOrNull() ?: -1L
                    val parsed = parseProbeHeaders(resp, url)
                    parsed.copy(
                        contentLength = if (totalFromRange > 0) totalFromRange else parsed.contentLength,
                        acceptsRanges = resp.code == 206 || parsed.acceptsRanges
                    )
                } else {
                    ProbeResult()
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
            finalUrl = resp.request.url.toString().ifBlank { fallbackUrl }
        )
    }

    private fun exportToPublicMediaStore(file: File, mimeType: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/UniversalDownloader")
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
        val parent = File(task.destinationPath).parentFile ?: getDownloadsDirectory()
        parent.listFiles()?.forEach { f ->
            if (f.name.startsWith("${task.id}.part") ||
                f.name.startsWith("${task.id}_video") ||
                f.name.startsWith("${task.id}_audio")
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
