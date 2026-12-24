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
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Video -> WhatsApp Animated WebP encoder:
 * - 1-pass hardware MediaCodec decode (direct YUV_420_888 -> 512x512 ARGB_8888) with a
 *   MediaMetadataRetriever fallback for exotic codecs.
 * - The frame step is a whole multiple of the source frame interval, so every frame shows for the
 *   same time (no 83/42 ms judder from 24 fps sources).
 * - Sub-frame (delta) encoding: each frame carries only the rectangle that changed and identical
 *   frames are merged, so 15 fps fits 500 KB even for 9.9 s clips.
 * - Busy scenes lose fine detail first; a lower fps is used only when even that cannot fit 500 KB.
 */
object StickerAnimated {
    const val MIN_DURATION_MS = 500L
    const val MAX_DURATION_MS = 9_900L
    const val MAX_BYTES = 500 * 1024
    private const val TARGET_BYTES = 488 * 1024
    private const val CODEC_TIMEOUT_US = 15_000L
    private const val MAX_FRAMES = 150

    /** Up to this rate, smooth motion is worth the softest pass. Faster tiers drop to it instead. */
    private const val SOFTEST_MIN_STEP_US = 60_000L

    /** Per-channel change (0..255) below which a pixel counts as unchanged; also bounds drift in static areas. */
    private const val DIFF_THRESHOLD = 8

    /** Extra pixels around a changed area, so softened (blurred) edges are also refreshed. */
    private const val DIRTY_PAD = 4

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

    /** A frame placed at ([x], [y]) on the canvas, covering only the area that changed. */
    internal data class DeltaFrame(
        val source: Bitmap,
        val x: Int,
        val y: Int,
        val w: Int,
        val h: Int,
        val durationMs: Int,
    )

    private class Pass(val softSize: Int, val qualities: IntArray)

    /** FPS candidates, best first. The next one is used only if the previous one cannot fit even when softened. */
    internal fun fpsTiersFor(durationMs: Long): List<Int> =
        if (durationMs <= 3_500L) listOf(20, 15, 10) else listOf(15, 10, 7, 6)

    /** Nominal fps shown in the UI. */
    fun targetFpsFor(durationMs: Long): Int = fpsTiersFor(durationMs).first()

    /**
     * Frame step (µs) for each fps tier. A step is a whole multiple of the source frame interval, so every kept
     * frame lasts the same time. Steps are distinct and keep the frame count <= [MAX_FRAMES].
     */
    internal fun frameStepsUs(durationMs: Long, sourceFps: Float?): List<Long> {
        val durationUs = durationMs * 1_000L
        val intervalUs = sourceFps?.takeIf { it in 5f..240f }?.let { (1_000_000f / it).roundToLong() }
        return fpsTiersFor(durationMs).map { fps ->
            val desiredUs = 1_000_000L / fps
            var step = if (intervalUs == null) {
                desiredUs
            } else {
                intervalUs * (desiredUs.toDouble() / intervalUs).roundToLong().coerceAtLeast(1L)
            }
            val grow = intervalUs ?: (desiredUs / 10)
            while (durationUs / step > MAX_FRAMES) step += grow
            step
        }.distinct()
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
        transform: StickerTransform = StickerTransform.IDENTITY,
        onProgress: (Float, Stage) -> Unit = { _, _ -> },
    ): EncodedAnimatedSticker {
        val safeDuration = clampDurationMs(clipDurationMs)
        val safeStartMs = startMs.coerceAtLeast(0L)
        val steps = frameStepsUs(safeDuration, probeSourceFps(context, uri))
        var shown = 0f
        // A retry at a lower fps decodes again; never let the progress bar move back.
        val report: (Float, Stage) -> Unit = { p, stage ->
            shown = maxOf(shown, p)
            onProgress(shown, stage)
        }
        report(0.04f, Stage.EXTRACTING)

        var tray: ByteArray? = null
        for ((tier, stepUs) in steps.withIndex()) {
            val frames = extractFrames(context, uri, safeStartMs, safeDuration, stepUs, cropSquare, transform) { frac ->
                report(0.04f + frac * 0.56f, Stage.EXTRACTING)
            }
            try {
                report(0.62f, Stage.COMPRESSING)
                val trayBytes = tray ?: StickerImage.encodeTray(frames.first().bitmap).also { tray = it }
                val webp = encodeWithinBudget(frames, strict = tier < steps.lastIndex, softest = stepUs >= SOFTEST_MIN_STEP_US) { frac ->
                    report(0.62f + frac * 0.34f, Stage.COMPRESSING)
                }
                if (webp != null) {
                    report(0.98f, Stage.FINALIZING)
                    return EncodedAnimatedSticker(webp = webp, tray = trayBytes)
                }
            } finally {
                frames.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
            }
        }
        error("Animated sticker exceeds WhatsApp's 500 KB limit")
    }

