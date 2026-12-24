package com.luna.android.storage

import com.luna.android.R
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.util.Locale

internal fun sharedContentUriOrNull(uri: String?): String? = uri?.takeIf { it.startsWith("content://") }

data class PublishedMedia(
    val uri: Uri?,
    val relativeFolder: String,
    val mimeType: String,
)

class MediaStoragePublisher(private val context: Context) {

    fun mimeTypeFor(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "mp3" -> "audio/mpeg"
            "opus" -> "audio/opus"
            "ogg" -> "audio/ogg"
            "alac", "m4a" -> "audio/mp4"
            "aiff" -> "audio/aiff"
            "dsf" -> "audio/dsf"
            "wv" -> "audio/x-wavpack"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: when (ext) {
                    in VIDEO_EXTS -> "video/mp4"
                    in PHOTO_EXTS -> "image/jpeg"
                    in AUDIO_EXTS -> "audio/mp4"
                    else -> "application/octet-stream"
                }
        }
    }

    fun publish(
        sourceFile: File,
        folders: FolderSettings = FolderSettings(),
        sourceUrl: String? = null,
        customTreeUri: Uri? = null,
    ): PublishedMedia {
        val imageFormat = sniffImageFormat(sourceFile)
        val fileName = if (imageFormat != null && !sourceFile.extension.equals(imageFormat.extension, ignoreCase = true)) {
            "${sourceFile.nameWithoutExtension.ifBlank { "luna_media" }}.${imageFormat.extension}"
        } else {
            sourceFile.name
        }
        val mime = imageFormat?.mimeType ?: mimeTypeFor(fileName)
        val kind = if (imageFormat != null) MediaKind.PHOTO else MediaKind.of(fileName)
        val relativeFolder = folders.resolve(fileName, sourceUrl)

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
                PublishedMedia(targetUri, "Custom folder", mime)
            }.getOrNull()
            if (publishedSaf != null) return publishedSaf
            created?.let { runCatching { DocumentsContract.deleteDocument(context.contentResolver, it) } }
        }

        val appStorage = PublishedMedia(Uri.fromFile(sourceFile), context.getString(R.string.app_storage), mime)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return appStorage

        val collection = when (kind) {
            MediaKind.VIDEO -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            MediaKind.PHOTO -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            MediaKind.AUDIO -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            MediaKind.FILE -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativeFolder)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val resolver = context.contentResolver
        val itemUri = runCatching { resolver.insert(collection, values) }.getOrNull()
            ?: return appStorage

        return try {
            val out = resolver.openOutputStream(itemUri)
                ?: throw IOException("Cannot open MediaStore output stream")
            out.use { stream ->
                sourceFile.inputStream().use { input -> input.copyTo(stream) }
            }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            if (resolver.update(itemUri, values, null, null) == 0) {
                throw IOException("Cannot finalize MediaStore item")
            }
            PublishedMedia(itemUri, relativeFolder, mime)
        } catch (t: Throwable) {
            runCatching { resolver.delete(itemUri, null, null) }
            appStorage
        }
    }

    private companion object {
        val VIDEO_EXTS = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp")
        val PHOTO_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "avif")
        val AUDIO_EXTS = setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav", "alac", "aiff", "dsf", "wv")
    }
}
