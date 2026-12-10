package com.luna.android.ui.components

import com.luna.android.extractor.ExtractedMedia
import com.luna.android.extractor.VideoVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    fun queueSkipsPendingVariantsAndDuplicatesInCarouselOrder() {
        val pending = ExtractedMedia("https://cdn.example.com/pending.jpg", "pending.jpg", false)
        val best = VideoVariant("https://cdn.example.com/hd.mp4", "hd.mp4", 1080, 1920)
        val lower = VideoVariant("https://cdn.example.com/sd.mp4", "sd.mp4", 360, 640)
        val video = ExtractedMedia(best.url, best.fileName, true, videoVariants = listOf(best, lower))
        val photo = ExtractedMedia("https://cdn.example.com/last.jpg", "last.jpg", false)
        val pendingUrls = setOf(pending.url, lower.url)

        assertEquals(listOf(video, photo), listOf(pending, video, photo, video).queueablePostMedia(pendingUrls))
        assertEquals(listOf(photo), listOf(video.withSelectedVideo(lower.url), photo).queueablePostMedia(pendingUrls))
    }

    @Test
    fun rotatedInstagramSignaturesKeepOnlyDistinctRenditions() {
        val old = ExtractedMedia(
            "https://one.cdninstagram.com/v/post/clip.mp4?efg=hd&_nc_gid=old-edge&oh=old&oe=1", "clip.mp4", true,
        )
        val renewed = old.copy(url = "https://two.cdninstagram.com/v/post/clip.mp4?oe=2&_nc_gid=new-edge&efg=hd&oh=new")
        val smaller = renewed.copy(url = renewed.url.replace("efg=hd", "efg=sd"))
        val differentAsset = renewed.copy(url = renewed.url.replace("/post/", "/another-post/"))
        val unrelated = renewed.copy(url = renewed.url.replace("cdninstagram.com", "cdninstagram.com.example.org"))
        val pendingKeys = setOf(postMediaQueueKey(old.url))
        val selection = listOf(renewed, smaller, differentAsset, unrelated)

        assertEquals(listOf(smaller, differentAsset, unrelated), selection.queueablePostMedia(pendingKeys))
        assertEquals(listOf(old, smaller), listOf(old, renewed, smaller).queueablePostMedia(emptySet()))
        assertEquals(unrelated.url, postMediaQueueKey(unrelated.url))
        val photo = "https://one.cdninstagram.com/v/post/photo.jpg?stp=p1080x1080&oe=1"
        val renewedPhoto = photo.replace("one.cdninstagram.com", "two.cdninstagram.com").replace("oe=1", "oe=2")
        assertEquals(postMediaQueueKey(photo), postMediaQueueKey(renewedPhoto))
        assertNotEquals(postMediaQueueKey(photo), postMediaQueueKey(renewedPhoto.replace("1080", "720")))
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
