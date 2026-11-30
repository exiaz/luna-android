package com.luna.android.appearance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class LogoGeometryTest {
    @Test
    fun cropSideUsesShortSideDividedByZoom() {
        assertEquals(1000, LogoGeometry.cropSide(4000, 1000, 1f))
        assertEquals(500, LogoGeometry.cropSide(4000, 1000, 2f))
        assertEquals(1, LogoGeometry.cropSide(1, 1, 3f))
    }

    @Test
    fun cropSideRejectsBadZoom() {
        assertThrows(IllegalArgumentException::class.java) { LogoGeometry.cropSide(10, 10, 0.5f) }
        assertThrows(IllegalArgumentException::class.java) { LogoGeometry.cropSide(10, 10, Float.NaN) }
    }

    @Test
    fun adaptiveInnerSideIsSafeZoneOfCanvas() {
        assertEquals(264, LogoGeometry.adaptiveInnerSide())
        assertEquals(66, LogoGeometry.adaptiveInnerSide(108))
    }
}
