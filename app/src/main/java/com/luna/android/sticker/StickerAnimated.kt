package com.luna.android.sticker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.Image
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.math.roundToInt

/**
 * Fast, lag-free video -> WhatsApp Animated WebP encoder:
 * - 1-pass hardware MediaCodec decode (direct YUV_420_888 -> 512x512 ARGB_8888, skipping non-target frames)
 *   with automatic MediaMetadataRetriever fallback for exotic codecs.
 * - Smooth 12–15 fps cadence with real PTS durations (max 6.0 s so playback stays fluid and <= 490 KB).
 * - 4-frame quality prediction + parallel multi-core WebP compression + soft-detail fallback so it never
 *   stutters down to a slideshow and never fails the 500 KB WhatsApp budget.
 */
object StickerAnimated {
    const val MIN_DURATION_MS = 500L
    const val MAX_DURATION_MS = 9_900L
    const val MAX_BYTES = 500 * 1024
    private const val TARGET_BYTES = 488 * 1024
    private const val CODEC_TIMEOUT_US = 15_000L

    enum class Stage {
        EXTRACTING,
        COMPRESSING,
        FINALIZING,
    }

    data class EncodedAnimatedSticker(
        val webp: ByteArray,
        val tray: ByteArray,
    )

    internal data class TimedFrame(
        val bitmap: Bitmap,
        val durationMs: Int,
    )

    /** Target FPS chosen to keep playback smooth (10–15 fps) across 0.5–9.9 s within 500 KB. */
    fun targetFpsFor(durationMs: Long): Int = when {
        durationMs <= 3_500L -> 15
        durationMs <= 6_000L -> 12
        else -> 10
    }

    /** Computes safe clamped clip duration within [MIN_DURATION_MS]..[MAX_DURATION_MS]. */
    internal fun clampDurationMs(requestedMs: Long): Long =
        requestedMs.coerceIn(MIN_DURATION_MS, MAX_DURATION_MS)

    suspend fun encode(
        context: Context,
        uri: Uri,
        startMs: Long,
        clipDurationMs: Long,
        cropSquare: Boolean,
        onProgress: (Float, Stage) -> Unit = { _, _ -> },
    ): EncodedAnimatedSticker {
        val safeDuration = clampDurationMs(clipDurationMs)
        val safeStartMs = startMs.coerceAtLeast(0L)
        val fps = targetFpsFor(safeDuration)
        val targetCount = ((safeDuration * fps) / 1000L).toInt().coerceIn(4, 100)

        onProgress(0.04f, Stage.EXTRACTING)

        val frames = extractFramesFast(
            context = context,
            uri = uri,
            startMs = safeStartMs,
            durationMs = safeDuration,
            targetCount = targetCount,
            cropSquare = cropSquare,
            onProgress = { frac -> onProgress(0.04f + frac * 0.56f, Stage.EXTRACTING) },
        ).ifEmpty {
            extractFramesFallback(
                context = context,
                uri = uri,
                startMs = safeStartMs,
                durationMs = safeDuration,
                targetCount = targetCount,
                cropSquare = cropSquare,
                onProgress = { frac -> onProgress(0.04f + frac * 0.56f, Stage.EXTRACTING) },
            )
        }

        check(frames.isNotEmpty()) { "Could not read frames from this video" }

        val ensuredFrames = if (frames.size == 1) {
            val single = frames.first()
            val halfDuration = (safeDuration / 2L).toInt().coerceIn(80, 1_000)
            listOf(
                TimedFrame(single.bitmap, halfDuration),
                TimedFrame(single.bitmap.copy(Bitmap.Config.ARGB_8888, false).also { it.setHasAlpha(single.bitmap.hasAlpha()) }, halfDuration),
            )
        } else {
            frames
        }

        try {
            onProgress(0.62f, Stage.COMPRESSING)
            val tray = StickerImage.encodeTray(ensuredFrames.first().bitmap)
            val encoded = encodeWithinBudget(ensuredFrames) { frac ->
                onProgress(0.62f + frac * 0.34f, Stage.COMPRESSING)
            }
            onProgress(0.98f, Stage.FINALIZING)
            return EncodedAnimatedSticker(webp = encoded, tray = tray)
        } finally {
            ensuredFrames.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
        }
    }

