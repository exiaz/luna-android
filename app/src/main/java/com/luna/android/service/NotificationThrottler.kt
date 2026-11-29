package com.luna.android.service

class NotificationThrottler(
    private val minIntervalMs: Long = 1000L,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private var lastEmitMs: Long? = null
    private var lastActiveCount = 0
    private var lastStatusKey: String? = null

    fun shouldEmit(activeCount: Int, statusKey: String, force: Boolean = false): Boolean {
        val now = nowMs()
        val previous = lastEmitMs
        if (!force && previous != null && activeCount == lastActiveCount &&
            statusKey == lastStatusKey && now - previous < minIntervalMs
        ) {
            return false
        }
        lastEmitMs = now
        lastActiveCount = activeCount
        lastStatusKey = statusKey
        return true
    }

    fun reset() {
        lastEmitMs = null
        lastActiveCount = 0
        lastStatusKey = null
    }
}
