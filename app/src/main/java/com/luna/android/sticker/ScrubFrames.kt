package com.luna.android.sticker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.media.Image
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.math.sqrt

/** Evenly spaced preview frames over a whole video. Written by one decoder thread, read by the UI. */
class ScrubTimeline<T : Any>(val durationMs: Long, maxSlots: Int = MAX_SLOTS) {
    val slots = (durationMs / MIN_STEP_MS).toInt().coerceIn(1, maxSlots)
    private val frames = AtomicReferenceArray<T>(slots)

    /** How far a frame may be from the finger before it is misleading: about 1% of the timeline. */
    private val reach = (slots + 99) / 100

    /** No more frames will come, so the nearest one is the best answer at any distance. */
    @Volatile
    var complete = false

    @Volatile
    var frameMs = 1_000f / 30f

    fun slotOf(ms: Long): Int = (ms * slots / durationMs.coerceAtLeast(1L)).toInt().coerceIn(0, slots - 1)

    fun has(ms: Long): Boolean = frames.get(slotOf(ms)) != null

    fun put(ms: Long, frame: T) = frames.set(slotOf(ms), frame)

    fun nearest(ms: Long): T? {
        // A slot keeps its first frame, so round to the closest slot start.
        val at = slotOf(ms + durationMs / slots / 2)
        for (d in 0..(if (complete) slots else reach)) {
            (if (at - d >= 0) frames.get(at - d) else null)?.let { return it }
            (if (at + d < slots) frames.get(at + d) else null)?.let { return it }
        }
        return null
    }

    fun hasGaps(): Boolean = (0 until slots).any { slot ->
        (slot - reach..slot + reach).none { it in 0 until slots && frames.get(it) != null }
    }

    companion object {
        /** 240 frames of [ScrubFrames.MAX_PIXELS] in RGB_565 is about 30 MB. */
        const val MAX_SLOTS = 240
        private const val MIN_STEP_MS = 33L
    }
}

/**
 * Decodes small frames ahead of time so the picture can follow the finger. Social videos have a keyframe only
 * every ~5 s, which makes a live exact seek far too slow for a drag.
 */
object ScrubFrames {
    internal const val MAX_PIXELS = 64_000
    private const val TIMEOUT_US = 10_000L

    // shortcut: longer videos with sparse keyframes keep live seeking, revisit if long sources become common.
    private const val MAX_DENSE_MS = 5 * 60_000L

