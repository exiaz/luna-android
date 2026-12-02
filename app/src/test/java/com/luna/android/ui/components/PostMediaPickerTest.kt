package com.luna.android.ui.components

import com.luna.android.extractor.ExtractedMedia
import com.luna.android.extractor.VideoVariant
import org.junit.Assert.assertEquals
import org.junit.Test

class PostMediaPickerTest {
    @Test
    fun selectedQualityChangesDownloadUrlAndKeepsBestByDefault() {
        val best = VideoVariant("https://cdn.example.com/hd.mp4", "hd.mp4", 1080, 1920)
        val lower = VideoVariant("https://cdn.example.com/sd.mp4", "sd.mp4", 360, 640)
        val video = ExtractedMedia(
            best.url, best.fileName, true, "https://cdn.example.com/poster.jpg",
            best.width, best.height, videoVariants = listOf(best, lower),
        )

        assertEquals(video, video.withSelectedVideo(null))
        assertEquals(video, video.withSelectedVideo("https://cdn.example.com/unknown.mp4"))
        assertEquals(
            video.copy(url = lower.url, fileName = lower.fileName, width = lower.width, height = lower.height),
            video.withSelectedVideo(lower.url),
        )
    }

    @Test
    fun keysFollowMediaAcrossReorderingAndInstagramVariantChanges() {
        val photo = ExtractedMedia("https://one.cdninstagram.com/v/photo.jpg?signature=1", "photo.jpg", false)
        val video = ExtractedMedia("https://one.cdninstagram.com/v/video.mp4", "video.mp4", true)
        val updatedPhoto = photo.copy(url = "https://two.cdninstagram.com/v/photo.jpg?signature=2", width = 1080)

        val originalKeys = postMediaKeys(listOf(photo, video))
        assertEquals(originalKeys.reversed(), postMediaKeys(listOf(video, updatedPhoto)))
        assertEquals(2, postMediaKeys(listOf(photo, photo)).distinct().size)
    }
}
