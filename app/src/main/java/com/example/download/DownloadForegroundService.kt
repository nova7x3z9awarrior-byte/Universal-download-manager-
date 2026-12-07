package com.example.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.UniversalDownloaderApp
import com.example.domain.model.DownloadStatus
import com.example.util.UrlValidator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class DownloadForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val engine = (application as UniversalDownloaderApp).container.downloadEngine

        when (intent?.action) {
            ACTION_PAUSE_ALL -> {
                serviceScope.launch { engine.pauseAllActive() }
            }
            ACTION_CANCEL_TASK -> {
                val taskId = intent.getStringExtra(EXTRA_TASK_ID)
                if (!taskId.isNullOrBlank()) {
                    serviceScope.launch { engine.cancel(taskId) }
                }
            }
        }

        val initialNotification = buildNotification(
            title = getString(R.string.app_name),
            content = "UDM preparing downloads...",
            progress = 0,
            indeterminate = true,
            activeCount = 1,
            singleTaskId = null
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        if (observerJob == null) {
            observerJob = serviceScope.launch {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                kotlinx.coroutines.flow.combine(
                    engine.observeTasks(),
                    engine.liveProgress
                ) { tasks, liveMap ->
                    tasks to liveMap
                }.collectLatest { (tasks, liveMap) ->
                    val now = System.currentTimeMillis()
                    val active = tasks.filter {
                        it.status == DownloadStatus.DOWNLOADING ||
                            (it.status == DownloadStatus.QUEUED && (it.scheduledAt == null || it.scheduledAt <= now)) ||
                            it.status == DownloadStatus.ANALYZING ||
                            it.status == DownloadStatus.PROCESSING
                    }.map { task ->
                        val live = liveMap[task.id]
                        if (live != null) {
                            task.copy(
                                downloadedBytes = live.downloadedBytes,
                                totalBytes = if (live.totalBytes > 0) live.totalBytes else task.totalBytes,
                                speedBytesPerSec = live.speedBytesPerSec,
                                etaSeconds = live.etaSeconds
                            )
                        } else {
                            task
                        }
                    }
                    if (active.isEmpty()) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        return@collectLatest
                    }

                    val primary = active.firstOrNull { it.status == DownloadStatus.DOWNLOADING }
                        ?: active.first()
                    val totalSpeed = active.sumOf { it.speedBytesPerSec }
                    val progress = if (primary.totalBytes > 0) {
                        ((primary.downloadedBytes * 100) / primary.totalBytes).toInt().coerceIn(0, 100)
                    } else {
                        0
                    }

                    val statusText = when {
                        primary.status == DownloadStatus.PROCESSING -> "UDM processing media..."
                        active.size > 1 -> "${active.size} active • ${UrlValidator.formatSpeed(totalSpeed)}"
                        primary.totalBytes > 0 ->
                            "$progress% • ${UrlValidator.formatBytes(primary.downloadedBytes)} / ${UrlValidator.formatBytes(primary.totalBytes)} • ${UrlValidator.formatSpeed(totalSpeed)}"
                        else -> "${UrlValidator.formatBytes(primary.downloadedBytes)} • ${UrlValidator.formatSpeed(totalSpeed)}"
                    }

                    val notification = buildNotification(
                        title = primary.fileName,
                        content = statusText,
                        progress = progress,
                        indeterminate = primary.totalBytes <= 0 || primary.status == DownloadStatus.PROCESSING,
                        activeCount = active.size,
                        singleTaskId = if (active.size == 1) primary.id else null
                    )
                    nm.notify(NOTIFICATION_ID, notification)
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun buildNotification(
        title: String,
        content: String,
        progress: Int,
        indeterminate: Boolean,
        activeCount: Int,
        singleTaskId: String?
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_TAB, "downloads")
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val pauseIntent = Intent(this, DownloadForegroundService::class.java).apply {
            action = ACTION_PAUSE_ALL
        }
        val pausePending = PendingIntent.getService(
            this,
            101,
            pauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(if (activeCount > 1) "$title (+${activeCount - 1} more)" else title)
            .setContentText(content)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(100, progress, indeterminate)
            .addAction(0, getString(R.string.action_pause), pausePending)

        if (singleTaskId != null) {
            val cancelIntent = Intent(this, DownloadForegroundService::class.java).apply {
                action = ACTION_CANCEL_TASK
                putExtra(EXTRA_TASK_ID, singleTaskId)
            }
            val cancelPending = PendingIntent.getService(
                this,
                102,
                cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, getString(R.string.action_cancel), cancelPending)
        }

        return builder.build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_downloads),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_downloads_desc)
            }
            nm.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "udm_downloads_channel"
        const val NOTIFICATION_ID = 4091
        const val ACTION_START = "com.example.action.START_DOWNLOAD_SERVICE"
        const val ACTION_PAUSE_ALL = "com.example.action.PAUSE_ALL"
        const val ACTION_CANCEL_TASK = "com.example.action.CANCEL_TASK"
        const val EXTRA_TASK_ID = "extra_task_id"

        fun start(context: Context) {
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching { context.startForegroundService(intent) }
            } else {
                runCatching { context.startService(intent) }
            }
        }
    }
}
