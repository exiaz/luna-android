package com.luna.android.appearance

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.ImageDecoder
import android.graphics.drawable.Icon
import android.os.Build
import android.net.Uri
import android.util.AtomicFile
import com.luna.android.MainActivity
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

/** Pure geometry, kept free of Android classes so it runs in JVM unit tests. */
object LogoGeometry {
    const val ADAPTIVE_CANVAS = 432
    private const val SAFE_ZONE = 66
    private const val FULL_CANVAS = 108

    /** Side of the centred square cropped from a [width] x [height] image at [zoom]. */
    fun cropSide(width: Int, height: Int, zoom: Float): Int {
        require(zoom.isFinite() && zoom >= 1f) { "Zoom must be finite and at least 1." }
        return (minOf(width, height) / zoom).toInt().coerceAtLeast(1)
    }

    /** Side of the photo inside the adaptive canvas: the 66dp safe zone of the 108dp icon. */
    fun adaptiveInnerSide(canvas: Int = ADAPTIVE_CANVAS): Int = canvas * SAFE_ZONE / FULL_CANVAS
}

object CustomLogo {
    const val SHORTCUT_ID = "luna_photo_shortcut"
    private const val ADAPTIVE_BACKGROUND = 0xFF0E0B0F.toInt()

    fun cropToSquare(source: Bitmap, zoom: Float, size: Int = 512): Bitmap {
        require(size > 0) { "Size must be positive." }
        val side = LogoGeometry.cropSide(source.width, source.height, zoom)
        val left = (source.width - side) / 2
        val top = (source.height - side) / 2
        val cropped = Bitmap.createBitmap(source, left, top, side, side)
        val scaled = Bitmap.createScaledBitmap(cropped, size, size, true)
        if (cropped !== source && cropped !== scaled) cropped.recycle()
        return scaled
    }

    @Synchronized
    fun save(context: Context, logo: Bitmap) {
        val file = logoFile(context)
        val output = file.startWrite()
        try {
            if (!logo.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                throw IOException("Could not encode the custom logo as PNG.")
            }
            file.finishWrite(output)
        } catch (error: Throwable) {
            file.failWrite(output)
            throw error
        }
    }

    @Synchronized
    fun load(context: Context): Bitmap? = runCatching {
        logoFile(context).openRead().use { BitmapFactory.decodeStream(it) }
    }.getOrNull()

    @Synchronized
    fun clear(context: Context) {
        logoFile(context).delete()
        runCatching {
            val manager = context.getSystemService(ShortcutManager::class.java) ?: return@runCatching
            manager.removeDynamicShortcuts(listOf(SHORTCUT_ID))
            manager.disableShortcuts(listOf(SHORTCUT_ID), "Custom photo removed")
        }
    }

    /** Square logo centred on a dark canvas, circle-clipped inside the adaptive safe zone. */
    fun toAdaptiveBitmap(logo: Bitmap): Bitmap {
        val canvasSize = LogoGeometry.ADAPTIVE_CANVAS
        val inner = LogoGeometry.adaptiveInnerSide()
        val out = Bitmap.createBitmap(canvasSize, canvasSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(ADAPTIVE_BACKGROUND)
        val offset = (canvasSize - inner) / 2f
        val scaled = Bitmap.createScaledBitmap(logo, inner, inner, true)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(scaled, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        canvas.translate(offset, offset)
        canvas.drawCircle(inner / 2f, inner / 2f, inner / 2f, paint)
        return out
    }

    fun decodeFromUri(context: Context, uri: Uri, maxSide: Int = 1536): Bitmap? =
        decodeWithFactory(context, uri, maxSide) ?: decodeWithImageDecoder(context, uri, maxSide)

    // HEIC/HEIF and some other formats only decode through ImageDecoder (API 28+).
    private fun decodeWithImageDecoder(context: Context, uri: Uri, maxSide: Int): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT < 28 || maxSide <= 0) return@runCatching null
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > maxSide) {
                val scale = maxSide.toDouble() / longest
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1),
                )
            }
        }
    }.getOrNull()

    private fun decodeWithFactory(context: Context, uri: Uri, maxSide: Int): Bitmap? = runCatching {
        if (maxSide <= 0) return@runCatching null
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        val longestSide = maxOf(bounds.outWidth, bounds.outHeight)
        var sampleSize = 1
        while (longestSide / sampleSize / 2 >= maxSide) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return@runCatching null
        val decodedSide = maxOf(bitmap.width, bitmap.height)
        if (decodedSide <= maxSide) return@runCatching bitmap

        val scale = maxSide.toDouble() / decodedSide
        val width = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val height = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        if (scaled !== bitmap) bitmap.recycle()
        scaled
    }.getOrNull()

    fun requestPinnedShortcut(context: Context, logo: Bitmap): Boolean = runCatching {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return@runCatching false
        if (!manager.isRequestPinShortcutSupported) return@runCatching false
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: return@runCatching false
        intent.action = Intent.ACTION_MAIN
        // Keep the shortcut launchable when its original launcher alias is disabled.
        intent.setClass(context, MainActivity::class.java)
        val shortcut = ShortcutInfo.Builder(context, SHORTCUT_ID)
            .setShortLabel("Luna")
            .setIntent(intent)
            .setIcon(Icon.createWithAdaptiveBitmap(toAdaptiveBitmap(logo)))
            .build()
        manager.requestPinShortcut(shortcut, null)
    }.getOrDefault(false)

    private fun logoFile(context: Context): AtomicFile =
        AtomicFile(File(context.filesDir, "custom_logo.png"))
}
