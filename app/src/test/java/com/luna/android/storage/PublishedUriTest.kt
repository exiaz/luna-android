package com.luna.android.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PublishedUriTest {
    @Test
    fun sharedContentUriAcceptsOnlyContentUris() {
        val contentUri = "content://media/external/video/media/42"
        assertEquals(contentUri, sharedContentUriOrNull(contentUri))
        assertNull(sharedContentUriOrNull("file:///storage/video.mp4"))
        assertNull(sharedContentUriOrNull(null))
        assertNull(sharedContentUriOrNull(" "))
    }
}
