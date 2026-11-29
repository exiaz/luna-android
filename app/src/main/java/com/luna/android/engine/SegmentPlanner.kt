package com.luna.android.engine

data class ByteRange(val index: Int, val start: Long, val end: Long)

object SegmentPlanner {
    fun chooseSegmentCount(totalBytes: Long, supportsRange: Boolean, maxSegments: Int = 8): Int {
        val limit = maxSegments.coerceIn(1, 16)
        return when {
            !supportsRange || totalBytes < 2L * 1024 * 1024 -> 1
            totalBytes <= 50L * 1024 * 1024 -> minOf(4, limit)
            else -> limit
        }
    }

    fun planSegments(totalBytes: Long, supportsRange: Boolean, maxSegments: Int = 8): List<ByteRange> {
        if (totalBytes <= 0L) return listOf(ByteRange(0, 0L, -1L))
        val count = chooseSegmentCount(totalBytes, supportsRange, maxSegments)
        val quotient = totalBytes / count
        val remainder = totalBytes % count
        return List(count) { index ->
            val start = quotient * index + minOf(index.toLong(), remainder)
            val size = quotient + if (index < remainder) 1 else 0
            ByteRange(index, start, start + size - 1L)
        }
    }
}
