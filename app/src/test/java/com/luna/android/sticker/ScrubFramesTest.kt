package com.luna.android.sticker

import com.luna.android.ui.screens.TrimDragMode
import com.luna.android.ui.screens.trimDragModeAt
import com.luna.android.ui.screens.trimPrecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrubFramesTest {
    @Test
    fun `sparse keyframes are not shown far from the finger until decoding ends`() {
        val t = ScrubTimeline<String>(durationMs = 54_000L)
        for (s in 0L..50L step 5L) t.put(s * 1_000L, "k$s")
        assertEquals("k5", t.nearest(5_100L))
        assertNull(t.nearest(7_500L))
        assertTrue(t.hasGaps())
        t.complete = true
        assertEquals("k5", t.nearest(7_000L))
        assertEquals("k50", t.nearest(99_000L))
    }

    @Test
    fun `keyframes alone are enough for a long video`() {
        val t = ScrubTimeline<String>(durationMs = 600_000L)
        for (s in 0L until 600L step 5L) t.put(s * 1_000L, "k$s")
        assertFalse(t.hasGaps())
        assertTrue(t.nearest(302_400L) != null)
    }

    @Test
    fun `very short and empty timelines stay in bounds`() {
        val t = ScrubTimeline<String>(durationMs = 10L)
        assertEquals(1, t.slots)
        assertNull(t.nearest(0L))
        t.put(500L, "only")
        assertEquals("only", t.nearest(0L))
        assertNull(ScrubTimeline<String>(0L).nearest(5L))
    }

    @Test
    fun `handles work on a narrow clip and leave its middle for moving`() {
        val slop = 18f
        // 23 wide: a 4 s clip in a 54 s video.
        assertEquals(TrimDragMode.RESIZE_LEFT, trimDragModeAt(98f, 100f, 123f, slop))
        assertEquals(TrimDragMode.RESIZE_RIGHT, trimDragModeAt(130f, 100f, 123f, slop))
        assertEquals(TrimDragMode.MOVE, trimDragModeAt(111f, 100f, 123f, slop))
        assertEquals(TrimDragMode.MOVE, trimDragModeAt(200f, 100f, 123f, slop))
        // Wide clip: the full slop applies inside too.
        assertEquals(TrimDragMode.RESIZE_LEFT, trimDragModeAt(117f, 100f, 300f, slop))
        assertEquals(TrimDragMode.MOVE, trimDragModeAt(125f, 100f, 300f, slop))
    }

    @Test
    fun `drag slows down as the finger leaves the strip`() {
        assertEquals(1f, trimPrecision(y = 20f, height = 56f, stepPx = 48f))
        assertEquals(1f, trimPrecision(y = -40f, height = 56f, stepPx = 48f))
        assertEquals(0.25f, trimPrecision(y = 110f, height = 56f, stepPx = 48f))
        assertEquals(0.1f, trimPrecision(y = -150f, height = 56f, stepPx = 48f))
    }
}
