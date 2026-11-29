package com.luna.android.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationThrottlerTest {

    @Test
    fun throttlesWithinOneSecondWhenStateIsUnchanged() {
        var now = 10_000L
        val throttler = NotificationThrottler(minIntervalMs = 1000L, nowMs = { now })

        assertTrue(throttler.shouldEmit(activeCount = 1, statusKey = "DOWNLOADING:40"))
        now += 400L
        assertFalse(throttler.shouldEmit(activeCount = 1, statusKey = "DOWNLOADING:40"))
        now += 600L
        assertTrue(throttler.shouldEmit(activeCount = 1, statusKey = "DOWNLOADING:40"))
    }

    @Test
    fun emitsImmediatelyOnForceOrStateChangeAndAfterReset() {
        var now = 10_000L
        val throttler = NotificationThrottler(minIntervalMs = 1000L, nowMs = { now })

        assertTrue(throttler.shouldEmit(activeCount = 1, statusKey = "DOWNLOADING:10"))
        now += 100L
        assertTrue(throttler.shouldEmit(activeCount = 2, statusKey = "DOWNLOADING:10"))
        now += 100L
        assertTrue(throttler.shouldEmit(activeCount = 2, statusKey = "PAUSED:10"))
        now += 100L
        assertTrue(throttler.shouldEmit(activeCount = 2, statusKey = "PAUSED:10", force = true))

        throttler.reset()
        now += 10L
        assertTrue(throttler.shouldEmit(activeCount = 2, statusKey = "PAUSED:10"))
    }
}
