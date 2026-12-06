package com.example.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.example.data.local.dao.DownloadTaskDao
import com.example.data.local.entity.DownloadTaskEntity
import com.example.download.DownloadEngine
import com.example.media.MediaInspectionResult
import com.example.media.MediaProcessingEngine
import com.example.util.UrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

enum class FileCategory(val label: String) {
    ALL("All"),
    DOWNLOADS("Downloads"),
    VIDEOS("Videos"),
    AUDIO("Music"),
    IMAGES("Images"),
    DOCUMENTS("Documents"),
    ARCHIVES("Archives"),
    OTHER("Other files")
}

data class ManagedFileItem(
    val path: String,
    val name: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val category: FileCategory,
    val isDirectory: Boolean,
    val isHiddenVault: Boolean = false,
    val sourceTask: DownloadTaskEntity? = null
)

data class FilePropertiesDetail(
    val file: ManagedFileItem,
    val mediaInspection: MediaInspectionResult? = null,
    val md5Checksum: String? = null
)

class FileManagerRepository(
    private val context: Context,
    private val downloadEngine: DownloadEngine,
    private val taskDao: DownloadTaskDao,
    private val mediaProcessor: MediaProcessingEngine
) {
    fun getRootDirectory(): File = downloadEngine.getDownloadsDirectory()

    fun getHiddenVaultDirectory(): File = downloadEngine.getHiddenVaultDirectory()

    suspend fun listFiles(
        directory: File = getRootDirectory(),
        includeHiddenVault: Boolean = false
    ): List<ManagedFileItem> = withContext(Dispatchers.IO) {
        if (!directory.exists()) directory.mkdirs()
        val tasksByPath = taskDao.observeAll().first().associateBy { it.destinationPath }
        val dirsToScan = buildList {
            add(directory to false)
            if (includeHiddenVault && directory.absolutePath == getRootDirectory().absolutePath) {
                val vault = getHiddenVaultDirectory()
                if (vault.exists()) add(vault to true)
            }
        }

        dirsToScan.flatMap { (dir, isVault) ->
            dir.listFiles().orEmpty()
                .filter { f ->
                    !f.name.contains(".part") &&
                        !f.name.endsWith("_video.tmp") &&
                        !f.name.endsWith("_audio.tmp") &&
                        !f.name.endsWith(".seg") &&
                        !f.name.contains("_hls_") &&
                        f.name != ".nomedia"
                }
                .map { file ->
                    val ext = file.extension.lowercase()
                    val mime = if (file.isDirectory) {
                        "inode/directory"
                    } else {
                        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                            ?: tasksByPath[file.absolutePath]?.mimeType
                            ?: "application/octet-stream"
                    }
                    ManagedFileItem(
                        path = file.absolutePath,
                        name = file.name,
                        extension = ext,
                        mimeType = mime,
                        sizeBytes = if (file.isDirectory) 0L else file.length(),
                        lastModified = file.lastModified(),
                        category = categorize(ext, mime, file.parentFile?.absolutePath == getRootDirectory().absolutePath),
                        isDirectory = file.isDirectory,
                        isHiddenVault = isVault || tasksByPath[file.absolutePath]?.isHiddenVault == true,
                        sourceTask = tasksByPath[file.absolutePath]
                    )
                }
        }
    }

    fun observeFiles(includeHiddenVault: Boolean = false): Flow<List<ManagedFileItem>> = flow {
        emit(listFiles(includeHiddenVault = includeHiddenVault))
    }

    suspend fun getFileProperties(path: String): FilePropertiesDetail? = withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.exists()) return@withContext null
        val tasksByPath = taskDao.observeAll().first().associateBy { it.destinationPath }
        val ext = file.extension.lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: tasksByPath[file.absolutePath]?.mimeType
            ?: "application/octet-stream"
        val task = tasksByPath[file.absolutePath]
        val item = ManagedFileItem(
            path = file.absolutePath,
            name = file.name,
            extension = ext,
            mimeType = mime,
            sizeBytes = file.length(),
            lastModified = file.lastModified(),
            category = categorize(ext, mime, true),
            isDirectory = file.isDirectory,
            isHiddenVault = task?.isHiddenVault == true,
            sourceTask = task
        )
        val inspection = if (!file.isDirectory && (mime.startsWith("video/") || mime.startsWith("audio/"))) {
            mediaProcessor.inspectMedia(file)
        } else null
        val md5 = if (!file.isDirectory) {
            task?.md5Checksum ?: mediaProcessor.computeMd5(file)
        } else null
        FilePropertiesDetail(item, inspection, md5)
    }

    suspend fun renameFile(path: String, newName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(path)
            require(file.exists()) { "File not found." }
            val clean = UrlValidator.sanitizeFileName(newName)
            val finalName = if (file.isDirectory || clean.contains('.') || file.extension.isBlank()) {
                clean
            } else {
                "$clean.${file.extension}"
            }
            val dest = File(file.parentFile, finalName)
            check(file.renameTo(dest)) { "Rename failed." }
            val task = taskDao.observeAll().first().firstOrNull { it.destinationPath == path }
            if (task != null) {
                taskDao.updateRename(task.id, finalName, finalName.substringBeforeLast('.'), dest.absolutePath)
            }
            dest
        }
    }

    suspend fun copyFile(path: String, targetDir: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val src = File(path)
            require(src.exists() && !src.isDirectory) { "Source file unavailable." }
            if (!targetDir.exists()) targetDir.mkdirs()
            val dest = uniqueTarget(targetDir, src.name)
            FileInputStream(src).use { inp ->
                FileOutputStream(dest).use { out ->
                    inp.copyTo(out, bufferSize = 32 * 1024)
                }
            }
            dest
        }
    }

    suspend fun moveFile(path: String, targetDir: File): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val copied = copyFile(path, targetDir).getOrThrow()
            File(path).delete()
            val task = taskDao.observeAll().first().firstOrNull { it.destinationPath == path }
            if (task != null) {
                taskDao.updateRename(task.id, copied.name, copied.name.substringBeforeLast('.'), copied.absolutePath)
            }
            copied
        }
    }

    suspend fun createFolder(parentDir: File, name: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val folder = File(parentDir, UrlValidator.sanitizeFileName(name))
            if (!folder.exists()) check(folder.mkdirs()) { "Could not create folder." }
            folder
        }
    }

    suspend fun deleteFiles(paths: List<String>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var count = 0
            paths.forEach { p ->
                val f = File(p)
                if (f.exists() && f.deleteRecursively()) {
                    count++
                }
            }
            count
        }
    }

    suspend fun importDocumentUri(uri: Uri, targetDir: File = getRootDirectory()): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolver = context.contentResolver
                val mime = resolver.getType(uri) ?: "application/octet-stream"
                val name = queryDisplayName(uri) ?: UrlValidator.deriveFileName(uri.toString(), mimeType = mime)
                if (!targetDir.exists()) targetDir.mkdirs()
                val dest = uniqueTarget(targetDir, UrlValidator.sanitizeFileName(name))
                resolver.openInputStream(uri)?.use { inp ->
                    FileOutputStream(dest).use { out ->
                        inp.copyTo(out, bufferSize = 32 * 1024)
                    }
                } ?: error("Cannot open selected document.")
                dest
            }
        }

    fun exportLinksToText(urls: List<String>): String {
        return urls.distinct().joinToString("\n")
    }

    fun importLinksFromText(raw: String): List<String> {
        val urlRegex = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
        return urlRegex.findAll(raw).map { it.value.trim() }.distinct().toList()
    }

    fun getContentUri(file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun buildOpenIntent(file: File, mimeType: String): Intent {
        val uri = getContentUri(file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildShareIntent(files: List<File>, mimeType: String): Intent {
        val uris = ArrayList(files.map { getContentUri(it) })
        return if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }

    private fun uniqueTarget(dir: File, name: String): File {
        var candidate = File(dir, name)
        var idx = 1
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        while (candidate.exists()) {
            val nextName = if (ext.isNotBlank()) "${base}_($idx).$ext" else "${base}_($idx)"
            candidate = File(dir, nextName)
            idx++
        }
        return candidate
    }

    private fun categorize(ext: String, mime: String, isDownloadRoot: Boolean): FileCategory {
        return when {
            mime.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "mov", "m4v", "avi", "ts") -> FileCategory.VIDEOS
            mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "aac", "wav", "ogg", "flac") -> FileCategory.AUDIO
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "svg") -> FileCategory.IMAGES
            mime.startsWith("text/") || ext in setOf("pdf", "doc", "docx", "txt", "srt", "vtt", "csv", "json", "md") -> FileCategory.DOCUMENTS
            ext in setOf("zip", "rar", "7z", "tar", "gz", "apk") -> FileCategory.ARCHIVES
            isDownloadRoot -> FileCategory.DOWNLOADS
            else -> FileCategory.OTHER
        }
    }
}
