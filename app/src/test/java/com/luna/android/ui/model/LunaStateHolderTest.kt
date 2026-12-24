package com.luna.android.ui.model

import com.luna.android.storage.PhotoDownloadFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LunaStateHolderTest {

    @Test
    fun toggleItemPause_pausesAndResumesDownloadingItem() {
        val holder = LunaStateHolder()
        val initialActive = holder.uiState.activeCount
        assertTrue(initialActive > 0)

        holder.toggleItemPause("sample-1")
        val pausedItem = holder.uiState.items.first { it.id == "sample-1" }
        assertEquals(DownloadStatus.PAUSED, pausedItem.status)
        assertEquals(0L, pausedItem.speedBytesPerSec)

        holder.toggleItemPause("sample-1")
        val resumedItem = holder.uiState.items.first { it.id == "sample-1" }
        assertEquals(DownloadStatus.DOWNLOADING, resumedItem.status)
        assertTrue(resumedItem.speedBytesPerSec > 0L)
    }

    @Test
    fun togglePauseAll_pausesAllActiveThenResumesPaused() {
        val holder = LunaStateHolder()
        holder.togglePauseAll()
        assertEquals(0, holder.uiState.activeCount)
        assertEquals(3, holder.uiState.pausedCount)

        holder.togglePauseAll()
        assertEquals(3, holder.uiState.activeCount)
        assertEquals(0, holder.uiState.pausedCount)
    }

    @Test
    fun addUrl_addsNewDownloadingItemToTopOfQueue() {
        val holder = LunaStateHolder()
        val initialSize = holder.uiState.items.size

        assertFalse(holder.addUrl("   "))
        assertTrue(holder.addUrl("https://example.com/archive/build-1.0.zip"))
        assertEquals(initialSize + 1, holder.uiState.items.size)
        val added = holder.uiState.items.first()
        assertEquals("build-1.0.zip", added.name)
        assertEquals(MediaCategory.ARCHIVE, added.category)
        assertEquals(DownloadStatus.DOWNLOADING, added.status)
    }

    @Test
    fun filteredItems_filtersByQueueStatus() {
        val holder = LunaStateHolder()
        holder.setFilter(QueueFilter.DONE)
        assertEquals(1, holder.uiState.filteredItems.size)
        assertEquals(DownloadStatus.COMPLETED, holder.uiState.filteredItems.first().status)

        holder.setFilter(QueueFilter.PAUSED)
        assertEquals(1, holder.uiState.filteredItems.size)
        assertEquals(DownloadStatus.PAUSED, holder.uiState.filteredItems.first().status)
    }

    @Test
    fun clearCompleted_removesOnlyCompletedItems() {
        val holder = LunaStateHolder()
        val before = holder.uiState.items.size
        val done = holder.uiState.completedItems.size
        assertTrue(done > 0)
        holder.clearCompleted()
        assertEquals(before - done, holder.uiState.items.size)
        assertTrue(holder.uiState.completedItems.isEmpty())
    }

    @Test
    fun setPhotoFormat_updatesUiStatePhotoFormat() {
        val holder = LunaStateHolder()
        assertEquals(PhotoDownloadFormat.ORIGINAL, holder.uiState.photoFormat)
        holder.setPhotoFormat(PhotoDownloadFormat.PNG)
        assertEquals(PhotoDownloadFormat.PNG, holder.uiState.photoFormat)
    }

    @Test
    fun externalTransferDoesNotCountAsPausable() {
        val base = LunaUiState().items.first()
        val external = base.copy(id = "ext", status = DownloadStatus.DOWNLOADING, isExternal = true)
        val paused = base.copy(id = "paused", status = DownloadStatus.PAUSED, isExternal = false)

        assertFalse(LunaUiState(items = listOf(external, paused)).canPauseAny)
        assertTrue(LunaUiState(items = listOf(external, paused.copy(status = DownloadStatus.QUEUED))).canPauseAny)
    }
}
