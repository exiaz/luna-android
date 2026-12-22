package com.luna.android.extractor

import com.luna.android.engine.DownloadSource
import com.luna.android.engine.EngineStatus
import com.luna.android.service.TrackedDownload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DuplicateCheckTest {
    private fun item(url: String, status: EngineStatus = EngineStatus.COMPLETED, source: DownloadSource? = null) =
        TrackedDownload("id", url, "old.mp4", "", "", 1L, 1L, 0L, 0, 1, status, source = source)

    @Test
    fun keyIgnoresTrackingAndSignaturesOnly() {
        val same = listOf(
            "https://www.instagram.com/reel/C7abcde/?igsh=1" to "https://instagram.com/p/C7abcde/",
            "https://youtu.be/dQw4w9WgXcQ?si=x" to "https://m.youtube.com/watch?app=1&v=dQw4w9WgXcQ",
            "https://x.com/a/status/123456/photo/1" to "https://twitter.com/a/status/123456?s=20",
            "https://a.cdninstagram.com/v/AQMsBUNbh.mp4?sig=1" to "https://b.fbcdn.net/o1/AQMsBUNbh.mp4?sig=2",
            "https://v16m.tiktokcdn.com/aa/66/video/tos/x/oABCDEFGH/?a=1" to "https://v19.tiktokcdn-us.com/bb/77/video/tos/x/oABCDEFGH/?a=2",
        )
        same.forEach { (a, b) -> assertEquals(duplicateKey(a), duplicateKey(b)) }

        assertNotEquals(duplicateKey("https://e.com/get?id=1"), duplicateKey("https://e.com/get?id=2"))
        assertNotEquals(duplicateKey("https://www.facebook.com/watch?v=1"), duplicateKey("https://www.facebook.com/watch?v=2"))
        assertNotEquals(duplicateKey("https://www.tiktok.com/@a/video/11111"), duplicateKey("https://www.tiktok.com/@a/video/22222"))
    }

    @Test
    fun carouselSlidesAreNotDuplicatesOfEachOther() {
        val post = "https://www.instagram.com/p/C7abcde/"
        val saved = listOf(item("https://a.cdninstagram.com/v/slideone1.jpg?s=1", source = DownloadSource(post)))
        assertNull(saved.findDuplicate("https://a.cdninstagram.com/v/slidetwo2.jpg?s=1"))
        assertNotNull(saved.findDuplicate("https://a.cdninstagram.com/v/slideone1.jpg?s=9"))
        assertNotNull(saved.findDuplicate("https://a.cdninstagram.com/v/otherquality.jpg", singlePostUrl = post))
    }

    @Test
    fun failedDownloadsCanBeStartedAgainWithoutAsking() {
        val url = "https://e.com/file.zip"
        assertNull(listOf(item(url, EngineStatus.FAILED)).findDuplicate(url))
        assertNotNull(listOf(item(url, EngineStatus.QUEUED)).findDuplicate(url))
    }
}
