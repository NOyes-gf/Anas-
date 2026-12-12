package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.data.local.MessageType
import com.example.data.local.PhotoQuality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class PreparedMedia(
    val type: MessageType,
    val localFile: File,
    val thumbnailFile: File?,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long
)

class MediaStorageManager(private val context: Context) {

    private val mediaDir: File
        get() = File(context.filesDir, "chat_media").apply { mkdirs() }

    private val cameraCacheDir: File
        get() = File(context.cacheDir, "camera_captures").apply { mkdirs() }

    fun createCameraOutputUri(): Pair<Uri, File> {
        val file = File(cameraCacheDir, "cam_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return uri to file
    }

    suspend fun preparePickedMedia(
        uri: Uri,
        photoQuality: PhotoQuality,
        forcedType: MessageType? = null
    ): PreparedMedia = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val detectedMime = resolver.getType(uri) ?: when (forcedType) {
            MessageType.VIDEO -> "video/mp4"
            else -> "image/jpeg"
        }
        val isVideo = forcedType == MessageType.VIDEO || detectedMime.startsWith("video/")
        val originalName = queryDisplayName(uri) ?: if (isVideo) {
            "VID_${System.currentTimeMillis()}.mp4"
        } else {
            "IMG_${System.currentTimeMillis()}.jpg"
        }

        val idPrefix = UUID.randomUUID().toString().take(8)
        if (isVideo) {
            val ext = originalName.substringAfterLast('.', "mp4").lowercase()
            val outFile = File(mediaDir, "vid_${idPrefix}.$ext")
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output, bufferSize = 16 * 1024)
                }
            } ?: error("Unable to read selected video")

            val (thumbFile, durationMs) = extractVideoMetadata(outFile)
            PreparedMedia(
                type = MessageType.VIDEO,
                localFile = outFile,
                thumbnailFile = thumbFile,
                fileName = originalName,
                mimeType = detectedMime,
                sizeBytes = outFile.length(),
                durationMs = durationMs
            )
        } else {
            val outFile = File(mediaDir, "img_${idPrefix}.jpg")
            if (photoQuality == PhotoQuality.ORIGINAL) {
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output, bufferSize = 16 * 1024)
                    }
                } ?: error("Unable to read selected image")
            } else {
                compressImageFromUri(uri, outFile, photoQuality.maxDimension, photoQuality.jpegQuality)
            }
            PreparedMedia(
                type = MessageType.IMAGE,
                localFile = outFile,
                thumbnailFile = outFile,
                fileName = originalName,
                mimeType = "image/jpeg",
                sizeBytes = outFile.length(),
                durationMs = 0L
            )
        }
    }

    fun createIncomingMediaFile(fileName: String, type: MessageType): File {
        val safeExt = fileName.substringAfterLast('.', "").take(6).lowercase()
        val ext = when {
            safeExt.isNotBlank() && safeExt.all { it.isLetterOrDigit() } -> safeExt
            type == MessageType.VIDEO -> "mp4"
            else -> "jpg"
        }
        val prefix = if (type == MessageType.VIDEO) "rx_vid" else "rx_img"
        return File(mediaDir, "${prefix}_${UUID.randomUUID().toString().take(8)}.$ext")
    }

    fun extractVideoMetadata(videoFile: File): Pair<File?, Long> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            val thumbFile = if (frame != null) {
                val outThumb = File(mediaDir, "thumb_${videoFile.nameWithoutExtension}.jpg")
                FileOutputStream(outThumb).use { out ->
                    frame.compress(Bitmap.CompressFormat.JPEG, 80, out)
                }
                frame.recycle()
                outThumb
            } else {
                null
            }
            thumbFile to durationMs
        } catch (_: Exception) {
            null to 0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun compressImageFromUri(
        uri: Uri,
        outFile: File,
        maxDimension: Int,
        quality: Int
    ) {
        val resolver = context.contentResolver
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }

        var sampleSize = 1
        val maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        if (maxDimension > 0 && maxSide > maxDimension) {
            while (maxSide / (sampleSize * 2) >= maxDimension) {
                sampleSize *= 2
            }
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: error("Unable to decode image")

        val scaled = if (maxDimension > 0 && maxOf(decoded.width, decoded.height) > maxDimension) {
            val scale = maxDimension.toFloat() / maxOf(decoded.width, decoded.height)
            val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
            val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                if (it != decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        FileOutputStream(outFile).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
        }
        scaled.recycle()
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }

    fun getTotalStorageBytes(): Long {
        val mediaSize = mediaDir.listFiles()?.sumOf { it.length() } ?: 0L
        val cacheSize = cameraCacheDir.listFiles()?.sumOf { it.length() } ?: 0L
        return mediaSize + cacheSize
    }

    fun clearAllMediaCache() {
        mediaDir.listFiles()?.forEach { it.delete() }
        cameraCacheDir.listFiles()?.forEach { it.delete() }
    }
}
