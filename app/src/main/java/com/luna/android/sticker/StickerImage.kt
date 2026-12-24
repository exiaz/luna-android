package com.luna.android.sticker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.luna.android.appearance.CustomLogo
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

object StickerImage {
    const val SIZE = 512
    private const val MAX_WEBP_BYTES = 100 * 1024
    private const val MAX_ANIMATED_STATIC_BYTES = 490 * 1024
    private const val TRAY_SIZE = 96

    /** A video frame at [atMs], the embedded cover of an audio file, or the decoded image. */
    fun loadSource(context: Context, uri: Uri, isVideo: Boolean, isAudio: Boolean, atMs: Long): Bitmap? = when {
        // Some phones return no exact frame for a playable video; the nearest keyframe is better than nothing.
        isVideo -> videoFrame(context, uri, atMs, MediaMetadataRetriever.OPTION_CLOSEST)
            ?: videoFrame(context, uri, atMs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        isAudio -> withRetriever(context, uri) { r -> r.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
        else -> decodeGalleryImage(context, uri) ?: CustomLogo.decodeFromUri(context, uri, maxSide = 1024)
    }

    private fun videoFrame(context: Context, uri: Uri, atMs: Long, option: Int): Bitmap? = withRetriever(context, uri) { r ->
        // A scaled frame avoids a full-resolution bitmap (4K is ~33 MB) for a 512 px sticker.
        if (Build.VERSION.SDK_INT >= 27) r.getScaledFrameAtTime(atMs * 1000, option, 1024, 1024)
        else r.getFrameAtTime(atMs * 1000, option)
    }

    /** Uses ImageDecoder on API 28+ so portrait camera/gallery photos keep their EXIF orientation. */
    private fun decodeGalleryImage(context: Context, uri: Uri): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT < 28) return@runCatching null
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > 1024) {
                val scale = 1024.0 / longest
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
    }.getOrNull()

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

    /** Fits [source] inside a transparent square of [size] pixels, applying [cropSquare] and [transform]. */
    fun fit(
        source: Bitmap,
        size: Int = SIZE,
        cropSquare: Boolean = false,
        transform: StickerTransform = StickerTransform.IDENTITY,
    ): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val rect = transform.destRect(source.width, source.height, size.toFloat(), cropSquare)
        Canvas(out).drawBitmap(source, null, rect.toRectF(), Paint(Paint.FILTER_BITMAP_FLAG))
        val coversFullCanvas = rect.left <= 0.5f && rect.top <= 0.5f && rect.right >= size - 0.5f && rect.bottom >= size - 0.5f
        if (coversFullCanvas && !source.hasAlpha()) {
            out.setHasAlpha(false)
        }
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

    /**
     * Static photo encoded as a 2-frame animated WebP (512x512, <= 490 KB) so static photos
     * and moving video stickers share a single unified WhatsApp pack.
     */
    fun encodeAnimatedStaticWebp(sticker: Bitmap): ByteArray {
        @Suppress("DEPRECATION")
        val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        val qualities = intArrayOf(88, 74, 58, 42, 26, 14)
        for (quality in qualities) {
            val single = ByteArrayOutputStream().also { sticker.compress(format, quality, it) }.toByteArray()
            val wrapped = AnimatedWebpWriter.wrapStaticFrame(single, SIZE, SIZE)
            if (wrapped.size <= MAX_ANIMATED_STATIC_BYTES) return wrapped
        }
        error("Sticker image is too large")
    }

    fun encodeTray(sticker: Bitmap): ByteArray {
        val tray = Bitmap.createScaledBitmap(sticker, TRAY_SIZE, TRAY_SIZE, true)
        return ByteArrayOutputStream().also { tray.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    /**
     * If [uri] points to an existing animated WebP sticker already within WhatsApp's 500 KB budget,
     * returns its raw bytes so users can add existing animated .webp stickers without flattening them.
     */
    fun readExistingAnimatedWebp(context: Context, uri: Uri): ByteArray? = runCatching {
        val mime = context.contentResolver.getType(uri).orEmpty()
        if (mime.isNotEmpty() && !mime.contains("webp", ignoreCase = true) && mime != "application/octet-stream") {
            return@runCatching null
        }
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArrayOutputStream()
            val chunk = ByteArray(16_384)
            var total = 0
            while (true) {
                val n = input.read(chunk)
                if (n <= 0) break
                total += n
                if (total > StickerAnimated.MAX_BYTES) return@runCatching null
                buf.write(chunk, 0, n)
            }
            buf.toByteArray()
        } ?: return@runCatching null
        if (AnimatedWebpWriter.isAnimatedWebp(bytes)) bytes else null
    }.getOrNull()
}
