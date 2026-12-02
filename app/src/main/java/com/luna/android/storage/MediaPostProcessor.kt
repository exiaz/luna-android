package com.luna.android.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale

internal enum class ImageFormat(val extension: String, val mimeType: String) {
    JPEG("jpg", "image/jpeg"),
    PNG("png", "image/png"),
    WEBP("webp", "image/webp"),
    GIF("gif", "image/gif"),
    HEIC("heic", "image/heic"),
}

internal fun sniffImageFormat(header: ByteArray): ImageFormat? {
    fun matches(offset: Int, signature: String): Boolean =
        header.size >= offset + signature.length && signature.indices.all {
            (header[offset + it].toInt() and 0xff) == signature[it].code
        }

    return when {
        matches(0, "\u00ff\u00d8\u00ff") -> ImageFormat.JPEG
        matches(0, "\u0089PNG") -> ImageFormat.PNG
        matches(0, "RIFF") && matches(8, "WEBP") -> ImageFormat.WEBP
        matches(0, "GIF87a") || matches(0, "GIF89a") -> ImageFormat.GIF
        header.size >= 12 && matches(4, "ftyp") -> when (String(header, 8, 4, Charsets.US_ASCII)) {
            "heic", "heix", "hevc", "hevx", "heim", "heis", "hevm", "hevs" -> ImageFormat.HEIC
            else -> null
        }
        else -> null
    }
}

internal fun sniffImageFormat(file: File): ImageFormat? = runCatching {
    file.inputStream().use { input ->
        val header = ByteArray(16)
        var size = 0
        while (size < header.size) {
            val count = input.read(header, size, header.size - size)
            if (count < 0) break
            size += count
        }
        sniffImageFormat(header.copyOf(size))
    }
}.getOrNull()

class MediaPostProcessor {

    fun process(sourceFile: File, photoFormat: PhotoDownloadFormat): File {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return sourceFile
        val parent = sourceFile.parentFile ?: return sourceFile
        val ext = sourceFile.extension.lowercase(Locale.ROOT)
        val baseName = sourceFile.nameWithoutExtension.ifBlank { "luna_media" }

        val imageFormat = sniffImageFormat(sourceFile)
        if (imageFormat != null || isImageFile(sourceFile, ext)) {
            return processImage(sourceFile, parent, baseName, imageFormat, photoFormat)
        }
        if (isVideoFile(sourceFile, ext)) {
            return processVideo(sourceFile, parent, baseName, ext)
        }
        return sourceFile
    }