    private fun extractFrames(
        context: Context,
        uri: Uri,
        startMs: Long,
        durationMs: Long,
        stepUs: Long,
        cropSquare: Boolean,
        transform: StickerTransform,
        onProgress: (Float) -> Unit,
    ): List<TimedFrame> {
        val targetCount = ((durationMs * 1_000L) / stepUs).toInt().coerceIn(4, MAX_FRAMES)
        val frames = extractFramesFast(context, uri, startMs, durationMs, stepUs, targetCount, cropSquare, transform, onProgress)
            .ifEmpty { extractFramesFallback(context, uri, startMs, durationMs, targetCount, cropSquare, transform, onProgress) }
        check(frames.isNotEmpty()) { "Could not read frames from this video" }
        if (frames.size > 1) return frames
        val single = frames.first()
        val halfDuration = (durationMs / 2L).toInt().coerceIn(80, 1_000)
        return listOf(
            TimedFrame(single.bitmap, halfDuration),
            TimedFrame(single.bitmap.copy(Bitmap.Config.ARGB_8888, false).also { it.setHasAlpha(single.bitmap.hasAlpha()) }, halfDuration),
        )
    }

    /** Nominal source frame rate from the container, or null when it is not declared. */
    private fun probeSourceFps(context: Context, uri: Uri): Float? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            (0 until extractor.trackCount).asSequence()
                .map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                ?.takeIf { it.containsKey(MediaFormat.KEY_FRAME_RATE) }
                ?.let { f ->
                    runCatching { f.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat() }
                        .recoverCatching { f.getFloat(MediaFormat.KEY_FRAME_RATE) }
                        .getOrNull()
                }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { extractor.release() }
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
        stepUs: Long,
        targetCount: Int,
        cropSquare: Boolean,
        transform: StickerTransform,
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
            // Frame targets are anchored on the first kept frame; the tolerance absorbs pts jitter (VFR phone video).
            val toleranceUs = minOf(stepUs / 4, 8_000L)
            var anchorUs = -1L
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
                        if (info.size > 0 && ptsUs >= startUs - toleranceUs && ptsUs >= nextTargetUs - toleranceUs && nextSampleIdx < targetCount) {
                            val image = runCatching { decoder.getOutputImage(outIdx) }.getOrNull()
                            if (image != null) {
                                try {
                                    val bmp = yuvImageToStickerBitmap(image, rotation, cropSquare, transform, scratch)
                                    if (bmp != null) {
                                        captured += bmp to ptsUs
                                        if (anchorUs < 0) anchorUs = ptsUs
                                        do {
                                            nextSampleIdx++
                                            nextTargetUs = anchorUs + nextSampleIdx * stepUs
                                        } while (nextSampleIdx < targetCount && nextTargetUs - toleranceUs <= ptsUs)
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
        transform: StickerTransform,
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
                val fitted = StickerImage.fit(raw, size = StickerImage.SIZE, cropSquare = cropSquare, transform = transform)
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
        val durations = frameDurationsMs(captured.map { it.second })
        val raw = captured.mapIndexed { idx, (bmp, _) -> TimedFrame(bmp, durations[idx]) }
        return clampTotalDuration(raw, MAX_DURATION_MS.toInt())
    }

    /**
     * Real-time frame durations from presentation times. Durations come from rounded cumulative milliseconds,
     * so 66.67 ms steps become 67/66/67 and the clip neither speeds up nor slows down. The last frame gets
     * the typical step, so the loop point does not hitch.
     */
    internal fun frameDurationsMs(ptsUs: List<Long>): IntArray {
        if (ptsUs.size < 2) return IntArray(ptsUs.size) { 100 }
        val ms = ptsUs.map { ((it + 500L) / 1_000L).toInt() }
        val out = IntArray(ms.size)
        for (i in 0 until ms.lastIndex) out[i] = (ms[i + 1] - ms[i]).coerceIn(33, 1_000)
        val sorted = out.copyOf(ms.lastIndex).sorted()
        out[ms.lastIndex] = sorted[sorted.size / 2]
        return out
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
        var cachedTransform: StickerTransform? = null
        var hasTransparentPixels = true

        fun readPlane(buffer: ByteBuffer, current: ByteArray): ByteArray {
            val dup = buffer.duplicate()
            dup.rewind()
            val len = dup.remaining()
            val arr = if (current.size >= len) current else ByteArray(len)
            dup.get(arr, 0, len)
            return arr
        }

        fun ensureMapping(dispW: Int, dispH: Int, cropSquare: Boolean, transform: StickerTransform) {
            if (cachedW == dispW && cachedH == dispH && cachedCrop == cropSquare && cachedTransform == transform) return
            cachedW = dispW
            cachedH = dispH
            cachedCrop = cropSquare
            cachedTransform = transform
            val size = StickerImage.SIZE.toFloat()
            val rect = transform.destRect(dispW, dispH, size, cropSquare)
            val scaleX = rect.width / dispW
            val scaleY = rect.height / dispH
            var anyTransparent = false
            for (d in 0 until StickerImage.SIZE) {
                val fx = (d + 0.5f - rect.left) / scaleX
                val mx = if (fx < 0f || fx >= dispW) -1 else fx.toInt().coerceIn(0, dispW - 1)
                mapX[d] = mx
                if (mx < 0) anyTransparent = true
                val fy = (d + 0.5f - rect.top) / scaleY
                val my = if (fy < 0f || fy >= dispH) -1 else fy.toInt().coerceIn(0, dispH - 1)
                mapY[d] = my
                if (my < 0) anyTransparent = true
            }
            hasTransparentPixels = anyTransparent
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
        transform: StickerTransform,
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
        scratch.ensureMapping(dispW, dispH, cropSquare, transform)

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
        if (!scratch.hasTransparentPixels) bitmap.setHasAlpha(false)
        return bitmap
    }

    /**
     * Encodes delta frames at the highest quality that fits [TARGET_BYTES]. Smooth motion wins over detail: the
     * picture is softened step by step at full fps. With [strict] it returns null instead of dropping frames,
     * so the caller retries at the next lower even fps; otherwise frames are thinned as a last resort.
     */
    private suspend fun encodeWithinBudget(
        frames: List<TimedFrame>,
        strict: Boolean,
        softest: Boolean,
        onProgress: (Float) -> Unit,
    ): ByteArray? {
        @Suppress("DEPRECATION")
        val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
        val passes = listOfNotNull(
            Pass(0, intArrayOf(85, 76, 66, 56, 46, 38, 30)),
            Pass(384, intArrayOf(36, 28, 20, 14)),
            Pass(320, intArrayOf(24, 16, 10)),
            Pass(256, intArrayOf(12, 8, 4)).takeIf { softest },
        )
        // When even the softest pass is clearly over, skip the others and let the caller lower the fps.
        if (strict && predictQualityIndex(planDeltas(frames, passes.last().softSize), format, passes.last(), mustTry = false) < 0) return null
        for ((i, pass) in passes.withIndex()) {
            // Deltas are planned on the pixels that get encoded: blur hides sensor noise, so rectangles shrink.
            val deltas = planDeltas(frames, pass.softSize)
            val start = predictQualityIndex(deltas, format, pass, mustTry = !strict && i == passes.lastIndex)
            if (start >= 0) {
                for (qIdx in start until pass.qualities.size) {
                    val muxed = compressAndMuxParallel(deltas, format, pass.qualities[qIdx], pass.softSize)
                    if (muxed.size <= TARGET_BYTES) return muxed
                }
            }
            onProgress((i + 1f) / (passes.size + 1f))
        }
        if (strict) return null

        // Extreme fallback (e.g. 9.9 s of full-screen noise): drop every 2nd frame, then 256 px detail.
        // Halving keeps the cadence even (dropping every 4th would alternate 1x/2x frame times).
        val half = thinFrames(frames, dropEveryN = 2)
        var muxed = compressAndMuxParallel(planDeltas(half, 320), format, 12, 320)
        if (muxed.size <= MAX_BYTES) return muxed
        muxed = compressAndMuxParallel(planDeltas(half, 256), format, 8, 256)
        onProgress(1f)
        check(muxed.size <= MAX_BYTES) { "Animated sticker exceeds WhatsApp's 500 KB limit" }
        return muxed
    }

    /**
     * Turns full frames into delta frames: each frame keeps only the rectangle that differs from what the canvas
     * already shows, and frames with no visible change are merged into the previous one.
     */
    private fun planDeltas(frames: List<TimedFrame>, softSize: Int): List<DeltaFrame> {
        val size = StickerImage.SIZE
        val shown = IntArray(size * size)
        val cur = IntArray(size * size)
        fun readPixels(bitmap: Bitmap, into: IntArray) {
            val src = if (softSize > 0) soften(bitmap, softSize) else bitmap
            src.getPixels(into, 0, size, 0, 0, size, size)
            if (src !== bitmap) src.recycle()
        }
        readPixels(frames[0].bitmap, shown)
        val out = ArrayList<DeltaFrame>(frames.size)
        out += DeltaFrame(frames[0].bitmap, 0, 0, size, size, frames[0].durationMs)
        for (i in 1 until frames.size) {
            val frame = frames[i]
            readPixels(frame.bitmap, cur)
            val r = dirtyRect(shown, cur, size, DIFF_THRESHOLD, DIRTY_PAD)
            if (r == null) {
                val prev = out.removeAt(out.lastIndex)
                out += prev.copy(durationMs = prev.durationMs + frame.durationMs)
                continue
            }
            for (row in r[1] until r[1] + r[3]) {
                System.arraycopy(cur, row * size + r[0], shown, row * size + r[0], r[2])
            }
            out += DeltaFrame(frame.bitmap, r[0], r[1], r[2], r[3], frame.durationMs)
        }
        if (out.size > 1) return out
        // Fully static clip: the muxer needs two frames.
        val only = out[0]
        val first = (only.durationMs / 2).coerceAtLeast(8)
        return listOf(only.copy(durationMs = first), only.copy(durationMs = (only.durationMs - first).coerceAtLeast(8)))
    }

    /**
     * Bounding box `[x, y, w, h]` of pixels whose ARGB channels differ by more than [threshold], grown by [pad]
     * and aligned to even x/y (ANMF offsets are stored halved). Returns null when nothing changed.
     */
    internal fun dirtyRect(shown: IntArray, cur: IntArray, size: Int, threshold: Int, pad: Int = 0): IntArray? {
        var minX = size
        var maxX = -1
        var minY = -1
        var maxY = -1
        for (y in 0 until size) {
            val row = y * size
            for (x in 0 until size) {
                val a = shown[row + x]
                val b = cur[row + x]
                if (a == b) continue
                if (abs((a ushr 24) - (b ushr 24)) > threshold ||
                    abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)) > threshold ||
                    abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)) > threshold ||
                    abs((a and 0xFF) - (b and 0xFF)) > threshold
                ) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (minY < 0) minY = y
                    maxY = y
                }
            }
        }
        if (maxX < 0) return null
        val x0 = (minX - pad).coerceAtLeast(0) and 1.inv()
        val y0 = (minY - pad).coerceAtLeast(0) and 1.inv()
        val x1 = ((maxX + pad + 2) and 1.inv()).coerceAtMost(size)
        val y1 = ((maxY + pad + 2) and 1.inv()).coerceAtMost(size)
        return intArrayOf(x0, y0, x1 - x0, y1 - y0)
    }

    /** Returns the highest quality index predicted to fit, or -1 when even the lowest is clearly over (unless [mustTry]). */
    private fun predictQualityIndex(
        deltas: List<DeltaFrame>,
        format: Bitmap.CompressFormat,
        pass: Pass,
        mustTry: Boolean,
    ): Int {
        val n = minOf(6, deltas.size)
        val samples = IntArray(n) { i -> if (n == 1) 0 else (i * (deltas.size - 1)) / (n - 1) }
        val sampleArea = samples.sumOf { deltas[it].w.toLong() * deltas[it].h }
        val totalArea = deltas.sumOf { it.w.toLong() * it.h }
        val overhead = 64L + deltas.size * 48L
        var estimate = Long.MAX_VALUE
        for ((qIdx, q) in pass.qualities.withIndex()) {
            val sampleBytes = samples.sumOf { compressFrame(deltas[it], format, q, pass.softSize).size.toLong() }
            estimate = sampleBytes * totalArea / sampleArea + overhead
            if (estimate <= TARGET_BYTES * 96L / 100L) return qIdx
        }
        return if (mustTry || estimate <= TARGET_BYTES * 112L / 100L) pass.qualities.lastIndex else -1
    }

    private suspend fun compressAndMuxParallel(
        deltas: List<DeltaFrame>,
        format: Bitmap.CompressFormat,
        quality: Int,
        softSize: Int,
    ): ByteArray = coroutineScope {
        // One task per frame: delta frames differ a lot in cost, so fixed chunks would leave cores idle.
        val encoded = deltas.map { f ->
            async(Dispatchers.Default) {
                AnimatedWebpWriter.Frame(compressFrame(f, format, quality, softSize), f.durationMs, f.x, f.y, f.w, f.h)
            }
        }.awaitAll()
        AnimatedWebpWriter.mux(StickerImage.SIZE, StickerImage.SIZE, encoded)
    }

    /** Compresses one delta frame; softening is done on the fly so no extra copy of all frames is kept. */
    private fun compressFrame(frame: DeltaFrame, format: Bitmap.CompressFormat, quality: Int, softSize: Int): ByteArray {
        val src = if (softSize > 0) soften(frame.source, softSize) else frame.source
        val full = frame.w == StickerImage.SIZE && frame.h == StickerImage.SIZE
        val part = if (full) src else Bitmap.createBitmap(src, frame.x, frame.y, frame.w, frame.h)
        try {
            if (part !== src) part.setHasAlpha(src.hasAlpha())
            val out = ByteArrayOutputStream(if (full) 16_384 else 4_096)
            part.compress(format, quality, out)
            return out.toByteArray()
        } finally {
            if (part !== src) part.recycle()
            if (src !== frame.source) src.recycle()
        }
    }

    private fun soften(bitmap: Bitmap, innerSize: Int): Bitmap {
        val small = Bitmap.createScaledBitmap(bitmap, innerSize, innerSize, true)
        val restored = Bitmap.createScaledBitmap(small, StickerImage.SIZE, StickerImage.SIZE, true)
        restored.setHasAlpha(bitmap.hasAlpha())
        small.recycle()
        return restored
    }

    /** Drops every [dropEveryN]-th frame and merges its duration into the previous kept frame to keep speed exact. */
    internal fun thinFrames(frames: List<TimedFrame>, dropEveryN: Int): List<TimedFrame> {
        if (frames.size <= 4 || dropEveryN < 2) return frames
        val result = ArrayList<TimedFrame>(frames.size)
        for (i in frames.indices) {
            val drop = i > 0 && i % dropEveryN == dropEveryN - 1
            if (drop && result.isNotEmpty()) {
                val prev = result.removeAt(result.lastIndex)
                result += prev.copy(durationMs = prev.durationMs + frames[i].durationMs)
            } else {
                result += frames[i]
            }
        }
        return result
    }
}
