package com.luna.android.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentPlannerTest {
    private val mib = 1024L * 1024

    @Test
    fun choosesSegmentCountAtSizeBoundaries() {
        assertEquals(1, SegmentPlanner.chooseSegmentCount(2 * mib - 1, true))
        assertEquals(4, SegmentPlanner.chooseSegmentCount(2 * mib, true))
        assertEquals(4, SegmentPlanner.chooseSegmentCount(50 * mib, true))
        assertEquals(8, SegmentPlanner.chooseSegmentCount(50 * mib + 1, true))
        assertEquals(16, SegmentPlanner.chooseSegmentCount(50 * mib + 1, true, 16))
    }

    @Test
    fun usesOneSegmentWithoutRangeSupportOrKnownSize() {
        assertEquals(1, SegmentPlanner.chooseSegmentCount(60 * mib, false))
        assertEquals(1, SegmentPlanner.chooseSegmentCount(-1, true))
        assertEquals(listOf(ByteRange(0, 0L, -1L)), SegmentPlanner.planSegments(-1, true))
    }

    @Test
    fun coversEveryByteExactlyOnceWhenSizeIsNotDivisible() {
        val size = 4 * mib + 3
        val ranges = SegmentPlanner.planSegments(size, true, 4)
        assertEquals(4, ranges.size)
        assertEquals(0L, ranges.first().start)
        assertEquals(size - 1, ranges.last().end)
        ranges.forEachIndexed { index, range ->
            assertEquals(index, range.index)
            assertTrue(range.end >= range.start)
            if (index > 0) assertEquals(ranges[index - 1].end + 1, range.start)
        }
    }
}
