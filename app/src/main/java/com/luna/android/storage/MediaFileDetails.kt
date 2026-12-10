package com.luna.android.storage

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.DataInputStream
import java.io.File
import java.io.InputStream

internal data class MediaFileDetails(
    val sizeBytes: Long?,
    val format: String? = null,
    val codec: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val sampleRate: Int? = null,
    val bitsPerSample: Int? = null,
)

internal fun readMediaFileDetails(context: Context, contentUri: String?, localFilePath: String?): MediaFileDetails? {
    fun openFile(): AssetFileDescriptor? =
        contentUri?.let { uri ->
            runCatching { context.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r") }.getOrNull()
        } ?: localFilePath?.let { path ->
            runCatching {
                val file = File(path).takeIf { it.isFile } ?: return@runCatching null
                AssetFileDescriptor(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, file.length())
            }.getOrNull()
        }

    val source = openFile() ?: return null
    val fileDetails = source.use { asset ->
        val details = MediaFileDetails(sizeBytes = asset.length.takeIf { it >= 0 })
        val fromHeader = runCatching {
            asset.createInputStream().buffered().use readHeader@{ input ->
                input.mark(42)
                val flac = readFlacStreamInfo(input)
                if (flac != null) {
                    return@readHeader details.copy(
                        format = "FLAC",
                        sampleRate = flac.sampleRate.takeIf { it > 0 },
                        bitsPerSample = flac.bitsPerSample.takeIf { it >= 4 },
                    )
                }
                input.reset()
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(input, null, bounds)
                bounds.outMimeType?.let { mime ->
                    details.copy(
                        format = mediaFormatLabel(mime),
                        width = bounds.outWidth.takeIf { it > 0 },
                        height = bounds.outHeight.takeIf { it > 0 },
                    )
                }
            }
        }.getOrNull()
        if (fromHeader != null) return fromHeader
        details
    }

    return openFile()?.use { asset ->
        val length = asset.length
        if (length < 0 && asset.startOffset != 0L) return@use fileDetails

        val retriever = MediaMetadataRetriever()
        val container = try {
            runCatching {
                if (length >= 0) retriever.setDataSource(asset.fileDescriptor, asset.startOffset, length)
                else retriever.setDataSource(asset.fileDescriptor)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            }.getOrNull()
        } finally {
            runCatching { retriever.release() }
        }

        val extractor = MediaExtractor()
        val track = try {
            runCatching {
                if (length >= 0) extractor.setDataSource(asset.fileDescriptor, asset.startOffset, length)
                else extractor.setDataSource(asset.fileDescriptor)
                val tracks = (0 until extractor.trackCount).map(extractor::getTrackFormat)
                tracks.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                    ?: tracks.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            }.getOrNull()
        } finally {
            extractor.release()
        }
        fileDetails.copy(
            format = container?.let(::mediaFormatLabel),
            codec = track?.getString(MediaFormat.KEY_MIME)?.let(::mediaFormatLabel),
            width = track?.positiveInt(MediaFormat.KEY_WIDTH),
            height = track?.positiveInt(MediaFormat.KEY_HEIGHT),
            sampleRate = track?.positiveInt(MediaFormat.KEY_SAMPLE_RATE),
        )
    } ?: fileDetails
}

private fun MediaFormat.positiveInt(key: String): Int? =
    runCatching { getInteger(key) }.getOrNull()?.takeIf { it > 0 }

private fun mediaFormatLabel(mime: String): String = when (mime) {
    "image/jpeg" -> "JPEG"
    "image/png" -> "PNG"
    "image/webp" -> "WebP"
    "image/gif" -> "GIF"
    "audio/mp4", "video/mp4" -> "MP4"
    "audio/webm", "video/webm" -> "WebM"
    "audio/x-matroska", "video/x-matroska" -> "Matroska"
    "audio/ogg", "application/ogg" -> "Ogg"
    "audio/flac" -> "FLAC"
    "audio/mpeg" -> "MP3"
    "audio/wav", "audio/x-wav" -> "WAV"
    "audio/mp4a-latm" -> "AAC"
    "audio/raw" -> "PCM"
    "audio/opus" -> "Opus"
    "audio/vorbis" -> "Vorbis"
    "video/avc" -> "H.264"
    "video/hevc" -> "HEVC"
    "video/av01" -> "AV1"
    "video/x-vnd.on2.vp8" -> "VP8"
    "video/x-vnd.on2.vp9" -> "VP9"
    else -> mime
}

internal data class FlacStreamInfo(val sampleRate: Int, val bitsPerSample: Int, val totalSamples: Long)

internal fun readFlacStreamInfo(stream: InputStream): FlacStreamInfo? = runCatching {
    val input = DataInputStream(stream)
    if (input.readInt() != 0x664C6143 || (input.readInt() and Int.MAX_VALUE) != 34) return null
    input.readFully(ByteArray(10))
    val fields = input.readLong()
    input.readFully(ByteArray(16))
    // STREAMINFO packs sample rate, channels, bit depth and sample count into 64 bits.
    FlacStreamInfo(
        sampleRate = (fields ushr 44).toInt(),
        bitsPerSample = ((fields ushr 36) and 31L).toInt() + 1,
        totalSamples = fields and 0xF_FFFF_FFFFL,
    )
}.getOrNull()
