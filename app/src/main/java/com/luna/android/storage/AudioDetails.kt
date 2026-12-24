package com.luna.android.storage

import java.io.DataInputStream
import java.io.InputStream
import java.math.BigDecimal

/** Audio quality as read from the file itself; null means the file did not say. */
internal data class AudioDetails(
    val mime: String?,
    val sampleRate: Int? = null,
    val bitsPerSample: Int? = null,
    val bitRate: Int? = null,
)

/** STREAMINFO of a file that starts with the FLAC marker; null for anything else. */
internal fun readFlacStreamInfo(stream: InputStream): AudioDetails? = runCatching {
    val input = DataInputStream(stream)
    // "fLaC", then a STREAMINFO block header: last-block flag, type 0, length 34.
    if (input.readInt() != 0x664C6143 || (input.readInt() and Int.MAX_VALUE) != 34) return null
    input.readFully(ByteArray(10))
    // 20 bits sample rate, 3 bits channels-1, 5 bits bits-per-sample-1, 36 bits total samples.
    val fields = input.readLong()
    input.readFully(ByteArray(16))
    AudioDetails(
        mime = "audio/flac",
        sampleRate = (fields ushr 44).toInt().takeIf { it > 0 },
        bitsPerSample = (((fields ushr 36) and 31L).toInt() + 1).takeIf { it >= 4 },
    )
}.getOrNull()

/** "FLAC · 24-bit/96 kHz" or "MP3 · 320 kbps"; empty when nothing is known. */
internal fun audioQualityLabel(details: AudioDetails): String {
    val codec = when (details.mime) {
        "audio/flac" -> "FLAC"
        "audio/alac" -> "ALAC"
        "audio/wav", "audio/x-wav" -> "WAV"
        "audio/raw" -> "PCM"
        "audio/mpeg" -> "MP3"
        "audio/mp4a-latm" -> "AAC"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        else -> null
    }
    val quality = when (codec) {
        "FLAC", "ALAC", "WAV", "PCM" -> {
            val bits = details.bitsPerSample?.takeIf { it > 0 }?.let { "$it-bit" }
            val rate = details.sampleRate?.takeIf { it > 0 }
                ?.let { "${BigDecimal.valueOf(it.toLong(), 3).stripTrailingZeros().toPlainString()} kHz" }
            listOfNotNull(bits, rate).joinToString("/")
        }
        // An unknown codec may be lossless or lossy, so it gets no quality figure.
        null -> ""
        else -> details.bitRate?.let { (it + 500L) / 1000L }?.takeIf { it > 0 }?.let { "$it kbps" }.orEmpty()
    }
    return listOfNotNull(codec, quality.ifEmpty { null }).joinToString(" · ")
}
