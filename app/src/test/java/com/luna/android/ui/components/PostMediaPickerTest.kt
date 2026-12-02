package com.luna.android.ui.components

import com.luna.android.extractor.ExtractedMedia
import org.junit.Assert.assertEquals
import org.junit.Test

class PostMediaPickerTest {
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
