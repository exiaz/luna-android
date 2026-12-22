package com.luna.android.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.luna.android.ui.model.DownloadItem
import com.luna.android.ui.model.DownloadStatus
import com.luna.android.ui.model.MediaCategory
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object LocalThumbCache {
    val cache = LruCache<String, ImageBitmap>(48)
    val details = LruCache<String, String>(256)
}

/** "0:32 · 1080×1920" for a saved file; null while loading or when the file has neither. */
@Composable
fun rememberMediaDetails(item: DownloadItem): String? {
    val key = item.contentUri ?: item.localFilePath
    val readable = item.status == DownloadStatus.COMPLETED &&
        item.category in setOf(MediaCategory.PHOTO, MediaCategory.VIDEO, MediaCategory.AUDIO)
    if (!readable || key.isNullOrBlank()) return null
    val context = LocalContext.current
    val details by produceState(LocalThumbCache.details.get(key), key) {
        // produceState keeps the previous file's value when the key changes, so always start from this key's cache.
        value = LocalThumbCache.details.get(key)
            ?: withContext(Dispatchers.IO) { runCatching { readMediaDetails(context, item) }.getOrNull() }
                ?.also { LocalThumbCache.details.put(key, it) }
    }
    return details?.takeIf { it.isNotEmpty() }
}

private fun readMediaDetails(context: Context, item: DownloadItem): String {
    val uri = item.contentUri?.let(Uri::parse) ?: Uri.fromFile(File(item.localFilePath.orEmpty()))
    if (item.category == MediaCategory.PHOTO) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        return mediaDetailsLabel(0L, opts.outWidth, opts.outHeight)
    }
    val retriever = MediaMetadataRetriever()
    try {
        retriever.setDataSource(context, uri)
        fun number(key: Int) = retriever.extractMetadata(key)?.toLongOrNull() ?: 0L
        val width = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
        val height = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
        val sideways = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180L != 0L
        return mediaDetailsLabel(
            number(MediaMetadataRetriever.METADATA_KEY_DURATION),
            if (sideways) height else width,
            if (sideways) width else height,
        )
    } finally {
        runCatching { retriever.release() }
    }
}

internal fun mediaDetailsLabel(durationMs: Long, width: Int, height: Int): String {
    val seconds = (durationMs + 500L) / 1000L
    val duration = when {
        durationMs <= 0L -> null
        seconds >= 3600L -> String.format(Locale.US, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
        else -> String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
    }
    val size = if (width > 0 && height > 0) "$width×$height" else null
    return listOfNotNull(duration, size).joinToString(" · ")
}

/**
 * Loads a cached local thumbnail for completed photo/video downloads on [Dispatchers.IO],
 * rendering [fallback] when unavailable or still downloading.
 */
@Composable
fun LocalMediaThumbnail(
    item: DownloadItem,
    modifier: Modifier = Modifier,
    fallback: @Composable () -> Unit = {},
) {
    val isVisual = item.category == MediaCategory.PHOTO || item.category == MediaCategory.VIDEO
    val key = item.contentUri ?: item.localFilePath
    if (!isVisual || key.isNullOrBlank()) {
        Box(modifier = modifier) { fallback() }
        return
    }

    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(
        initialValue = LocalThumbCache.cache.get(key),
        key1 = key,
        key2 = item.category,
    ) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) {
                loadThumbnailBitmap(context, item.contentUri, item.localFilePath, item.category)
                    ?.asImageBitmap()
            }
            if (loaded != null) {
                LocalThumbCache.cache.put(key, loaded)
                value = loaded
            }
        }
    }

    Box(modifier = modifier) {
        val img = bitmap
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            fallback()
        }
    }
}

private fun loadThumbnailBitmap(
    context: Context,
    contentUri: String?,
    localFilePath: String?,
    category: MediaCategory,
): Bitmap? {
    if (!contentUri.isNullOrBlank()) {
        val uri = runCatching { Uri.parse(contentUri) }.getOrNull() ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                return context.contentResolver.loadThumbnail(uri, Size(256, 256), null)
            }
        }
        if (category == MediaCategory.PHOTO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    return decodeSampledStream(context, uri)
                }
            }
        }
    }

    val path = localFilePath?.takeIf { it.isNotBlank() } ?: return null
    val file = File(path)
    if (!file.exists()) return null

    return if (category == MediaCategory.VIDEO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    } else {
        decodeSampledFile(file.absolutePath)
    }
}

private fun decodeSampledStream(context: Context, uri: Uri): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    opts.inSampleSize = calculateInSampleSize(opts.outWidth, opts.outHeight, 256, 256)
    opts.inJustDecodeBounds = false
    return context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
}

private fun decodeSampledFile(path: String): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, opts)
    opts.inSampleSize = calculateInSampleSize(opts.outWidth, opts.outHeight, 256, 256)
    opts.inJustDecodeBounds = false
    return BitmapFactory.decodeFile(path, opts)
}

private fun calculateInSampleSize(width: Int, height: Int, reqW: Int, reqH: Int): Int {
    var inSampleSize = 1
    if (height > reqH || width > reqW) {
        val halfH = height / 2
        val halfW = width / 2
        while (halfH / inSampleSize >= reqH && halfW / inSampleSize >= reqW) {
            inSampleSize *= 2
        }
    }
    return inSampleSize.coerceAtLeast(1)
}
