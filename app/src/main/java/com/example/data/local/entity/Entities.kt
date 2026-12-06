package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.model.DownloadStatus

@Entity(tableName = "download_tasks")
data class DownloadTaskEntity(
    @PrimaryKey val id: String,
    val url: String,
    val resolvedUrl: String,
    val title: String,
    val fileName: String,
    val destinationPath: String,
    val mimeType: String,
    val platform: String,
    val thumbnailUrl: String? = null,
    val status: DownloadStatus,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val priority: Int = 0,
    val supportsRange: Boolean = false,
    val eTag: String? = null,
    val lastModified: String? = null,
    val errorMessage: String? = null,
    val resolution: String? = null,
    val durationMs: Long? = null,
    val audioTrackUrl: String? = null,
    val subtitleUrl: String? = null,
    val subtitleLanguage: String? = null,
    val requiresMediaProcessing: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val retryCount: Int = 0,
    val basicAuthHeader: String? = null,
    val isHiddenVault: Boolean = false,
    val md5Checksum: String? = null,
    val scheduledAt: Long? = null,
    val convertTsToMp4Aac: Boolean = true,
    val sourcePageUrl: String = "",
    val refererUrl: String? = null,
    val customHeadersJson: String? = null,
    val parallelSegmentsOverride: Int? = null,
    val maxRetriesOverride: Int? = null
)

@Entity(
    tableName = "download_segments",
    foreignKeys = [
        ForeignKey(
            entity = DownloadTaskEntity::class,
            parentColumns = ["id"],
            childColumns = ["taskId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("taskId")]
)
data class DownloadSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val taskId: String,
    val segmentIndex: Int,
    val startByte: Long,
    val endByte: Long,
    val downloadedBytes: Long = 0L,
    val tempFilePath: String,
    val isCompleted: Boolean = false
)

@Entity(tableName = "media_info")
data class MediaInfoEntity(
    @PrimaryKey val id: String,
    val sourceUrl: String,
    val title: String,
    val thumbnailUrl: String? = null,
    val durationMs: Long = 0L,
    val platform: String,
    val isAvailable: Boolean = true,
    val expiresAt: Long? = null,
    val formatsJson: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "subtitle_tracks",
    indices = [Index("mediaId"), Index("taskId")]
)
data class SubtitleTrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val mediaId: String,
    val taskId: String? = null,
    val languageCode: String,
    val languageLabel: String,
    val format: String,
    val url: String? = null,
    val localPath: String? = null,
    val isEmbedded: Boolean = false
)

@Entity(
    tableName = "browser_bookmarks",
    indices = [Index(value = ["url"], unique = true)]
)
data class BrowserBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val faviconUrl: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "browser_history")
data class BrowserHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "download_history")
data class DownloadHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val taskId: String,
    val title: String,
    val fileName: String,
    val url: String,
    val platform: String,
    val mimeType: String,
    val fileSize: Long,
    val destinationPath: String,
    val completedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "website_exceptions")
data class WebsiteExceptionEntity(
    @PrimaryKey val domain: String,
    val allowAds: Boolean = false,
    val disableAdBlocking: Boolean = false,
    val javascriptOverride: Boolean? = null,
    val allowThirdPartyScripts: Boolean? = null,
    val updatedAt: Long = System.currentTimeMillis()
)
