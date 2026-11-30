package com.luna.android.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.util.Locale

data class PublishedMedia(
    val uri: Uri?,
    val relativeFolder: String,
    val mimeType: String,
)

class MediaStoragePublisher(private val context: Context) {

    fun classifyFolder(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            in VIDEO_EXTS -> "Movies/Luna"
            in PHOTO_EXTS -> "Pictures/Luna"
            else -> "Downloads/Luna"
        }
    }

    fun mimeTypeFor(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: when (ext) {
                in VIDEO_EXTS -> "video/mp4"
                in PHOTO_EXTS -> "image/jpeg"
                else -> "application/octet-stream"
            }
    }

    fun publish(sourceFile: File, customTreeUri: Uri? = null): PublishedMedia {
        val fileName = sourceFile.name
        val mime = mimeTypeFor(fileName)
        val relativeFolder = classifyFolder(fileName)

        if (customTreeUri != null) {
            var created: Uri? = null
            val publishedSaf = runCatching {
                val docId = DocumentsContract.getTreeDocumentId(customTreeUri)
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(customTreeUri, docId)
                created = DocumentsContract.createDocument(context.contentResolver, parentUri, mime, fileName)
                val targetUri = created ?: throw IOException("Cannot create SAF document")
                val out = context.contentResolver.openOutputStream(targetUri)
                    ?: throw IOException("Cannot open SAF output stream")
                out.use { stream ->
                    sourceFile.inputStream().use { input -> input.copyTo(stream) }
                }
                PublishedMedia(targetUri, "Custom SAF", mime)
            }.getOrNull()
            if (publishedSaf != null) return publishedSaf
            created?.let { runCatching { DocumentsContract.deleteDocument(context.contentResolver, it) } }
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return PublishedMedia(Uri.fromFile(sourceFile), relativeFolder, mime)
        }

        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val (collection, baseDir) = when (ext) {
            in VIDEO_EXTS -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_MOVIES
            in PHOTO_EXTS -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_PICTURES
            else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI to Environment.DIRECTORY_DOWNLOADS
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$baseDir/Luna")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val resolver = context.contentResolver
        val itemUri = resolver.insert(collection, values)
            ?: return PublishedMedia(Uri.fromFile(sourceFile), relativeFolder, mime)

        return try {
            val out = resolver.openOutputStream(itemUri)
                ?: throw IOException("Cannot open MediaStore output stream")
            out.use { stream ->
                sourceFile.inputStream().use { input -> input.copyTo(stream) }
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            PublishedMedia(itemUri, relativeFolder, mime)
        } catch (t: Throwable) {
            runCatching { resolver.delete(itemUri, null, null) }
            PublishedMedia(Uri.fromFile(sourceFile), relativeFolder, mime)
        }
    }

    private companion object {
        val VIDEO_EXTS = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp")
        val PHOTO_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "avif")
    }
}