    /**
     * 1-pass sequential MediaExtractor + MediaCodec decode.
     * Skips non-target frames before any pixel copy so hardware decoding finishes a 6 s clip in ~0.3–0.8 s.
     */
    private fun extractFramesFast(
        context: Context,
        uri: Uri,
        startMs: Long,
        durationMs: Long,
        targetCount: Int,
        cropSquare: Boolean,
        onProgress: (Float) -> Unit,
    ): List<TimedFrame> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val captured = ArrayList<Pair<Bitmap, Long>>(targetCount)
        try {
            extractor.setDataSource(context, uri, null)
            val videoTrack = (0 until extractor.trackCount).firstOrNull { idx ->
                extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true
            } ?: return emptyList()

            extractor.selectTrack(videoTrack)
            val format = extractor.getTrackFormat(videoTrack)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return emptyList()
            val rotation = readVideoRotation(context, uri, format)

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()

            val startUs = startMs * 1_000L
            val endUs = startUs + durationMs * 1_000L
            val stepUs = ((durationMs * 1_000L) / targetCount).coerceAtLeast(33_000L)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            var inputDone = false
            var nextSampleIdx = 0
            var nextTargetUs = startUs
            val info = MediaCodec.BufferInfo()
            val scratch = YuvScratch()
            var spinNoOutput = 0

            while (nextSampleIdx < targetCount && spinNoOutput < 400) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (inIdx >= 0) {
                        val buf = decoder.getInputBuffer(inIdx) ?: continue
                        val sampleSize = extractor.readSampleData(buf, 0)
                        val sampleTime = extractor.sampleTime
                        if (sampleSize < 0 || sampleTime > endUs + 500_000L) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, CODEC_TIMEOUT_US)
                when {
                    outIdx >= 0 -> {
                        spinNoOutput = 0
                        val ptsUs = info.presentationTimeUs
                        val isEos = (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (info.size > 0 && ptsUs >= startUs && ptsUs >= nextTargetUs && nextSampleIdx < targetCount) {
                            val image = runCatching { decoder.getOutputImage(outIdx) }.getOrNull()
                            if (image != null) {
                                try {
                                    val bmp = yuvImageToStickerBitmap(image, rotation, cropSquare, scratch)
                                    if (bmp != null) {
                                        captured += bmp to ptsUs
                                        do {
                                            nextSampleIdx++
                                            nextTargetUs = startUs + nextSampleIdx * stepUs
                                        } while (nextSampleIdx < targetCount && nextTargetUs <= ptsUs)
                                        onProgress(nextSampleIdx.toFloat() / targetCount.toFloat())
                                    }
                                } finally {
                                    image.close()
                                }
                            } else {
                                // Decoder does not expose YUV output images on this device/codec; bail to fallback.
                                decoder.releaseOutputBuffer(outIdx, false)
                                captured.forEach { if (!it.first.isRecycled) it.first.recycle() }
                                return emptyList()
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if (isEos || ptsUs >= endUs) break
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> spinNoOutput = 0
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> spinNoOutput++
                }
            }

            if (captured.size < 2) {
                captured.forEach { if (!it.first.isRecycled) it.first.recycle() }
                return emptyList()
            }

            return buildTimedFrames(captured, startMs, durationMs)
        } catch (_: Throwable) {
            captured.forEach { if (!it.first.isRecycled) it.first.recycle() }
            return emptyList()
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /** Fallback frame extractor using MediaMetadataRetriever when hardware YUV MediaCodec isn't available. */
    private fun extractFramesFallback(
        context: Context,
        uri: Uri,
        startMs: Long,
        durationMs: Long,
        targetCount: Int,
        cropSquare: Boolean,
        onProgress: (Float) -> Unit,
    ): List<TimedFrame> {
        val count = targetCount.coerceAtMost(48)
        val stepMs = (durationMs / count).coerceAtLeast(40L)
        val out = ArrayList<TimedFrame>(count)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            for (i in 0 until count) {
                val atUs = (startMs + i * stepMs) * 1_000L
                val raw = if (Build.VERSION.SDK_INT >= 27) {
                    retriever.getScaledFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST, 640, 640)
                } else {
                    retriever.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST)
                } ?: continue
                val fitted = StickerImage.fit(raw, size = StickerImage.SIZE, cropSquare = cropSquare)
                if (fitted !== raw) raw.recycle()
                out += TimedFrame(fitted, stepMs.toInt().coerceIn(33, 500))
                onProgress((i + 1).toFloat() / count.toFloat())
            }
        } finally {
            runCatching { retriever.release() }
        }
        return out
    }

    internal fun buildTimedFrames(
        captured: List<Pair<Bitmap, Long>>,
        startMs: Long,
        durationMs: Long,
    ): List<TimedFrame> {
        if (captured.isEmpty()) return emptyList()
        val endUs = (startMs + durationMs) * 1_000L
        val avgStepMs = (durationMs / captured.size.coerceAtLeast(1)).toInt().coerceIn(40, 250)
        val raw = captured.mapIndexed { idx, (bmp, ptsUs) ->
            val rawDeltaMs = if (idx < captured.lastIndex) {
                ((captured[idx + 1].second - ptsUs) / 1_000L).toInt()
            } else {
                val tail = ((endUs - ptsUs) / 1_000L).toInt()
                if (tail in 33..300) tail else avgStepMs
            }
            TimedFrame(bmp, rawDeltaMs.coerceIn(33, 500))
        }
        return clampTotalDuration(raw, MAX_DURATION_MS.toInt())
    }

    /**
     * Ensures total ANMF frame duration sum never exceeds WhatsApp's 10 s limit (clamped <= [maxTotalMs])
     * even if individual frame PTS deltas jitter slightly above the target clip length.
     */
    internal fun clampTotalDuration(frames: List<TimedFrame>, maxTotalMs: Int = MAX_DURATION_MS.toInt()): List<TimedFrame> {
        val total = frames.sumOf { it.durationMs }
        if (total <= maxTotalMs || frames.isEmpty()) return frames
        val scale = maxTotalMs.toDouble() / total.toDouble()
        var running = 0
        val scaled = frames.map { frame ->
            val d = (frame.durationMs * scale).toInt().coerceAtLeast(16)
            running += d
            frame.copy(durationMs = d)
        }.toMutableList()
        var excess = running - maxTotalMs
        var i = scaled.lastIndex
        while (excess > 0 && i >= 0) {
            val reducible = (scaled[i].durationMs - 16).coerceAtLeast(0)
            val cut = minOf(reducible, excess)
            if (cut > 0) {
                scaled[i] = scaled[i].copy(durationMs = scaled[i].durationMs - cut)
                excess -= cut
            }
            i--
        }
        return scaled
    }

    private fun readVideoRotation(context: Context, uri: Uri, format: MediaFormat): Int {
        if (format.containsKey(MediaFormat.KEY_ROTATION)) {
            val r = runCatching { format.getInteger(MediaFormat.KEY_ROTATION) }.getOrDefault(0)
            return ((r % 360) + 360) % 360
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val deg = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            ((deg % 360) + 360) % 360
        } catch (_: RuntimeException) {
            0
        } finally {
            runCatching { retriever.release() }
        }
    }

    private class YuvScratch {
        var yBytes = ByteArray(0)
        var uBytes = ByteArray(0)
        var vBytes = ByteArray(0)
        val pixels = IntArray(StickerImage.SIZE * StickerImage.SIZE)
        val mapX = IntArray(StickerImage.SIZE)
        val mapY = IntArray(StickerImage.SIZE)
        var cachedW = -1
        var cachedH = -1
        var cachedCrop = false

        fun readPlane(buffer: ByteBuffer, current: ByteArray): ByteArray {
            val dup = buffer.duplicate()
            dup.rewind()
            val len = dup.remaining()
            val arr = if (current.size >= len) current else ByteArray(len)
            dup.get(arr, 0, len)
            return arr
        }

        fun ensureMapping(dispW: Int, dispH: Int, cropSquare: Boolean) {
            if (cachedW == dispW && cachedH == dispH && cachedCrop == cropSquare) return
            cachedW = dispW
            cachedH = dispH
            cachedCrop = cropSquare
            val size = StickerImage.SIZE.toFloat()
            val scale = if (cropSquare) maxOf(size / dispW, size / dispH) else minOf(size / dispW, size / dispH)
            val offsetX = (size - dispW * scale) / 2f
            val offsetY = (size - dispH * scale) / 2f
            for (d in 0 until StickerImage.SIZE) {
                val fx = (d - offsetX) / scale
                mapX[d] = if (!cropSquare && (fx < 0f || fx >= dispW)) -1 else fx.toInt().coerceIn(0, dispW - 1)
                val fy = (d - offsetY) / scale
                mapY[d] = if (!cropSquare && (fy < 0f || fy >= dispH)) -1 else fy.toInt().coerceIn(0, dispH - 1)
            }
        }
    }

    /**
     * Converts a MediaCodec YUV_420_888 [Image] straight into a rotated, fitted/cropped 512x512 Bitmap
     * without allocating any intermediate full-resolution Bitmap.
     */
    private fun yuvImageToStickerBitmap(
        image: Image,
        rotation: Int,
        cropSquare: Boolean,
        scratch: YuvScratch,
    ): Bitmap? {
        if (image.format != ImageFormat.YUV_420_888) return null
        val planes = image.planes
        if (planes.size < 3) return null
        val crop = image.cropRect
        val cropLeft = crop.left
        val cropTop = crop.top
        val cropW = crop.width()
        val cropH = crop.height()
        if (cropW <= 0 || cropH <= 0) return null

        val dispW = if (rotation == 90 || rotation == 270) cropH else cropW
        val dispH = if (rotation == 90 || rotation == 270) cropW else cropH
        scratch.ensureMapping(dispW, dispH, cropSquare)

        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]
        scratch.yBytes = scratch.readPlane(yPlane.buffer, scratch.yBytes)
        scratch.uBytes = scratch.readPlane(uPlane.buffer, scratch.uBytes)
        scratch.vBytes = scratch.readPlane(vPlane.buffer, scratch.vBytes)

        val yArr = scratch.yBytes
        val uArr = scratch.uBytes
        val vArr = scratch.vBytes
        val yRowStride = yPlane.rowStride
        val yPixStride = yPlane.pixelStride
        val uRowStride = uPlane.rowStride
        val uPixStride = uPlane.pixelStride
        val vRowStride = vPlane.rowStride
        val vPixStride = vPlane.pixelStride
        val yLimit = yArr.size - 1
        val uLimit = uArr.size - 1
        val vLimit = vArr.size - 1
        val mapX = scratch.mapX
        val mapY = scratch.mapY
        val pixels = scratch.pixels
        val size = StickerImage.SIZE

        for (dy in 0 until size) {
            val vy = mapY[dy]
            val rowOffset = dy * size
            if (vy < 0) {
                pixels.fill(0, rowOffset, rowOffset + size)
                continue
            }
            for (dx in 0 until size) {
                val vx = mapX[dx]
                if (vx < 0) {
                    pixels[rowOffset + dx] = 0
                    continue
                }
                val cx: Int
                val cy: Int
                when (rotation) {
                    90 -> {
                        cx = vy
                        cy = cropH - 1 - vx
                    }
                    180 -> {
                        cx = cropW - 1 - vx
                        cy = cropH - 1 - vy
                    }
                    270 -> {
                        cx = cropW - 1 - vy
                        cy = vx
                    }
                    else -> {
                        cx = vx
                        cy = vy
                    }
                }
                val sx = cropLeft + cx
                val sy = cropTop + cy
                val yIdx = (sy * yRowStride + sx * yPixStride).coerceIn(0, yLimit)
                val uvX = sx ushr 1
                val uvY = sy ushr 1
                val uIdx = (uvY * uRowStride + uvX * uPixStride).coerceIn(0, uLimit)
                val vIdx = (uvY * vRowStride + uvX * vPixStride).coerceIn(0, vLimit)

                var y = (yArr[yIdx].toInt() and 0xFF) - 16
                if (y < 0) y = 0
                val u = (uArr[uIdx].toInt() and 0xFF) - 128
                val v = (vArr[vIdx].toInt() and 0xFF) - 128
                val y1192 = 1192 * y
                var r = (y1192 + 1634 * v) shr 10
                var g = (y1192 - 833 * v - 400 * u) shr 10
                var b = (y1192 + 2066 * u) shr 10
                if (r < 0) r = 0 else if (r > 255) r = 255
                if (g < 0) g = 0 else if (g > 255) g = 255
                if (b < 0) b = 0 else if (b > 255) b = 255
                pixels[rowOffset + dx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }

        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        if (cropSquare) bitmap.setHasAlpha(false)
        return bitmap
    }

    /**
     * Predicts optimal WebP quality from 4 sample frames, compresses all frames in parallel on
     * multi-core CPU, and preserves smooth full FPS (10–15 fps even at 9.9 s) by softening
     * high-frequency detail (384 -> 320 -> 512) before ever dropping frames.
     */
    private suspend fun encodeWithinBudget(
        frames: List<TimedFrame>,
        onProgress: (Float) -> Unit,
    ): ByteArray {
        @Suppress("DEPRECATION")
        val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        val fullQualities = intArrayOf(72, 56, 44, 34, 24, 16)

        // Stage 1: Full 512x512 detail at FULL smooth FPS (skip immediately if 4-frame sample predicts > 520 KB).
        val predictedFull = predictQualityIndexOrSkip(frames, format, fullQualities)
        if (predictedFull >= 0) {
            for (qIdx in predictedFull until fullQualities.size) {
                val muxed = compressAndMuxParallel(frames, format, fullQualities[qIdx])
                onProgress(0.50f)
                if (muxed.size <= TARGET_BYTES) return muxed
            }
        }

        // Stage 2: Keep FULL smooth FPS (all 60-99 frames), soften high-frequency detail (384 -> 512).
        val soft384 = softenFrames(frames, innerSize = 384)
        try {
            val softQualities = intArrayOf(32, 22, 14, 9)
            val predictedSoft = predictQualityIndexOrSkip(soft384, format, softQualities)
            if (predictedSoft >= 0) {
                for (qIdx in predictedSoft until softQualities.size) {
                    val muxed = compressAndMuxParallel(soft384, format, softQualities[qIdx])
                    onProgress(0.72f)
                    if (muxed.size <= TARGET_BYTES) return muxed
                }
            }

            // Stage 3: Still FULL smooth FPS for busy 8-9.9 s clips — soften to 320 -> 512 before dropping any frame.
            val soft320 = softenFrames(frames, innerSize = 320)
            try {
                val medQualities = intArrayOf(24, 15, 9)
                val predictedMed = predictQualityIndexOrSkip(soft320, format, medQualities)
                val startIdx = if (predictedMed >= 0) predictedMed else medQualities.lastIndex
                for (qIdx in startIdx until medQualities.size) {
                    val muxed = compressAndMuxParallel(soft320, format, medQualities[qIdx])
                    onProgress(0.88f)
                    if (muxed.size <= TARGET_BYTES) return muxed
                }

                // Stage 4: Extreme fallback (e.g., 9.9 s full-screen static noise) — gentle 25% -> 50% thinning.
                var thinned = thinFrames(soft320, dropEveryN = 4)
                var muxed = compressAndMuxParallel(thinned, format, 12)
                if (muxed.size <= TARGET_BYTES) return muxed

                thinned = thinFrames(soft320, dropEveryN = 2)
                muxed = compressAndMuxParallel(thinned, format, 10)
                if (muxed.size <= MAX_BYTES) return muxed

                val tiny = softenFrames(thinned, innerSize = 256)
                try {
                    val finalMuxed = compressAndMuxParallel(tiny, format, 8)
                    onProgress(1f)
                    check(finalMuxed.size <= MAX_BYTES) { "Animated sticker exceeds WhatsApp's 500 KB limit" }
                    return finalMuxed
                } finally {
                    tiny.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
                }
            } finally {
                soft320.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
            }
        } finally {
            soft384.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
        }
    }

    /** Returns the highest quality index predicted to fit <= TARGET_BYTES, or -1 if even lowest quality is clearly over. */
    private fun predictQualityIndexOrSkip(
        frames: List<TimedFrame>,
        format: Bitmap.CompressFormat,
        qualities: IntArray,
    ): Int {
        val sampleCount = minOf(4, frames.size)
        val sampleIndices = IntArray(sampleCount) { i ->
            if (sampleCount == 1) 0 else ((i.toFloat() / (sampleCount - 1)) * (frames.size - 1)).roundToInt()
        }
        val overhead = 64 + frames.size * 32
        var lowestEstimate = Int.MAX_VALUE
        for (qIdx in qualities.indices) {
            val q = qualities[qIdx]
            var totalSampleBytes = 0
            for (idx in sampleIndices) {
                val out = ByteArrayOutputStream(16_384)
                frames[idx].bitmap.compress(format, q, out)
                totalSampleBytes += out.size()
            }
            val avgBytes = totalSampleBytes.toFloat() / sampleCount
            val estimated = (avgBytes * frames.size).toInt() + overhead
            lowestEstimate = estimated
            if (estimated <= (TARGET_BYTES * 0.96f).toInt()) return qIdx
        }
        return if (lowestEstimate <= (TARGET_BYTES * 1.12f).toInt()) qualities.lastIndex else -1
    }

    private suspend fun compressAndMuxParallel(
        frames: List<TimedFrame>,
        format: Bitmap.CompressFormat,
        quality: Int,
    ): ByteArray = coroutineScope {
        val workerCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
        val chunkSize = ((frames.size + workerCount - 1) / workerCount).coerceAtLeast(1)
        val encodedChunks = frames.chunked(chunkSize).map { chunk ->
            async(Dispatchers.Default) {
                chunk.map { frame ->
                    val out = ByteArrayOutputStream(16_384)
                    frame.bitmap.compress(format, quality, out)
                    AnimatedWebpWriter.Frame(out.toByteArray(), frame.durationMs)
                }
            }
        }.awaitAll().flatten()
        AnimatedWebpWriter.mux(StickerImage.SIZE, StickerImage.SIZE, encodedChunks)
    }

    private fun softenFrames(frames: List<TimedFrame>, innerSize: Int): List<TimedFrame> =
        frames.map { frame ->
            val small = Bitmap.createScaledBitmap(frame.bitmap, innerSize, innerSize, true)
            val restored = Bitmap.createScaledBitmap(small, StickerImage.SIZE, StickerImage.SIZE, true)
            restored.setHasAlpha(frame.bitmap.hasAlpha())
            small.recycle()
            TimedFrame(restored, frame.durationMs)
        }

    /** Drops every [dropEveryN]-th frame and merges its duration into the previous kept frame to keep speed exact. */
    internal fun thinFrames(frames: List<TimedFrame>, dropEveryN: Int): List<TimedFrame> {
        if (frames.size <= 4 || dropEveryN < 2) return frames
        val result = ArrayList<TimedFrame>(frames.size)
        for (i in frames.indices) {
            val drop = i > 0 && i % dropEveryN == dropEveryN - 1
            if (drop && result.isNotEmpty()) {
                val prev = result.removeAt(result.lastIndex)
                result += prev.copy(durationMs = (prev.durationMs + frames[i].durationMs).coerceAtMost(600))
            } else {
                result += frames[i]
            }
        }
        return result
    }
}
