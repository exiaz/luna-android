package com.luna.android.sticker

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

class StickerTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun packDataRoundTripsAndOnlyServesListedFiles() {
        val data = StickerPackData(7, listOf(StickerEntry("s_1.webp", "😀", "s_1.opus"), StickerEntry("s_2.webp", "🔥", null)))
        assertEquals(data, StickerPackData.decode(data.encode()))
        assertTrue(data.servesFile("s_1.opus"))
        assertTrue(data.servesFile(StickerPackStore.TRAY_FILE))
        assertFalse(data.servesFile("../pack.txt"))
        assertFalse(data.servesFile("pack.txt"))
        assertEquals(StickerPackData.EMPTY, StickerPackData.decode("garbage"))
    }

    @Test
    fun storeAddsBumpsVersionAndClears() {
        val store = StickerPackStore(tmp.newFolder("pack"))
        val sound = tmp.newFile("in.opus").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val first = store.add(byteArrayOf(9), byteArrayOf(8), "😀", sound)
        val second = store.add(byteArrayOf(7), byteArrayOf(6), "😂", null)
        assertEquals(2, second.stickers.size)
        assertTrue(second.version > first.version)
        val entry = first.stickers.single()
        assertArrayEquals(byteArrayOf(1, 2, 3), store.file(requireNotNull(entry.sound)).readBytes())
        // Tray follows the first sticker only.
        assertArrayEquals(byteArrayOf(8), store.file(StickerPackStore.TRAY_FILE).readBytes())
        assertEquals(second, store.read())

        val cleared = store.clear()
        assertTrue(cleared.stickers.isEmpty())
        assertTrue(cleared.version > second.version)
        assertFalse(store.file(entry.image).exists())
    }

    @Test
    fun oggCrcMatchesReference() {
        // CRC-32 with polynomial 0x04C11DB7, init 0, no reflection, no final xor.
        assertEquals(0x89A1897F.toInt(), OggOpusWriter.oggCrc("123456789".toByteArray()))
    }

    @Test
    fun opusTocGivesSamplesPerPacket() {
        assertEquals(960, OggOpusWriter.opusPacketSamples(byteArrayOf((31 shl 3).toByte()))) // CELT 20 ms
        assertEquals(1920, OggOpusWriter.opusPacketSamples(byteArrayOf(((31 shl 3) or 1).toByte(), 0))) // 2 frames
        assertEquals(2880, OggOpusWriter.opusPacketSamples(byteArrayOf((3 shl 3).toByte()))) // SILK 60 ms
        assertEquals(2880, OggOpusWriter.opusPacketSamples(byteArrayOf(((31 shl 3) or 3).toByte(), 3))) // 3 x 20 ms
    }

    @Test
    fun writerProducesValidPagesWithGaplessGranulesAndEos() {
        val out = ByteArrayOutputStream()
        val writer = OggOpusWriter(out, preSkip = 312)
        repeat(3) { writer.writePacket(ByteArray(300) { (31 shl 3).toByte() }) }
        writer.finish()
        val bytes = out.toByteArray()

        val pages = mutableListOf<ByteArray>()
        var at = 0
        while (at < bytes.size) {
            assertEquals("OggS", String(bytes, at, 4, Charsets.US_ASCII))
            val segments = bytes[at + 26].toInt() and 0xFF
            val body = (0 until segments).sumOf { bytes[at + 27 + it].toInt() and 0xFF }
            pages += bytes.copyOfRange(at, at + 27 + segments + body)
            at += 27 + segments + body
        }
        assertEquals(5, pages.size) // head, tags, 3 audio
        assertEquals("OpusHead", String(pages[0], 28, 8, Charsets.US_ASCII))
        assertEquals(0x02, pages[0][5].toInt())
        assertEquals(0x04, pages.last()[5].toInt())
        assertEquals(listOf(960L, 1920L, 2880L), pages.drop(2).map { granule(it) })
        pages.forEach { page ->
            val stored = readLe(page, 22, 4).toInt()
            val zeroed = page.copyOf().also { for (i in 22..25) it[i] = 0 }
            assertEquals(stored, OggOpusWriter.oggCrc(zeroed))
        }
    }

    @Test
    fun soundHelpers() {
        assertEquals(480, StickerSound.resample(ShortArray(441), 44_100, 48_000).size)
        val pcm = shortArrayOf(1000, -2000)
        StickerSound.normalize(pcm)
        assertEquals(listOf(4000.toShort(), (-8000).toShort()), pcm.toList()) // capped at 4x
        val csd = "AOPUSHDR".toByteArray() + ByteArray(8) + "OpusHead".toByteArray() + byteArrayOf(1, 1, 0x38, 0x01) + ByteArray(7)
        assertEquals(312, StickerSound.findPreSkip(csd))
    }

    private fun granule(page: ByteArray) = readLe(page, 6, 8)

    private fun readLe(buf: ByteArray, at: Int, n: Int): Long =
        (0 until n).fold(0L) { acc, i -> acc or ((buf[at + i].toLong() and 0xFF) shl (8 * i)) }
}
