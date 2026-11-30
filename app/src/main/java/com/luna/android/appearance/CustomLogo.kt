package com.luna.android.appearance

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.net.Uri
import android.util.AtomicFile
import com.luna.android.MainActivity
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt

object CustomLogo {
    fun cropToSquare(source: Bitmap, zoom: Float, size: Int = 512): Bitmap {
        require(zoom.isFinite() && zoom >= 1f) { "Zoom must be finite and at least 1." }
        require(size > 0) { "Size must be positive." }
        val side = (minOf(source.width, source.height) / zoom).toInt().coerceAtLeast(1)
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
    }

    fun decodeFromUri(context: Context, uri: Uri, maxSide: Int = 1536): Bitmap? = runCatching {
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
        val shortcut = ShortcutInfo.Builder(context, "luna_photo_shortcut")
            .setShortLabel("Luna")
            .setIntent(intent)
            .setIcon(Icon.createWithAdaptiveBitmap(logo))
            .build()
        manager.requestPinShortcut(shortcut, null)
    }.getOrDefault(false)

    private fun logoFile(context: Context): AtomicFile =
        AtomicFile(File(context.filesDir, "custom_logo.png"))
}
