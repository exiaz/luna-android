package com.luna.android.engine

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenBucketRateLimiterTest {

    @Test
    fun unlimitedReturnsImmediately() = runBlocking {
        val limiter = TokenBucketRateLimiter(0L)
        assertEquals(0L, limiter.getLimitBytesPerSec())
        val start = System.nanoTime()
        limiter.acquire(512 * 1024)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L
        assertTrue(elapsedMs < 100L)
    }

    @Test
    fun throttlesWhenBytesExceedBucketRate() = runBlocking {
        val limiter = TokenBucketRateLimiter(100_000L)
        limiter.setLimitBytesPerSec(100_000L)
        // First 100 KB consumes initial bucket
        limiter.acquire(100_000)
        // Next 30 KB should delay ~300 ms
        val start = System.nanoTime()
        limiter.acquire(30_000)
        val elapsedMs = (System.nanoTime() - start) / 1_000_000L
        assertTrue("Expected >= 200ms throttle, got ${elapsedMs}ms", elapsedMs >= 200L)
    }
}
