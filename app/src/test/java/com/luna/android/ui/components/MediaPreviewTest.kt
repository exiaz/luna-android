package com.luna.android.ui.components

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaPreviewTest {
    @Test
    fun zoomedPhotoStaysOnScreen() {
        assertEquals(Offset(500f, -1000f), clampPan(Offset(900f, -5000f), 2f, 1000, 2000))
        assertEquals(Offset(10f, 20f), clampPan(Offset(10f, 20f), 2f, 1000, 2000))
    }

    @Test
    fun unzoomedPhotoCannotMove() {
        assertEquals(Offset(0f, 0f), clampPan(Offset(30f, 40f), 1f, 1000, 2000))
    }
}
