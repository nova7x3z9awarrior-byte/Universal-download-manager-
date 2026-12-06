package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.local.entity.BrowserBookmarkEntity
import com.example.data.local.entity.BrowserHistoryEntity
import com.example.data.local.entity.DownloadHistoryEntity
import com.example.data.local.entity.DownloadSegmentEntity
import com.example.data.local.entity.DownloadTaskEntity
import com.example.data.local.entity.MediaInfoEntity
import com.example.data.local.entity.SubtitleTrackEntity
import com.example.data.local.entity.WebsiteExceptionEntity
import com.example.domain.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadTaskDao {
    @Query("SELECT * FROM download_tasks ORDER BY priority DESC, createdAt DESC")
    fun observeAll(): Flow<List<DownloadTaskEntity>>

    @Query("SELECT * FROM download_tasks WHERE status IN ('QUEUED', 'ANALYZING', 'DOWNLOADING', 'PROCESSING') ORDER BY priority DESC, createdAt ASC")
    suspend fun getRecoverableTasks(): List<DownloadTaskEntity>

    @Query("SELECT * FROM download_tasks WHERE id = :id")
    suspend fun getById(id: String): DownloadTaskEntity?

    @Query("SELECT * FROM download_tasks WHERE id = :id")
    fun observeById(id: String): Flow<DownloadTaskEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: DownloadTaskEntity)

    @Update
    suspend fun update(task: DownloadTaskEntity)

    @Query("UPDATE download_tasks SET status = :status, speedBytesPerSec = 0, etaSeconds = -1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: DownloadStatus, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE download_tasks SET downloadedBytes = :downloaded, totalBytes = :total, speedBytesPerSec = :speed, etaSeconds = :eta, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateProgress(
        id: String,
        downloaded: Long,
        total: Long,
        speed: Long,
        eta: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE download_tasks SET fileName = :fileName, title = :title, destinationPath = :destinationPath, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateRename(
        id: String,
        fileName: String,
        title: String,
        destinationPath: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM download_tasks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM download_tasks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)
}

@Dao
interface DownloadSegmentDao {
    @Query("SELECT * FROM download_segments WHERE taskId = :taskId ORDER BY segmentIndex ASC")
    suspend fun getSegmentsForTask(taskId: String): List<DownloadSegmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(segments: List<DownloadSegmentEntity>)

    @Query("UPDATE download_segments SET downloadedBytes = :downloadedBytes, isCompleted = :completed WHERE id = :id")
    suspend fun updateSegmentProgress(id: Long, downloadedBytes: Long, completed: Boolean)

    @Query("DELETE FROM download_segments WHERE taskId = :taskId")
    suspend fun deleteForTask(taskId: String)
}

@Dao
interface MediaInfoDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MediaInfoEntity)

    @Query("SELECT * FROM media_info WHERE sourceUrl = :url ORDER BY createdAt DESC LIMIT 1")
    suspend fun getLatestForUrl(url: String): MediaInfoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubtitles(subtitles: List<SubtitleTrackEntity>)

    @Query("SELECT * FROM subtitle_tracks WHERE taskId = :taskId")
    suspend fun getSubtitlesForTask(taskId: String): List<SubtitleTrackEntity>
}

@Dao
interface BrowserDao {
    @Query("SELECT * FROM browser_bookmarks ORDER BY createdAt DESC")
    fun observeBookmarks(): Flow<List<BrowserBookmarkEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM browser_bookmarks WHERE url = :url)")
    fun observeIsBookmarked(url: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(bookmark: BrowserBookmarkEntity)

    @Query("DELETE FROM browser_bookmarks WHERE url = :url")
    suspend fun deleteBookmarkByUrl(url: String)

    @Query("SELECT * FROM browser_history ORDER BY visitedAt DESC LIMIT 250")
    fun observeHistory(): Flow<List<BrowserHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: BrowserHistoryEntity)

    @Query("DELETE FROM browser_history")
    suspend fun clearHistory()

    @Query("SELECT * FROM website_exceptions ORDER BY updatedAt DESC")
    fun observeWebsiteExceptions(): Flow<List<WebsiteExceptionEntity>>

    @Query("SELECT * FROM website_exceptions WHERE domain = :domain")
    suspend fun getWebsiteException(domain: String): WebsiteExceptionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWebsiteException(exception: WebsiteExceptionEntity)

    @Query("DELETE FROM website_exceptions WHERE domain = :domain")
    suspend fun deleteWebsiteException(domain: String)
}

@Dao
interface DownloadHistoryDao {
    @Query("SELECT * FROM download_history ORDER BY completedAt DESC LIMIT 200")
    fun observeAll(): Flow<List<DownloadHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: DownloadHistoryEntity)

    @Query("DELETE FROM download_history")
    suspend fun clearAll()
}
