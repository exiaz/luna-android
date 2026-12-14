package com.luna.android.sticker

import java.io.OutputStream

/**
 * Minimal Ogg muxer for one mono Opus stream (RFC 7845). One packet per page; the granule position
 * is the running sample count derived from each packet's TOC, so it has no gaps (a WhatsApp rule).
 */
class OggOpusWriter(private val out: OutputStream, preSkip: Int, inputRate: Int = 48_000) {
    private val serial = 0x4C554E41 // "LUNA"
    private var sequence = 0
    private var granule = 0L
    private var pending: ByteArray? = null

    init {
        val head = ByteArray(19)
        "OpusHead".toByteArray(Charsets.US_ASCII).copyInto(head)
        head[8] = 1 // version
        head[9] = 1 // mono
        putLe(head, 10, preSkip.toLong(), 2)
        putLe(head, 12, inputRate.toLong(), 4)
        // output gain 0, channel mapping family 0
        writePage(head, granule = 0, flags = BOS)
        val vendor = "Luna".toByteArray(Charsets.US_ASCII)
        val tags = ByteArray(8 + 4 + vendor.size + 4)
        "OpusTags".toByteArray(Charsets.US_ASCII).copyInto(tags)
        putLe(tags, 8, vendor.size.toLong(), 4)
        vendor.copyInto(tags, 12)
        writePage(tags, granule = 0, flags = 0)
    }

    /** Buffers one packet so the last one can carry the end-of-stream flag. */
    fun writePacket(packet: ByteArray) {
        require(packet.isNotEmpty() && packet.size < 255 * 255) { "Bad Opus packet size ${packet.size}" }
        pending?.let { flushPacket(it, last = false) }
        pending = packet
    }

    fun finish() {
        pending?.let { flushPacket(it, last = true) }
        pending = null
        out.flush()
    }

    private fun flushPacket(packet: ByteArray, last: Boolean) {
        granule += opusPacketSamples(packet)
        writePage(packet, granule, if (last) EOS else 0)
    }

    private fun writePage(packet: ByteArray, granule: Long, flags: Int) {
        val lacing = ByteArray(packet.size / 255 + 1) { i -> if (i < packet.size / 255) 255.toByte() else (packet.size % 255).toByte() }
        val page = ByteArray(27 + lacing.size + packet.size)
        "OggS".toByteArray(Charsets.US_ASCII).copyInto(page)
        page[4] = 0
        page[5] = flags.toByte()
        putLe(page, 6, granule, 8)
        putLe(page, 14, serial.toLong(), 4)
        putLe(page, 18, (sequence++).toLong(), 4)
        page[26] = lacing.size.toByte()
        lacing.copyInto(page, 27)
        packet.copyInto(page, 27 + lacing.size)
        putLe(page, 22, oggCrc(page).toLong() and 0xFFFFFFFFL, 4)
        out.write(page)
    }

    companion object {
        private const val BOS = 0x02
        private const val EOS = 0x04

        private val CRC_TABLE = IntArray(256) { i ->
            var r = i shl 24
            repeat(8) { r = if (r and 0x80000000.toInt() != 0) (r shl 1) xor 0x04C11DB7 else r shl 1 }
            r
        }

        fun oggCrc(data: ByteArray): Int {
            var crc = 0
            for (b in data) crc = (crc shl 8) xor CRC_TABLE[((crc ushr 24) xor (b.toInt() and 0xFF)) and 0xFF]
            return crc
        }

        /** Samples at 48 kHz in one Opus packet, from its TOC byte (RFC 6716 section 3.1). */
        fun opusPacketSamples(packet: ByteArray): Int {
            val toc = packet[0].toInt() and 0xFF
            val config = toc shr 3
            val frameSamples = when {
                config < 12 -> intArrayOf(480, 960, 1920, 2880)[config % 4]
                config < 16 -> intArrayOf(480, 960)[config % 2]
                else -> intArrayOf(120, 240, 480, 960)[config % 4]
            }
            val frames = when (toc and 3) {
                0 -> 1
                1, 2 -> 2
                else -> if (packet.size > 1) packet[1].toInt() and 0x3F else 0
            }
            return frameSamples * frames
        }

        private fun putLe(buf: ByteArray, at: Int, value: Long, bytes: Int) {
            for (i in 0 until bytes) buf[at + i] = (value ushr (8 * i)).toByte()
        }
    }
}
