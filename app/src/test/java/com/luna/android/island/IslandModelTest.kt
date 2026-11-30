package com.luna.android.island

import com.luna.android.engine.EngineStatus
import com.luna.android.service.QueueSnapshot
import com.luna.android.service.TrackedDownload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandModelTest {
    @Test
    fun activeItemShowsNameProgressSpeedAndEta() {
        val item = download(totalBytes = 100L * MB, downloadedBytes = 62L * MB)
        val state = islandStateFrom(
            QueueSnapshot(items = listOf(item), activeCount = 1, totalSpeedBytesPerSec = 8600000L),
            completed = item.copy(status = EngineStatus.COMPLETED),
        )

        assertEquals(IslandMode.ACTIVE, state.mode)
        assertEquals(item.fileName, state.title)
        assertEquals(0.62f, state.progress, 0.0001f)
        assertEquals(1, state.activeCount)
        assertEquals("8.2 MB/s", state.speedLabel)
        assertEquals("62% \u00B7 8.2 MB/s \u00B7 0:04 left", state.subtitle)
    }

    @Test
    fun activeItemsUseByteWeightedProgressAndOmitEtaAtZeroSpeed() {
        val small = download(totalBytes = 10L, downloadedBytes = 10L)
        val large = download(totalBytes = 90L, downloadedBytes = 15L)
            .copy(id = "second", status = EngineStatus.PROBING)
        val paused = download(totalBytes = 100L, downloadedBytes = 100L)
            .copy(id = "third", status = EngineStatus.PAUSED)
        val state = islandStateFrom(
            QueueSnapshot(items = listOf(small, large, paused), activeCount = 2, pausedCount = 1),
            completed = null,
        )

        assertEquals(IslandMode.ACTIVE, state.mode)
        assertEquals("2 downloads", state.title)
        assertEquals(2, state.activeCount)
        assertEquals(0.25f, state.progress, 0f)
        assertEquals("25% \u00B7 0.0 MB/s", state.subtitle)
    }

    @Test
    fun progressClampsAndDefaultsToZeroForMissingTotals() {
        fun progress(totalBytes: Long, downloadedBytes: Long): Float =
            islandStateFrom(
                QueueSnapshot(items = listOf(download(totalBytes, downloadedBytes)), activeCount = 1),
                completed = null,
            ).progress

        assertEquals(1f, progress(100L, 150L), 0f)
        assertEquals(0f, progress(100L, -5L), 0f)
        assertEquals(0f, progress(0L, 5L), 0f)
        assertEquals(0f, progress(-1L, 5L), 0f)
    }

    @Test
    fun pausedAndQueuedItemsShowPaused() {
        val item = download(100L, 25L)
        val snapshots = listOf(
            QueueSnapshot(items = listOf(item.copy(status = EngineStatus.PAUSED)), pausedCount = 1),
            QueueSnapshot(items = listOf(item.copy(status = EngineStatus.QUEUED)), queuedCount = 1),
        )

        for (snapshot in snapshots) {
            val state = islandStateFrom(snapshot, completed = item.copy(status = EngineStatus.COMPLETED))
            assertEquals(IslandMode.ACTIVE, state.mode)
            assertTrue(state.paused)
            assertEquals(item.fileName, state.title)
            assertEquals("Paused", state.subtitle)
            assertEquals("", state.speedLabel)
            assertEquals(0, state.activeCount)
        }
    }

    @Test
    fun completedItemShowsNameAndSizeWithDotDecimal() {
        val size = (84.2 * MB).toLong()
        val item = download(size, size).copy(status = EngineStatus.COMPLETED)
        val state = islandStateFrom(QueueSnapshot(items = listOf(item)), completed = item)

        assertEquals(IslandMode.COMPLETE, state.mode)
        assertEquals(item.fileName, state.title)
        assertEquals("84.2 MB", state.subtitle)
        assertEquals(1f, state.progress, 0f)
    }

    @Test
    fun idleQueueWithoutCompletionFlashIsHidden() {
        val item = download(100L, 100L).copy(status = EngineStatus.COMPLETED)
        assertEquals(IslandState(), islandStateFrom(QueueSnapshot(items = listOf(item)), completed = null))
    }

    @Test
    fun failedTakesPriorityOverActive() {
        val failed = download(100L, 0L).copy(status = EngineStatus.FAILED, errorMessage = "HTTP 403")
        val active = download(100L, 50L).copy(id = "second")
        val state = islandStateFrom(
            QueueSnapshot(items = listOf(failed, active), activeCount = 1),
            completed = null,
            failed = failed,
        )

        assertEquals(IslandMode.FAILED, state.mode)
        assertEquals("video.mp4", state.title)
        assertEquals("HTTP 403", state.subtitle)
        assertTrue(state.canRetry)
    }

    @Test
    fun failedTitleFallsBackToHostThenDownload() {
        fun title(fileName: String, url: String): String {
            val failed = download(0L, 0L).copy(status = EngineStatus.FAILED, fileName = fileName, url = url)
            return islandStateFrom(QueueSnapshot(items = listOf(failed)), null, failed).title
        }

        assertEquals("example.com", title("", "https://www.example.com/a.mp4"))
        assertEquals("Download", title("", "not a url"))
    }

    @Test
    fun failedSubtitleIsTruncatedOrDefaulted() {
        fun subtitle(message: String?): String {
            val failed = download(0L, 0L).copy(status = EngineStatus.FAILED, errorMessage = message)
            return islandStateFrom(QueueSnapshot(items = listOf(failed)), null, failed).subtitle
        }

        assertEquals("a".repeat(60) + "…", subtitle("a".repeat(80)))
        assertEquals("first", subtitle("first\nsecond"))
        assertEquals("Download failed", subtitle("  "))
        assertEquals("Download failed", subtitle(null))
    }

    @Test
    fun failedExternalItemCannotRetry() {
        val failed = download(0L, 0L).copy(status = EngineStatus.FAILED, externalProgress = 0.4f)
        val state = islandStateFrom(QueueSnapshot(items = listOf(failed)), null, failed)

        assertEquals(IslandMode.FAILED, state.mode)
        assertEquals(false, state.canRetry)
    }

    @Test
    fun staleFailedIsIgnored() {
        val failed = download(100L, 0L).copy(status = EngineStatus.FAILED)
        val requeued = failed.copy(status = EngineStatus.QUEUED)

        assertEquals(
            IslandMode.ACTIVE,
            islandStateFrom(QueueSnapshot(items = listOf(requeued), queuedCount = 1), null, failed).mode,
        )
    }

    private fun download(totalBytes: Long, downloadedBytes: Long) = TrackedDownload(
        id = "first",
        url = "https://example.com/video.mp4",
        fileName = "video.mp4",
        partFilePath = "",
        finalFilePath = "",
        totalBytes = totalBytes,
        downloadedBytes = downloadedBytes,
        speedBytesPerSec = 0L,
        activeSegments = 0,
        segmentCount = 0,
        status = EngineStatus.DOWNLOADING,
    )

    private companion object {
        const val MB = 1024L * 1024L
    }
}
