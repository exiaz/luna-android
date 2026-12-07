package com.luna.android.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerRoutingTest {
    @Test
    fun socialPostsPreferPickerBeforeYtDlpWhenSupported() {
        listOf(
            "https://www.instagram.com/p/C123456/",
            "https://www.instagram.com/reel/C123456/",
            "https://x.com/user/status/123456",
            "https://www.tiktok.com/@user/video/123456",
            "https://www.threads.net/@user/post/C123456",
            "https://www.pinterest.com/pin/123456/",
            "https://www.facebook.com/watch/?v=123456",
        ).forEach { url ->
            assertTrue(url, shouldTrySocialPickerFirst(url, supportsSocialCapture = true))
            assertFalse(url, shouldTrySocialPickerFirst(url, supportsSocialCapture = false))
        }
    }

    @Test
    fun youtubeAndDirectLinksSkipSocialPickerFirst() {
        listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://youtu.be/dQw4w9WgXcQ",
            "https://example.com/video.mp4",
            "https://cdn.example.com/photo.jpg",
        ).forEach { url ->
            assertFalse(url, shouldTrySocialPickerFirst(url, supportsSocialCapture = true))
        }
    }
}
