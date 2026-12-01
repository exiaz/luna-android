package com.luna.android.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageFormatSniffTest {
    @Test
    fun detectsJpeg() {
        assertEquals(ImageFormat.JPEG, sniffImageFormat(byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte())))
    }

    @Test
    fun detectsPng() {
        assertEquals(ImageFormat.PNG, sniffImageFormat(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47)))
    }

    @Test
    fun detectsWebp() {
        assertEquals(ImageFormat.WEBP, sniffImageFormat("RIFF\u0000\u0000\u0000\u0000WEBP".toByteArray()))
        assertNull(sniffImageFormat("RIFF\u0000\u0000\u0000\u0000WAVE".toByteArray()))
    }

    @Test
    fun detectsBothGifVersions() {
        assertEquals(ImageFormat.GIF, sniffImageFormat("GIF87a".toByteArray()))
        assertEquals(ImageFormat.GIF, sniffImageFormat("GIF89a".toByteArray()))
    }

    @Test
    fun detectsHeicWithoutMistakingMp4ForAnImage() {
        assertEquals(ImageFormat.HEIC, sniffImageFormat("\u0000\u0000\u0000\u0010ftypheic".toByteArray()))
        assertNull(sniffImageFormat("\u0000\u0000\u0000\u0010ftypmp42".toByteArray()))
    }

    @Test
    fun rejectsUnknownFormat() {
        assertNull(sniffImageFormat("unknown file data".toByteArray()))
    }

    @Test
    fun rejectsTruncatedHeaders() {
        assertNull(sniffImageFormat(byteArrayOf()))
        assertNull(sniffImageFormat(byteArrayOf(0xff.toByte(), 0xd8.toByte())))
        assertNull(sniffImageFormat("RIFF\u0000\u0000\u0000\u0000WEB".toByteArray()))
        assertNull(sniffImageFormat("\u0000\u0000\u0000\u0010ftyphei".toByteArray()))
    }
}
