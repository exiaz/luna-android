package com.luna.android.ui.components

import com.luna.android.storage.PhotoDownloadFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SnifferModelsTest {
    private val base = "https://scontent.cdninstagram.com/v/t51.2885-15/12345_n.jpg"

    @Test
    fun verifiedDomPhotoBeatsSmallApiCandidate() {
        val api = DetectedMediaItem(url = "$base?a=1", width = 320, height = 320, fromApi = true)
        val dom = DetectedMediaItem(url = "$base?a=2", width = 1080, height = 1350)
        assertTrue(mediaQualityScore(dom) > mediaQualityScore(api))
    }

    @Test
    fun unknownSizeNeverBeatsVerifiedSize() {
        val unknown = DetectedMediaItem(url = "$base?a=1", fromApi = true)
        val verified = DetectedMediaItem(url = "$base?a=2", width = 640, height = 640)
        assertTrue(mediaQualityScore(verified) > mediaQualityScore(unknown))
    }

    @Test
    fun apiOnlyBreaksTies() {
        val api = DetectedMediaItem(url = "$base?a=1", width = 1080, height = 1350, fromApi = true)
        val dom = DetectedMediaItem(url = "$base?a=2", width = 1080, height = 1350)
        assertTrue(mediaQualityScore(api) > mediaQualityScore(dom))
    }

    @Test
    fun mergeKeepsWinnerUrlWithItsOwnDimensions() {
        val small = DetectedMediaItem(url = "$base?a=1", width = 320, height = 320, fromApi = true)
        val large = DetectedMediaItem(url = "$base?a=2", width = 1080, height = 1350)
        val merged = mergeDetectedMedia(small, large, null)
        assertEquals("$base?a=2", merged.url)
        assertEquals(1080, merged.width)
        assertEquals(1350, merged.height)

        val unknown = DetectedMediaItem(url = "$base?a=3")
        val mergedUnknown = mergeDetectedMedia(large, unknown, null)
        assertEquals("$base?a=2", mergedUnknown.url)
        assertEquals(1080, mergedUnknown.width)
    }

    @Test
    fun filenameFollowsUrlFormatBeforePreference() {
        val webp = DetectedMediaItem(url = "https://cdn.example.com/p/photo.webp?x=1")
        assertTrue(webp.suggestedFileName(PhotoDownloadFormat.PNG).endsWith(".webp"))
        val unknown = DetectedMediaItem(url = "https://cdn.example.com/p/photo")
        assertTrue(unknown.suggestedFileName(PhotoDownloadFormat.PNG).endsWith(".png"))
    }
}
