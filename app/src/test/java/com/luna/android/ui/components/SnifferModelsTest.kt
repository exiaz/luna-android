package com.luna.android.ui.components

import com.luna.android.storage.PhotoDownloadFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun unknownSizeOriginalBeatsResizedButNotLowResThumbnail() {
        val unknown = DetectedMediaItem(url = "$base?a=1", fromApi = true)
        val verified = DetectedMediaItem(url = "$base?a=2", width = 640, height = 640)
        assertTrue(mediaQualityScore(unknown) > mediaQualityScore(verified))
        val lowRes = DetectedMediaItem(url = "https://cdn.example.com/x_s150x150.jpg")
        assertTrue(mediaQualityScore(verified) > mediaQualityScore(lowRes))
    }

    @Test
    fun widthOnlySrcsetPhotoStillBeatsSmallVerifiedCandidate() {
        val srcset = DetectedMediaItem(url = "$base?a=1", width = 1080)
        val thumb = DetectedMediaItem(url = "$base?a=2", width = 320, height = 320, fromApi = true)
        assertTrue(mediaQualityScore(srcset) > mediaQualityScore(thumb))
    }

    @Test
    fun uncroppedUnknownSizeBeatsCroppedThumbnail() {
        val cropped = DetectedMediaItem(url = "$base?stp=c0.180.1080.1080a_dst-jpg", width = 640, height = 640)
        val unknown = DetectedMediaItem(url = "$base?a=2")
        assertTrue(mediaQualityScore(unknown) > mediaQualityScore(cropped))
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
        // The size-less URL is the un-resized original, so it wins the merge.
        assertEquals("$base?a=3", mergedUnknown.url)
    }

    @Test
    fun mediaDetailsShowDurationAndResolutionWhenKnown() {
        assertEquals("0:32 · 1080×1920", mediaDetailsLabel(32_100L, 1080, 1920))
        assertEquals("1:01:05", mediaDetailsLabel(3_665_000L, 0, 0))
        assertEquals("640×480", mediaDetailsLabel(0L, 640, 480))
        assertEquals("", mediaDetailsLabel(0L, -1, -1))
    }

    @Test
    fun filenameFollowsUrlFormatBeforePreference() {
        val webp = DetectedMediaItem(url = "https://cdn.example.com/p/photo.webp?x=1")
        assertTrue(webp.suggestedFileName(PhotoDownloadFormat.PNG).endsWith(".webp"))
        val unknown = DetectedMediaItem(url = "https://cdn.example.com/p/photo")
        assertTrue(unknown.suggestedFileName(PhotoDownloadFormat.PNG).endsWith(".png"))
    }

    @Test
    fun googleSignInHostOnlyMatchesAccountsPage() {
        assertTrue(isGoogleSignInHost("https://accounts.google.com/v3/signin/identifier?x=1"))
        assertTrue(isGoogleSignInHost("https://Accounts.Google.com/"))
        assertFalse(isGoogleSignInHost("https://www.google.com/search?q=accounts.google.com"))
        assertFalse(isGoogleSignInHost("https://accounts.google.com.evil.example/"))
        assertFalse(isGoogleSignInHost(null))
        assertFalse(isGoogleSignInHost("not a url"))
    }
}
