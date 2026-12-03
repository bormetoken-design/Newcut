package com.newcut.editor.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.util.Locale

data class MediaProbeResult(
    val displayName: String,
    val durationMs: Long,
    val isImage: Boolean
)

object MediaMetadataHelper {

    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "bmp", "heic")

    fun probe(
        context: Context,
        uri: Uri,
        fallbackName: String = "Media Clip",
        forceImage: Boolean = false
    ): MediaProbeResult {
        val displayName = queryDisplayName(context, uri) ?: fallbackName
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val ext = displayName.substringAfterLast('.', "").lowercase(Locale.US)
        val isImage = forceImage || (mime?.startsWith("image/") == true) || (ext in imageExtensions)

        val durationMs = if (isImage) {
            4000L
        } else {
            queryDurationMs(context, uri).coerceAtLeast(1000L)
        }
        return MediaProbeResult(displayName = displayName, durationMs = durationMs, isImage = isImage)
    }

    fun loadThumbnail(
        context: Context,
        uriString: String,
        isImage: Boolean,
        targetWidth: Int = 160,
        targetHeight: Int = 90
    ): Bitmap? {
        val uri = Uri.parse(uriString)
        return if (isImage) {
            loadImageThumbnail(context, uri, targetWidth, targetHeight)
        } else {
            loadVideoThumbnail(context, uri, targetWidth, targetHeight)
        }
    }

    private fun loadImageThumbnail(
        context: Context,
        uri: Uri,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }

            var sampleSize = 1
            while ((bounds.outWidth / sampleSize) > targetWidth * 2 &&
                (bounds.outHeight / sampleSize) > targetHeight * 2
            ) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null
            Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true)
        }.getOrNull()
    }

    private fun loadVideoThumbnail(
        context: Context,
        uri: Uri,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file" && uri.path != null) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return null
            Bitmap.createScaledBitmap(frame, targetWidth, targetHeight, true)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun openStream(context: Context, uri: Uri) =
        if (uri.scheme == "file" && uri.path != null) {
            java.io.File(uri.path!!).takeIf { it.exists() }?.inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
        }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") {
            return uri.lastPathSegment
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }

    private fun queryDurationMs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            if (uri.scheme == "file" && uri.path != null) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            durationStr?.toLongOrNull() ?: 5000L
        } catch (_: Throwable) {
            5000L
        } finally {
            runCatching { retriever.release() }
        }
    }
}