    private fun isImageFile(file: File, ext: String): Boolean {
        if (ext in IMAGE_EXTS) return true
        if (ext.isNotBlank() && ext != "bin") return false
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            opts.outWidth > 0 && opts.outHeight > 0
        }.getOrDefault(false)
    }

    private fun processImage(
        sourceFile: File,
        parent: File,
        baseName: String,
        imageFormat: ImageFormat?,
        photoFormat: PhotoDownloadFormat,
    ): File {
        fun keepOriginal(): File {
            if (imageFormat != null && !sourceFile.extension.equals(imageFormat.extension, ignoreCase = true)) {
                val target = uniqueSibling(parent, baseName, imageFormat.extension)
                if (sourceFile.renameTo(target)) return target
            }
            return sourceFile
        }
        // GIF stays as-is: re-encoding would flatten animation.
        if (photoFormat == PhotoDownloadFormat.ORIGINAL ||
            imageFormat == ImageFormat.GIF ||
            (imageFormat != null && imageFormat.extension == photoFormat.extension)
        ) return keepOriginal()

        val target = uniqueSibling(parent, baseName, photoFormat.extension)
        val compressFormat = when (photoFormat) {
            PhotoDownloadFormat.PNG -> Bitmap.CompressFormat.PNG
            PhotoDownloadFormat.JPG, PhotoDownloadFormat.ORIGINAL -> Bitmap.CompressFormat.JPEG
        }
        val quality = when (photoFormat) {
            PhotoDownloadFormat.PNG -> 100
            PhotoDownloadFormat.JPG, PhotoDownloadFormat.ORIGINAL -> 95
        }

        var createdTarget = false
        val wrote = try {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, options)
            val width = options.outWidth.toLong()
            val height = options.outHeight.toLong()
            if (width <= 0 || height <= 0) return keepOriginal()
            var sampleSize = 1
            while (((width + sampleSize - 1) / sampleSize) * ((height + sampleSize - 1) / sampleSize) > MAX_IMAGE_PIXELS) {
                sampleSize *= 2
            }
            // Never downscale: keep the original bytes instead.
            if (sampleSize > 1) return keepOriginal()
            options.inSampleSize = sampleSize
            options.inJustDecodeBounds = false
            val bitmap = BitmapFactory.decodeFile(sourceFile.absolutePath, options) ?: return keepOriginal()
            try {
                val oriented = applyExifOrientation(sourceFile, bitmap)
                try {
                    createdTarget = target.createNewFile()
                    if (!createdTarget) return keepOriginal()
                    FileOutputStream(target).use { out ->
                        val ok = oriented.compress(compressFormat, quality, out)
                        out.flush()
                        ok
                    }
                } finally {
                    if (oriented !== bitmap) oriented.recycle()
                }
            } finally {
                bitmap.recycle()
            }
        } catch (_: Throwable) {
            false
        }
        if (wrote && target.length() > 0L) {
            sourceFile.delete()
            return target
        }
        if (createdTarget) target.delete()
        return keepOriginal()
    }

    private fun applyExifOrientation(sourceFile: File, bitmap: Bitmap): Bitmap {
        val orientation = try {
            ExifInterface(sourceFile.absolutePath)
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: IOException) {
            return bitmap
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(270f)
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun isVideoFile(file: File, ext: String): Boolean {
        if (ext in VIDEO_EXTS) return true
        if (ext.isNotBlank() && ext != "bin") return false
        return hasFtypHeader(file)
    }

    private fun processVideo(
        sourceFile: File,
        parent: File,
        baseName: String,
        ext: String,
    ): File {
        if (ext == "mp4") return sourceFile
        if (ext in RENAME_TO_MP4_EXTS || ext.isBlank() || hasFtypHeader(sourceFile)) {
            val target = uniqueSibling(parent, baseName, "mp4")
            if (sourceFile.renameTo(target)) return target
        }
        return sourceFile
    }

    private fun hasFtypHeader(file: File): Boolean {
        return runCatching {
            file.inputStream().use { input ->
                val header = ByteArray(12)
                val read = input.read(header)
                if (read < 12) return@use false
                val isFtyp = header[4] == 'f'.code.toByte() &&
                    header[5] == 't'.code.toByte() &&
                    header[6] == 'y'.code.toByte() &&
                    header[7] == 'p'.code.toByte()
                if (!isFtyp) return@use false
                val brand = String(header, 8, 4, Charsets.US_ASCII)
                brand in MP4_FTYP_BRANDS
            }
        }.getOrDefault(false)
    }

    internal fun uniqueSibling(dir: File, baseName: String, ext: String): File {
        val cleanBase = baseName.ifBlank { "luna_media" }
        var candidate = File(dir, "$cleanBase.$ext")
        var suffix = 1
        while (candidate.exists() || File(dir, "${candidate.name}.lpart").exists()) {
            candidate = File(dir, "$cleanBase (${suffix++}).$ext")
        }
        return candidate
    }

    private companion object {
        const val MAX_IMAGE_PIXELS = 64_000_000L
        val IMAGE_EXTS = setOf("webp", "jpg", "jpeg", "png", "heic", "avif", "bmp")
        val VIDEO_EXTS = setOf("mp4", "m4v", "mov", "3gp", "webm", "mkv")
        val RENAME_TO_MP4_EXTS = setOf("m4v", "bin")
        val MP4_FTYP_BRANDS = setOf("isom", "iso2", "mp41", "mp42", "avc1", "M4V ", "dash")
    }
}
