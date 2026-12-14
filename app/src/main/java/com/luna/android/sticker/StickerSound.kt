package com.luna.android.sticker

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** Cuts a clip of a media file into a WhatsApp sticker sound: mono 48 kHz Opus in Ogg, at most 10 s. */
object StickerSound {
    const val MAX_MS = 10_000L
    private const val RATE = 48_000
    private const val BITRATE = 32_000
    private const val MAX_BYTES = 1_000_000L
    private const val TIMEOUT_US = 10_000L

    /** The platform Opus encoder ships from Android 10. */
    val isSupported: Boolean get() = Build.VERSION.SDK_INT >= 29

    fun encode(context: Context, uri: Uri, startMs: Long, durationMs: Long, out: File) {
        check(isSupported) { "Sticker sounds need Android 10 or newer" }
        val pcm = decodeMono(context, uri, startMs, durationMs.coerceIn(1, MAX_MS))
        check(pcm.isNotEmpty()) { "No audio in this part of the file" }
        normalize(pcm)
        FileOutputStream(out).use { encodeOpus(pcm, it) }
        check(out.length() in 1..MAX_BYTES) { "Sticker sound is too large" }
    }

    private fun decodeMono(context: Context, uri: Uri, startMs: Long, durationMs: Long): ShortArray {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("This file has no audio")
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
            decoder = codec
            codec.configure(format, null, null, 0)
            codec.start()
            val startUs = startMs * 1000
            val endUs = startUs + durationMs * 1000
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var floatPcm = false
            var mono = ShortArray((durationMs * rate / 1000).toInt() + rate)
            var count = 0
            var inputDone = false
            val info = MediaCodec.BufferInfo()
            while (true) {
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (index >= 0) {
                        val size = extractor.readSampleData(requireNotNull(codec.getInputBuffer(index)), 0)
                        if (size < 0 || extractor.sampleTime > endUs) {
                            codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val outFormat = codec.outputFormat
                    rate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    floatPcm = outFormat.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                        outFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    continue
                }
                if (index < 0) continue
                val buffer = requireNotNull(codec.getOutputBuffer(index)).order(ByteOrder.nativeOrder())
                buffer.position(info.offset).limit(info.offset + info.size)
                val bytesPerFrame = channels * if (floatPcm) 4 else 2
                val frames = info.size / bytesPerFrame
                for (f in 0 until frames) {
                    val timeUs = info.presentationTimeUs + f * 1_000_000L / rate
                    var sum = 0f
                    repeat(channels) { sum += if (floatPcm) buffer.getFloat() * 32767f else buffer.getShort().toFloat() }
                    if (timeUs < startUs || timeUs >= endUs) continue
                    if (count == mono.size) mono = mono.copyOf(mono.size * 2)
                    mono[count++] = (sum / channels).toInt().coerceIn(-32768, 32767).toShort()
                }
                codec.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0 || info.presentationTimeUs >= endUs) break
            }
            return resample(mono.copyOf(count), rate, RATE)
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            extractor.release()
        }
    }

    internal fun resample(input: ShortArray, from: Int, to: Int): ShortArray {
        if (from == to || input.isEmpty()) return input
        val outSize = (input.size.toLong() * to / from).toInt()
        return ShortArray(outSize) { i ->
            val pos = i.toDouble() * from / to
            val a = pos.toInt().coerceAtMost(input.size - 1)
            val b = (a + 1).coerceAtMost(input.size - 1)
            val t = pos - a
            (input[a] * (1 - t) + input[b] * t).toInt().toShort()
        }
    }

    /** Peak-normalizes quiet clips so stickers play at a similar loudness (gain capped at 4x). */
    internal fun normalize(pcm: ShortArray) {
        val peak = pcm.maxOfOrNull { abs(it.toInt()) } ?: return
        if (peak == 0) return
        val gain = minOf(4f, 29_000f / peak)
        if (gain <= 1f) return
        for (i in pcm.indices) pcm[i] = (pcm[i] * gain).toInt().coerceIn(-32768, 32767).toShort()
    }

    private fun encodeOpus(pcm: ShortArray, out: FileOutputStream) {
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, RATE, 1).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, BITRATE)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            var preSkip = 312
            var writer: OggOpusWriter? = null
            var fed = 0
            var inputDone = false
            val info = MediaCodec.BufferInfo()
            while (true) {
                if (!inputDone) {
                    val index = codec.dequeueInputBuffer(TIMEOUT_US)
                    if (index >= 0) {
                        val buffer = requireNotNull(codec.getInputBuffer(index)).order(ByteOrder.LITTLE_ENDIAN)
                        val samples = minOf(buffer.remaining() / 2, pcm.size - fed)
                        val ptsUs = fed * 1_000_000L / RATE
                        if (samples <= 0) {
                            codec.queueInputBuffer(index, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            buffer.asShortBuffer().put(pcm, fed, samples)
                            codec.queueInputBuffer(index, 0, samples * 2, ptsUs, 0)
                            fed += samples
                        }
                    }
                }
                val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    codec.outputFormat.getByteBuffer("csd-0")?.let { csd -> findPreSkip(csd.bytes())?.let { preSkip = it } }
                    continue
                }
                if (index < 0) continue
                val bytes = requireNotNull(codec.getOutputBuffer(index)).apply {
                    position(info.offset)
                    limit(info.offset + info.size)
                }.bytes()
                codec.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                    findPreSkip(bytes)?.let { preSkip = it }
                } else if (bytes.isNotEmpty()) {
                    val w = writer ?: OggOpusWriter(out, preSkip).also { writer = it }
                    w.writePacket(bytes)
                }
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
            checkNotNull(writer) { "The Opus encoder produced no audio" }.finish()
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
    }

    private fun ByteBuffer.bytes(): ByteArray = ByteArray(remaining()).also { get(it) }

    /** Reads the pre-skip from an OpusHead found anywhere in the encoder's codec-config data. */
    internal fun findPreSkip(csd: ByteArray): Int? {
        val magic = "OpusHead".toByteArray(Charsets.US_ASCII)
        for (i in 0..csd.size - 19) {
            if ((magic.indices).all { csd[i + it] == magic[it] }) {
                return (csd[i + 10].toInt() and 0xFF) or ((csd[i + 11].toInt() and 0xFF) shl 8)
            }
        }
        return null
    }
}