    /** Keyframes first (fast, whole timeline), then every frame when those leave gaps. Blocking; safe to repeat. */
    fun fill(context: Context, uri: Uri, timeline: ScrubTimeline<ImageBitmap>, isActive: () -> Boolean) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val fps = runCatching { format.getInteger(MediaFormat.KEY_FRAME_RATE) }.getOrDefault(30)
            timeline.frameMs = 1_000f / fps.coerceIn(10, 120)
            val rotation = runCatching { format.getInteger(MediaFormat.KEY_ROTATION) }.getOrDefault(0)

            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME) ?: return)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            val converter = Converter(rotation)

            if (!decode(extractor, decoder, timeline, converter, keyframesOnly = true, isActive)) return
            if (timeline.hasGaps()) {
                if (timeline.durationMs > MAX_DENSE_MS) return
                decoder.flush()
                if (!decode(extractor, decoder, timeline, converter, keyframesOnly = false, isActive)) return
            }
            timeline.complete = true
        } catch (_: Exception) {
            // Codec or container not readable here: the caller keeps live seeking.
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** True when the pass reached the end of the video. */
    private fun decode(
        extractor: MediaExtractor,
        decoder: MediaCodec,
        timeline: ScrubTimeline<ImageBitmap>,
        converter: Converter,
        keyframesOnly: Boolean,
        isActive: () -> Boolean,
    ): Boolean {
        extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var idle = 0
        while (isActive() && idle < 300) {
            if (!inputDone) {
                val inIdx = decoder.dequeueInputBuffer(TIMEOUT_US)
                val buf = if (inIdx >= 0) decoder.getInputBuffer(inIdx) else null
                if (buf != null) {
                    val size = extractor.readSampleData(buf, 0)
                    val timeUs = extractor.sampleTime
                    if (size < 0) {
                        decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(inIdx, 0, size, timeUs, 0)
                        if (keyframesOnly) {
                            val nextSlotUs = (timeline.slotOf(timeUs / 1_000L) + 1) * timeline.durationMs * 1_000L / timeline.slots
                            extractor.seekTo(maxOf(nextSlotUs, timeUs + 1), MediaExtractor.SEEK_TO_NEXT_SYNC)
                            // Some containers return to the last keyframe when there is no next one.
                            if (extractor.sampleTime <= timeUs) while (extractor.advance()) Unit
                        } else {
                            extractor.advance()
                        }
                    }
                }
            }
            val outIdx = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
            if (outIdx < 0) {
                if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) idle++
                continue
            }
            idle = 0
            val ms = info.presentationTimeUs / 1_000L
            if (info.size > 0 && !timeline.has(ms)) {
                val image = decoder.getOutputImage(outIdx) ?: return false
                val frame = image.use { converter.toBitmap(it, decoder.getOutputFormat(outIdx)) } ?: return false
                timeline.put(ms, frame.asImageBitmap())
            }
            decoder.releaseOutputBuffer(outIdx, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return true
        }
        return false
    }

    private class Converter(private val rotation: Int) {
        private var rows = Array(3) { ByteArray(0) }
        private var pixels = IntArray(0)

        fun toBitmap(image: Image, format: MediaFormat): Bitmap? {
            if (image.format != ImageFormat.YUV_420_888) return null
            val crop = image.cropRect
            val srcW = crop.width()
            val srcH = crop.height()
            if (srcW <= 0 || srcH <= 0) return null
            val scale = minOf(1f, sqrt(MAX_PIXELS.toFloat() / (srcW.toFloat() * srcH)))
            val w = (srcW * scale).toInt().coerceAtLeast(1)
            val h = (srcH * scale).toInt().coerceAtLeast(1)
            if (pixels.size != w * h) pixels = IntArray(w * h)

            // Same matrix as the player, so colours do not jump when the exact frame replaces this one.
            val bt709 = runCatching { format.getInteger(MediaFormat.KEY_COLOR_STANDARD) }.getOrNull() == MediaFormat.COLOR_STANDARD_BT709
            val rv = if (bt709) 1836 else 1634
            val gv = if (bt709) 546 else 833
            val gu = if (bt709) 218 else 400
            val bu = if (bt709) 2163 else 2066

            val planes = image.planes
            for (y in 0 until h) {
                val sy = crop.top + y * srcH / h
                for (p in 0..2) rows[p] = readRow(planes[p].buffer, if (p == 0) sy * planes[p].rowStride else (sy shr 1) * planes[p].rowStride, planes[p].rowStride, rows[p])
                for (x in 0 until w) {
                    val sx = crop.left + x * srcW / w
                    val luma = 1192 * ((rows[0][sx * planes[0].pixelStride].toInt() and 0xFF) - 16).coerceAtLeast(0)
                    val u = (rows[1][(sx shr 1) * planes[1].pixelStride].toInt() and 0xFF) - 128
                    val v = (rows[2][(sx shr 1) * planes[2].pixelStride].toInt() and 0xFF) - 128
                    val r = ((luma + rv * v) shr 10).coerceIn(0, 255)
                    val g = ((luma - gv * v - gu * u) shr 10).coerceIn(0, 255)
                    val b = ((luma + bu * u) shr 10).coerceIn(0, 255)
                    pixels[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
            val upright = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
            upright.setPixels(pixels, 0, w, 0, 0, w, h)
            if (rotation % 360 == 0) return upright
            return Bitmap.createBitmap(upright, 0, 0, w, h, Matrix().apply { setRotate(rotation.toFloat()) }, false)
        }

        /** Copies one row in bulk: single reads from codec memory are slow. The last row may be shorter. */
        private fun readRow(buffer: ByteBuffer, offset: Int, stride: Int, into: ByteArray): ByteArray {
            val row = if (into.size >= stride) into else ByteArray(stride)
            val src = buffer.duplicate()
            src.position(offset)
            src.get(row, 0, minOf(stride, src.remaining()))
            return row
        }
    }
}
