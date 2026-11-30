package com.luna.android.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class MediaPostProcessor {

    fun process(sourceFile: File, photoFormat: PhotoDownloadFormat): File {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) return sourceFile
        val parent = sourceFile.parentFile ?: return sourceFile
        val ext = sourceFile.extension.lowercase(Locale.ROOT)
        val baseName = sourceFile.nameWithoutExtension.ifBlank { "luna_media" }

        if (isImageFile(sourceFile, ext)) {
            return processImage(sourceFile, parent, baseName, ext, photoFormat)
        }
        if (isVideoFile(sourceFile, ext)) {
            return processVideo(sourceFile, parent, baseName, ext)
        }
        return sourceFile
    }

    private fun isImageFile(file: File, ext: String): Boolean {
        if (ext in IMAGE_EXTS) return true
        if (ext.isNotBlank() && ext != "bin") return false
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        return opts.outWidth > 0 && opts.outHeight > 0
    }

    private fun processImage(
        sourceFile: File,
        parent: File,
        baseName: String,
        ext: String,
        photoFormat: PhotoDownloadFormat,
    ): File {
        val alreadyTarget = when (photoFormat) {
            PhotoDownloadFormat.JPG -> ext == "jpg" || ext == "jpeg"
            PhotoDownloadFormat.PNG -> ext == "png"
        }
        if (alreadyTarget) {
            if (ext == "jpeg") {
                val target = uniqueSibling(parent, baseName, "jpg")
                if (sourceFile.renameTo(target)) return target
            }
            return sourceFile
        }

        val bitmap = BitmapFactory.decodeFile(sourceFile.absolutePath) ?: return sourceFile
        val target = uniqueSibling(parent, baseName, photoFormat.extension)
        val compressFormat = when (photoFormat) {
            PhotoDownloadFormat.JPG -> Bitmap.CompressFormat.JPEG
            PhotoDownloadFormat.PNG -> Bitmap.CompressFormat.PNG
        }
        val quality = when (photoFormat) {
            PhotoDownloadFormat.JPG -> 95
            PhotoDownloadFormat.PNG -> 100
        }

        return try {
            val wrote = FileOutputStream(target).use { out ->
                val ok = bitmap.compress(compressFormat, quality, out)
                out.flush()
                ok
            }
            if (wrote && target.exists() && target.length() > 0L) {
                sourceFile.delete()
                target
            } else {
                target.delete()
                sourceFile
            }
        } catch (_: Throwable) {
            target.delete()
            sourceFile
        } finally {
            bitmap.recycle()
        }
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
        val IMAGE_EXTS = setOf("webp", "jpg", "jpeg", "png", "heic", "avif", "bmp")
        val VIDEO_EXTS = setOf("mp4", "m4v", "mov", "3gp", "webm", "mkv")
        val RENAME_TO_MP4_EXTS = setOf("m4v", "bin")
        val MP4_FTYP_BRANDS = setOf("isom", "iso2", "mp41", "mp42", "avc1", "M4V ", "dash")
    }
}
