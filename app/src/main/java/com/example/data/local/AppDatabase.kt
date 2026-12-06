package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    version = 3,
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

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN basicAuthHeader TEXT")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN isHiddenVault INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN md5Checksum TEXT")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN scheduledAt INTEGER")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN convertTsToMp4Aac INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN sourcePageUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN refererUrl TEXT")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN customHeadersJson TEXT")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN parallelSegmentsOverride INTEGER")
                db.execSQL("ALTER TABLE download_tasks ADD COLUMN maxRetriesOverride INTEGER")
            }
        }

        fun create(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
        }
    }
}
