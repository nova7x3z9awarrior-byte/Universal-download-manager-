package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.example.data.local.dao.BrowserDao
import com.example.data.local.dao.DownloadHistoryDao
import com.example.data.local.dao.DownloadSegmentDao
import com.example.data.local.dao.DownloadTaskDao
import com.example.data.local.dao.MediaInfoDao
import com.example.data.local.entity.BrowserBookmarkEntity
import com.example.data.local.entity.BrowserHistoryEntity
import com.example.data.local.entity.DownloadHistoryEntity
import com.example.data.local.entity.DownloadSegmentEntity
import com.example.data.local.entity.DownloadTaskEntity
import com.example.data.local.entity.MediaInfoEntity
import com.example.data.local.entity.SubtitleTrackEntity
import com.example.data.local.entity.WebsiteExceptionEntity
import com.example.domain.model.DownloadStatus

class Converters {
    @TypeConverter
    fun fromDownloadStatus(value: DownloadStatus): String = value.name

    @TypeConverter
    fun toDownloadStatus(value: String): DownloadStatus =
        runCatching { DownloadStatus.valueOf(value) }.getOrDefault(DownloadStatus.FAILED)
}

@Database(
    entities = [
        DownloadTaskEntity::class,
        DownloadSegmentEntity::class,
        MediaInfoEntity::class,
        SubtitleTrackEntity::class,
        BrowserBookmarkEntity::class,
        BrowserHistoryEntity::class,
        DownloadHistoryEntity::class,
        WebsiteExceptionEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadTaskDao(): DownloadTaskDao
    abstract fun downloadSegmentDao(): DownloadSegmentDao
    abstract fun mediaInfoDao(): MediaInfoDao
    abstract fun browserDao(): BrowserDao
    abstract fun downloadHistoryDao(): DownloadHistoryDao

    companion object {
        private const val DB_NAME = "universal_downloader.db"

        fun create(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DB_NAME
            ).build()
        }
    }
}
