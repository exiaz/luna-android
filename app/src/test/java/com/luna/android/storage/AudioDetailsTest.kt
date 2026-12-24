package com.luna.android.storage

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioDetailsTest {
    private fun flacHeader(sampleRate: Int, bits: Int): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).apply {
            writeBytes("fLaC")
            writeInt(34) // STREAMINFO, not the last block
            write(ByteArray(10)) // block and frame sizes
            writeLong(
                (sampleRate.toLong() shl 44) or (1L shl 41) or ((bits - 1L) shl 36) or 0xF_0000_0001L,
            )
            write(ByteArray(16)) // MD5
        }
        return bytes.toByteArray()
    }

    private fun read(bytes: ByteArray) = readFlacStreamInfo(ByteArrayInputStream(bytes))

    @Test
    fun readsFlacStreamInfo() {
        assertEquals(AudioDetails("audio/flac", 44_100, 16), read(flacHeader(44_100, 16)))
        assertEquals(AudioDetails("audio/flac", 96_000, 24), read(flacHeader(96_000, 24)))
    }

    @Test
    fun rejectsTruncatedAndNonFlacInput() {
        assertNull(read(flacHeader(96_000, 24).copyOf(30)))
        assertNull(read(ByteArray(0)))
        assertNull(read("ID3".toByteArray() + ByteArray(64)))
    }

    @Test
    fun losslessLabelsShowDepthAndRateOnly() {
        fun label(mime: String, rate: Int?, bits: Int?) =
            audioQualityLabel(AudioDetails(mime, rate, bits, bitRate = 2_900_000))
        assertEquals("FLAC · 24-bit/96 kHz", label("audio/flac", 96_000, 24))
        assertEquals("FLAC · 16-bit/44.1 kHz", label("audio/flac", 44_100, 16))
        assertEquals("FLAC · 96 kHz", label("audio/flac", 96_000, null))
        assertEquals("ALAC · 88.2 kHz", label("audio/alac", 88_200, null))
        assertEquals("PCM · 48 kHz", label("audio/raw", 48_000, null))
        assertEquals("WAV · 192 kHz", label("audio/x-wav", 192_000, null))
        assertEquals("FLAC", label("audio/flac", null, null))
    }

    @Test
    fun lossyLabelsShowRoundedBitRateOnly() {
        fun label(mime: String?, bitRate: Int?) =
            audioQualityLabel(AudioDetails(mime, sampleRate = 48_000, bitsPerSample = 16, bitRate = bitRate))
        assertEquals("MP3 · 320 kbps", label("audio/mpeg", 320_000))
        assertEquals("AAC · 256 kbps", label("audio/mp4a-latm", 255_600))
        assertEquals("Opus", label("audio/opus", null))
        assertEquals("Vorbis", label("audio/vorbis", 0))
        assertEquals("", label("audio/x-unknown", 128_000))
        assertEquals("", label(null, 128_000))
    }
}
