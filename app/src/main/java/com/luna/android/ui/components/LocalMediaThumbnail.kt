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
import com.luna.android.ui.model.MediaCategory
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object LocalThumbCache {
    val cache = LruCache<String, ImageBitmap>(48)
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
