package com.luna.android.sticker

import java.io.ByteArrayOutputStream

/**
 * Pure-Kotlin RFC 9649 Animated WebP muxer.
 * Takes single-frame WebP files (produced by Android's Bitmap.compress) and packs their
 * ALPH / VP8 / VP8L bitstream chunks into an animated WebP (VP8X + ANIM + ANMF frames).
 */
object AnimatedWebpWriter {
    data class Frame(
        val webpBytes: ByteArray,
        val durationMs: Int,
    )

    internal data class ExtractedFrame(
        val chunkBytes: ByteArray,
        val hasAlpha: Boolean,
    )

    /** Returns true if [webp] is already an animated WebP (VP8X with animation bit 0x02 set). */
    fun isAnimatedWebp(webp: ByteArray): Boolean {
        if (webp.size < 21) return false
        if (asciiAt(webp, 0) != "RIFF" || asciiAt(webp, 8) != "WEBP") return false
        return asciiAt(webp, 12) == "VP8X" && (webp[20].toInt() and 0x02) != 0
    }

    /**
     * Wraps a single static WebP image into a valid 2-frame RFC 9649 animated WebP so static
     * photos can live inside the same WhatsApp animated sticker pack alongside moving videos.
     */
    fun wrapStaticFrame(
        singleFrameWebp: ByteArray,
        width: Int = StickerImage.SIZE,
        height: Int = StickerImage.SIZE,
        frameDurationMs: Int = 500,
    ): ByteArray {
        if (isAnimatedWebp(singleFrameWebp)) return singleFrameWebp
        require(width in 1..16_777_215 && height in 1..16_777_215) { "Invalid canvas dimensions: ${width}x$height" }
        require(frameDurationMs >= 8) { "Frame duration must be at least 8 ms" }
        val extracted = extractFrameChunks(singleFrameWebp)
        return muxExtracted(width, height, listOf(extracted to frameDurationMs, extracted to frameDurationMs))
    }

    /**
     * Muxes [frames] into an animated WebP of [width]x[height] pixels with infinite looping.
     * Each frame is rendered at (0, 0) covering the full canvas with dispose-to-background
     * and no alpha blending over the previous frame.
     */
    fun mux(width: Int, height: Int, frames: List<Frame>): ByteArray {
        require(width in 1..16_777_215 && height in 1..16_777_215) { "Invalid canvas dimensions: ${width}x$height" }
        require(frames.size >= 2) { "Animated WebP requires at least 2 frames" }

        val extracted = frames.map { frame ->
            require(frame.durationMs >= 8) { "Frame duration must be at least 8 ms" }
            extractFrameChunks(frame.webpBytes) to frame.durationMs
        }
        return muxExtracted(width, height, extracted)
    }

    private fun muxExtracted(
        width: Int,
        height: Int,
        extracted: List<Pair<ExtractedFrame, Int>>,
    ): ByteArray {
        val anyAlpha = extracted.any { it.first.hasAlpha }

        val estimatedSize = 64 + extracted.sumOf { 24 + it.first.chunkBytes.size }
        val body = ByteArrayOutputStream(estimatedSize)

        // 1. VP8X chunk (10-byte payload)
        val vp8xFlags = 0x02 or (if (anyAlpha) 0x10 else 0x00)
        body.writeAscii("VP8X")
        body.writeLe32(10)
        body.write(vp8xFlags)
        body.write(0)
        body.write(0)
        body.write(0)
        body.writeLe24(width - 1)
        body.writeLe24(height - 1)

        // 2. ANIM chunk (6-byte payload: transparent background BGRA=0, loopCount=0 infinite)
        body.writeAscii("ANIM")
        body.writeLe32(6)
        body.writeLe32(0)
        body.writeLe16(0)

        // 3. ANMF chunks
        for ((frameData, durationMs) in extracted) {
            val payloadSize = 16 + frameData.chunkBytes.size
            body.writeAscii("ANMF")
            body.writeLe32(payloadSize)
            body.writeLe24(0) // frame X / 2
            body.writeLe24(0) // frame Y / 2
            body.writeLe24(width - 1)
            body.writeLe24(height - 1)
            body.writeLe24(durationMs)
            // Flags: bit 0 = dispose to background (1), bit 1 = do not blend (1) => 0x03.
            body.write(0x03)
            body.write(frameData.chunkBytes)
            if (payloadSize and 1 != 0) body.write(0)
        }

        val bodyBytes = body.toByteArray()
        val riff = ByteArrayOutputStream(12 + bodyBytes.size)
        riff.writeAscii("RIFF")
        riff.writeLe32(4 + bodyBytes.size)
        riff.writeAscii("WEBP")
        riff.write(bodyBytes)
        return riff.toByteArray()
    }

    /** Extracts ALPH, VP8 , and VP8L chunks from a valid single-frame RIFF/WEBP byte array. */
    internal fun extractFrameChunks(webp: ByteArray): ExtractedFrame {
        require(webp.size >= 20) { "WebP frame is too short" }
        require(asciiAt(webp, 0) == "RIFF" && asciiAt(webp, 8) == "WEBP") { "Not a valid RIFF/WEBP frame" }

        val out = ByteArrayOutputStream()
        var hasAlpha = false
        var pos = 12
        while (pos + 8 <= webp.size) {
            val tag = asciiAt(webp, pos)
            val size = readLe32(webp, pos + 4)
            if (size < 0 || pos + 8 + size > webp.size) break
            val paddedSize = size + (size and 1)
            when (tag) {
                "ALPH" -> {
                    hasAlpha = true
                    out.write(webp, pos, 8 + size)
                    if (size and 1 != 0) out.write(0)
                }
                "VP8 " -> {
                    out.write(webp, pos, 8 + size)
                    if (size and 1 != 0) out.write(0)
                }
                "VP8L" -> {
                    hasAlpha = true
                    out.write(webp, pos, 8 + size)
                    if (size and 1 != 0) out.write(0)
                }
            }
            pos += 8 + paddedSize
        }
        val bytes = out.toByteArray()
        require(bytes.isNotEmpty()) { "No VP8/VP8L bitstream found in WebP frame" }
        return ExtractedFrame(bytes, hasAlpha)
    }

    private fun asciiAt(buf: ByteArray, offset: Int): String =
        String(buf, offset, 4, Charsets.US_ASCII)

    private fun readLe32(buf: ByteArray, offset: Int): Int =
        (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)

    private fun ByteArrayOutputStream.writeAscii(text: String) {
        write(text.toByteArray(Charsets.US_ASCII))
    }

    private fun ByteArrayOutputStream.writeLe16(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeLe24(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
        write((v ushr 16) and 0xFF)
    }

    private fun ByteArrayOutputStream.writeLe32(v: Int) {
        write(v and 0xFF)
        write((v ushr 8) and 0xFF)
        write((v ushr 16) and 0xFF)
        write((v ushr 24) and 0xFF)
    }
}
