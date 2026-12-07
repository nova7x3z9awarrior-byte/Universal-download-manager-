package com.example.media

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import com.example.util.UrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class MediaInspectionResult(
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val resolutionLabel: String? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val hasVideo: Boolean = false,
    val hasAudio: Boolean = false,
    val audioTrackCount: Int = 0
)

interface MediaProcessingEngine {
    suspend fun inspectMedia(file: File): MediaInspectionResult
    suspend fun mergeAudioAndVideo(
        videoFile: File,
        audioFile: File,
        outputFile: File
    ): Result<File>
    suspend fun extractAudioTrack(
        inputVideo: File,
        outputAudio: File
    ): Result<File>
    suspend fun remuxTsOrSegmentsToMp4Aac(
        inputFiles: List<File>,
        outputFile: File
    ): Result<File>
    suspend fun computeMd5(file: File): String?
    suspend fun verifyMediaFile(file: File): Boolean
}

class AndroidMediaProcessingEngine : MediaProcessingEngine {

    override suspend fun inspectMedia(file: File): MediaInspectionResult = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() <= 0L) return@withContext MediaInspectionResult()

        var durationMs = 0L
        var width = 0
        var height = 0
        var hasVideo = false
        var hasAudio = false
        var videoCodec: String? = null
        var audioCodec: String? = null
        var audioCount = 0

        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(file.absolutePath)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
        }
        runCatching { retriever.release() }

        val extractor = MediaExtractor()
        runCatching {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/") && videoCodec == null) {
                    videoCodec = mime.removePrefix("video/").uppercase()
                    hasVideo = true
                } else if (mime.startsWith("audio/")) {
                    audioCount++
                    if (audioCodec == null) {
                        audioCodec = mime.removePrefix("audio/").uppercase()
                    }
                    hasAudio = true
                }
            }
        }
        runCatching { extractor.release() }

        val resLabel = UrlValidator.formatResolutionWithQuality(width, height)
        MediaInspectionResult(
            durationMs = durationMs,
            width = width,
            height = height,
            resolutionLabel = resLabel,
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            hasVideo = hasVideo,
            hasAudio = hasAudio,
            audioTrackCount = audioCount
        )
    }

    override suspend fun mergeAudioAndVideo(
        videoFile: File,
        audioFile: File,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(videoFile.exists() && videoFile.length() > 0L) { "Video stream missing." }
            require(audioFile.exists() && audioFile.length() > 0L) { "Audio stream missing." }

            val videoExtractor = MediaExtractor()
            val audioExtractor = MediaExtractor()
            var muxer: MediaMuxer? = null

            try {
                videoExtractor.setDataSource(videoFile.absolutePath)
                audioExtractor.setDataSource(audioFile.absolutePath)

                val videoTrackIndex = findFirstTrack(videoExtractor, "video/")
                    ?: error("No video track found in source.")
                val audioTrackIndex = findFirstTrack(audioExtractor, "audio/")
                    ?: error("No audio track found in source.")

                videoExtractor.selectTrack(videoTrackIndex)
                audioExtractor.selectTrack(audioTrackIndex)

                val videoFormat = videoExtractor.getTrackFormat(videoTrackIndex)
                val audioFormat = audioExtractor.getTrackFormat(audioTrackIndex)

                outputFile.parentFile?.mkdirs()
                if (outputFile.exists()) outputFile.delete()

                muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val outVideoTrack = muxer.addTrack(videoFormat)
                val outAudioTrack = muxer.addTrack(audioFormat)
                muxer.start()

                val bufferSize = 512 * 1024
                val buffer = ByteBuffer.allocate(bufferSize)
                val bufferInfo = MediaCodec.BufferInfo()

                copyTrackSamples(videoExtractor, muxer, outVideoTrack, buffer, bufferInfo)
                copyTrackSamples(audioExtractor, muxer, outAudioTrack, buffer, bufferInfo)

                muxer.stop()
                check(verifyMediaFile(outputFile)) { "Merged output validation failed." }
                outputFile
            } finally {
                runCatching { videoExtractor.release() }
                runCatching { audioExtractor.release() }
                runCatching { muxer?.release() }
            }
        }
    }

    override suspend fun extractAudioTrack(
        inputVideo: File,
        outputAudio: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(inputVideo.exists() && inputVideo.length() > 0L) { "Input file missing." }
            val extractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            try {
                extractor.setDataSource(inputVideo.absolutePath)
                val audioTrackIndex = findFirstTrack(extractor, "audio/")
                    ?: error("No audio track present in media file.")
                extractor.selectTrack(audioTrackIndex)
                val audioFormat = extractor.getTrackFormat(audioTrackIndex)

                outputAudio.parentFile?.mkdirs()
                if (outputAudio.exists()) outputAudio.delete()

                muxer = MediaMuxer(outputAudio.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val outAudioTrack = muxer.addTrack(audioFormat)
                muxer.start()

                val buffer = ByteBuffer.allocate(256 * 1024)
                val bufferInfo = MediaCodec.BufferInfo()
                copyTrackSamples(extractor, muxer, outAudioTrack, buffer, bufferInfo)

                muxer.stop()
                check(outputAudio.exists() && outputAudio.length() > 0L) { "Audio output verification failed." }
                outputAudio
            } finally {
                runCatching { extractor.release() }
                runCatching { muxer?.release() }
            }
        }
    }

    override suspend fun remuxTsOrSegmentsToMp4Aac(
        inputFiles: List<File>,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val validInputs = inputFiles.filter { it.exists() && it.length() > 0L }
            require(validInputs.isNotEmpty()) { "No valid media segments to remux." }

            val firstExtractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            try {
                firstExtractor.setDataSource(validInputs.first().absolutePath)
                val videoTrack = findFirstTrack(firstExtractor, "video/")
                val audioTrack = findFirstTrack(firstExtractor, "audio/")
                require(videoTrack != null || audioTrack != null) {
                    "No compatible video or audio tracks found for MP4/AAC remux."
                }

                outputFile.parentFile?.mkdirs()
                if (outputFile.exists()) outputFile.delete()

                muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val outVideoTrack = videoTrack?.let { muxer.addTrack(firstExtractor.getTrackFormat(it)) }
                val outAudioTrack = audioTrack?.let { muxer.addTrack(firstExtractor.getTrackFormat(it)) }
                firstExtractor.release()

                muxer.start()

                val buffer = ByteBuffer.allocate(512 * 1024)
                val bufferInfo = MediaCodec.BufferInfo()
                var videoPtsOffsetUs = 0L
                var audioPtsOffsetUs = 0L

                for (seg in validInputs) {
                    coroutineContext.ensureActive()
                    val segExtractor = MediaExtractor()
                    try {
                        segExtractor.setDataSource(seg.absolutePath)
                        val vIdx = findFirstTrack(segExtractor, "video/")
                        val aIdx = findFirstTrack(segExtractor, "audio/")

                        if (vIdx != null && outVideoTrack != null) {
                            segExtractor.selectTrack(vIdx)
                            var maxPts = 0L
                            while (true) {
                                coroutineContext.ensureActive()
                                buffer.clear()
                                val sampleSize = segExtractor.readSampleData(buffer, 0)
                                if (sampleSize < 0) break
                                val rawPts = segExtractor.sampleTime.coerceAtLeast(0L)
                                maxPts = maxOf(maxPts, rawPts)
                                bufferInfo.offset = 0
                                bufferInfo.size = sampleSize
                                bufferInfo.presentationTimeUs = videoPtsOffsetUs + rawPts
                                bufferInfo.flags = mapExtractorFlagsToCodecFlags(segExtractor.sampleFlags)
                                muxer.writeSampleData(outVideoTrack, buffer, bufferInfo)
                                segExtractor.advance()
                            }
                            segExtractor.unselectTrack(vIdx)
                            videoPtsOffsetUs += maxPts + 33_333L
                        }

                        if (aIdx != null && outAudioTrack != null) {
                            segExtractor.selectTrack(aIdx)
                            var maxPts = 0L
                            while (true) {
                                coroutineContext.ensureActive()
                                buffer.clear()
                                val sampleSize = segExtractor.readSampleData(buffer, 0)
                                if (sampleSize < 0) break
                                val rawPts = segExtractor.sampleTime.coerceAtLeast(0L)
                                maxPts = maxOf(maxPts, rawPts)
                                bufferInfo.offset = 0
                                bufferInfo.size = sampleSize
                                bufferInfo.presentationTimeUs = audioPtsOffsetUs + rawPts
                                bufferInfo.flags = mapExtractorFlagsToCodecFlags(segExtractor.sampleFlags)
                                muxer.writeSampleData(outAudioTrack, buffer, bufferInfo)
                                segExtractor.advance()
                            }
                            segExtractor.unselectTrack(aIdx)
                            audioPtsOffsetUs += maxPts + 23_220L
                        }
                    } finally {
                        runCatching { segExtractor.release() }
                    }
                }

                muxer.stop()
                check(outputFile.exists() && outputFile.length() > 0L) { "Remuxed MP4 output empty." }
                outputFile
            } finally {
                runCatching { firstExtractor.release() }
                runCatching { muxer?.release() }
            }
        }
    }

    override suspend fun computeMd5(file: File): String? = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile) return@withContext null
        runCatching {
            val digest = MessageDigest.getInstance("MD5")
            val buffer = ByteArray(64 * 1024)
            FileInputStream(file).use { inp ->
                while (true) {
                    val read = inp.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    override suspend fun verifyMediaFile(file: File): Boolean = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() <= 0L) return@withContext false
        val retriever = MediaMetadataRetriever()
        val ok = runCatching {
            retriever.setDataSource(file.absolutePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val hasMedia = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes" ||
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            hasMedia || duration > 0L
        }.getOrDefault(false)
        runCatching { retriever.release() }
        ok
    }

    private fun findFirstTrack(extractor: MediaExtractor, mimePrefix: String): Int? {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith(mimePrefix)) return i
        }
        return null
    }

    private suspend fun copyTrackSamples(
        extractor: MediaExtractor,
        muxer: MediaMuxer,
        muxerTrackIndex: Int,
        buffer: ByteBuffer,
        bufferInfo: MediaCodec.BufferInfo
    ) {
        while (true) {
            coroutineContext.ensureActive()
            buffer.clear()
            val sampleSize = extractor.readSampleData(buffer, 0)
            if (sampleSize < 0) break

            bufferInfo.offset = 0
            bufferInfo.size = sampleSize
            bufferInfo.presentationTimeUs = extractor.sampleTime
            bufferInfo.flags = mapExtractorFlagsToCodecFlags(extractor.sampleFlags)

            muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
            extractor.advance()
        }
    }

    private fun mapExtractorFlagsToCodecFlags(sampleFlags: Int): Int {
        var codecFlags = 0
        if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if ((sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
            codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return codecFlags
    }
}
