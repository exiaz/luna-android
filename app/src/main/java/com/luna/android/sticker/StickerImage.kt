package com.luna.android.sticker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.luna.android.appearance.CustomLogo
import java.io.ByteArrayOutputStream

object StickerImage {
    const val SIZE = 512
    private const val MAX_WEBP_BYTES = 100 * 1024
    private const val TRAY_SIZE = 96

    /** A video frame at [atMs], the embedded cover of an audio file, or the decoded image. */
    fun loadSource(context: Context, uri: Uri, isVideo: Boolean, isAudio: Boolean, atMs: Long): Bitmap? = when {
        isVideo -> withRetriever(context, uri) { r ->
            // A scaled frame avoids a full-resolution bitmap (4K is ~33 MB) for a 512 px sticker.
            if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 1024, 1024)
            else r.getFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
        }
        isAudio -> withRetriever(context, uri) { r -> r.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
        else -> CustomLogo.decodeFromUri(context, uri, maxSide = 1024)
    }

    fun durationMs(context: Context, uri: Uri): Long =
        withRetriever(context, uri) { it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() } ?: 0L

    private fun <T> withRetriever(context: Context, uri: Uri, block: (MediaMetadataRetriever) -> T?): T? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            block(retriever)
        } catch (_: RuntimeException) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** Fits [source] inside a transparent square of [size] pixels. */
    fun fit(source: Bitmap, size: Int = SIZE): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val scale = minOf(size.toFloat() / source.width, size.toFloat() / source.height)
        val w = source.width * scale
        val h = source.height * scale
        val left = (size - w) / 2f
        val top = (size - h) / 2f
        Canvas(out).drawBitmap(source, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** Static WhatsApp sticker: 512x512 WebP of at most 100 KB. */
    fun encodeWebp(sticker: Bitmap): ByteArray {
        @Suppress("DEPRECATION")
        val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        var quality = 90
        while (true) {
            val bytes = ByteArrayOutputStream().also { sticker.compress(format, quality, it) }.toByteArray()
            if (bytes.size <= MAX_WEBP_BYTES || quality <= 10) {
                check(bytes.size <= MAX_WEBP_BYTES) { "Sticker image is too large" }
                return bytes
            }
            quality -= 15
        }
    }

    fun encodeTray(sticker: Bitmap): ByteArray {
        val tray = Bitmap.createScaledBitmap(sticker, TRAY_SIZE, TRAY_SIZE, true)
        return ByteArrayOutputStream().also { tray.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
