package com.luna.android.engine

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.delay

class TokenBucketRateLimiter(
    initialBytesPerSec: Long = 0L,
    private val nowNs: () -> Long = { System.nanoTime() },
) {
    private val limitBytesPerSec = AtomicLong(initialBytesPerSec.coerceAtLeast(0L))
    private val lock = Any()
    private var availableTokens: Double = 0.0
    private var lastRefillNs: Long = nowNs()

    fun setLimitBytesPerSec(bytesPerSec: Long) {
        val clamped = bytesPerSec.coerceAtLeast(0L)
        synchronized(lock) {
            limitBytesPerSec.set(clamped)
            availableTokens = clamped.toDouble()
            lastRefillNs = nowNs()
        }
    }

    fun getLimitBytesPerSec(): Long = limitBytesPerSec.get()

    suspend fun acquire(bytes: Int) {
        if (bytes <= 0) return
        while (true) {
            val limit = limitBytesPerSec.get()
            if (limit <= 0L) return

            val waitMs: Long = synchronized(lock) {
                val currentLimit = limitBytesPerSec.get()
                if (currentLimit <= 0L) return
                val now = nowNs()
                val elapsedSec = ((now - lastRefillNs).coerceAtLeast(0L)) / 1_000_000_000.0
                if (elapsedSec > 0.0) {
                    availableTokens = minOf(
                        currentLimit.toDouble(),
                        availableTokens + elapsedSec * currentLimit,
                    )
                    lastRefillNs = now
                }
                if (availableTokens >= bytes) {
                    availableTokens -= bytes
                    0L
                } else {
                    val deficit = bytes - availableTokens
                    availableTokens = 0.0
                    ((deficit / currentLimit) * 1000.0).toLong().coerceAtLeast(1L)
                }
            }
            if (waitMs <= 0L) return
            delay(waitMs)
        }
    }
}
