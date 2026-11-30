package com.luna.android.service

import com.luna.android.engine.EngineStatus
import com.luna.android.engine.InMemoryDownloadStore
import com.luna.android.engine.SegDownloadEngine
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalDownloadsTest {
    @Test
    fun externalDownloadCountsAsActiveAndIgnoresPause() = withController { controller, _ ->
        val id = controller.startExternal(url, "youtube.com video")
        controller.pauseAll()
        controller.pauseAllForWifi()
        controller.pause(id)

        val snapshot = controller.state.value
        assertEquals(1, snapshot.activeCount)
        assertFalse(snapshot.isIdle)
        assertTrue(controller.isExternal(id))
        val item = snapshot.items.single()
        assertEquals(id, item.id)
        assertEquals(EngineStatus.DOWNLOADING, item.status)
        assertEquals(-1L, item.totalBytes)
        assertEquals(0f, item.externalProgress ?: -1f, 0f)
    }

    @Test
    fun externalProgressIsClampedAndEtaIsSeparate() = withController { controller, _ ->
        val id = controller.startExternal(url, "Video")
        controller.updateExternal(id, 62f, 41L)
        val item = controller.state.value.items.single()
        assertEquals(0.62f, item.externalProgress ?: -1f, 0f)
        assertEquals(41L, item.externalEtaSeconds)
        assertNull(item.errorMessage)

        controller.updateExternal(id, -1f, 0L)
        assertEquals(0f, controller.state.value.items.single().externalProgress ?: -1f, 0f)
        controller.updateExternal(id, 101f, 0L)
        assertEquals(1f, controller.state.value.items.single().externalProgress ?: -1f, 0f)
    }

    @Test
    fun externalCompletionPersistsAndCancelKeepsFile() = withController { controller, store ->
        val id = controller.startExternal(url, "Video")
        val file = Files.createTempFile("luna-external", ".mp4").toFile()
        try {
            file.writeBytes(byteArrayOf(1, 2, 3))
            controller.completeExternal(id, file, "Movies/Luna")
            val completed = withTimeout(5_000L) {
                controller.state.first { it.isIdle }.items.single()
            }
            assertEquals(EngineStatus.COMPLETED, completed.status)
            assertEquals(file.name, completed.fileName)
            assertEquals(file.absolutePath, completed.finalFilePath)
            assertEquals(3L, completed.downloadedBytes)
            assertEquals(3L, completed.totalBytes)
            assertEquals(1f, completed.externalProgress ?: -1f, 0f)
            assertEquals("Movies/Luna", completed.publishedFolder)
            assertEquals(EngineStatus.COMPLETED, store.getDownload(id)?.status)
            assertEquals("Movies/Luna", store.getHistory(id)?.publishedFolder)

            controller.cancel(id)
            withTimeout(5_000L) { store.observeDownloads().first { it.isEmpty() } }
            assertTrue(controller.state.value.items.isEmpty())
            assertTrue(file.isFile)
        } finally {
            file.delete()
        }
    }

    @Test
    fun externalCompletionWithContentUriDeletesPrivateFile() = withController { controller, store ->
        val id = controller.startExternal(url, "Video")
        val file = Files.createTempFile("luna-external", ".mp4").toFile()
        val contentUri = "content://media/external/video/media/42"
        try {
            file.writeBytes(byteArrayOf(1, 2, 3))
            controller.completeExternal(id, file, "Movies/Luna", contentUri)
            val completed = withTimeout(5_000L) {
                controller.state.first { it.isIdle }.items.single()
            }
            assertEquals(EngineStatus.COMPLETED, completed.status)
            assertEquals(3L, completed.totalBytes)
            assertEquals(contentUri, completed.contentUri)
            assertEquals(contentUri, store.getDownload(id)?.contentUri)
            assertEquals(contentUri, store.getHistory(id)?.contentUri)
            assertFalse(file.exists())
        } finally {
            file.delete()
        }
    }

    @Test
    fun externalFailureRemovalAndActiveCancellationUpdateQueue() = withController { controller, _ ->
        val failed = controller.startExternal(url, "Video")
        controller.failExternal(failed, "Download failed")
        val item = controller.state.value.items.single()
        assertEquals(EngineStatus.FAILED, item.status)
        assertEquals("Download failed", item.errorMessage)
        assertTrue(controller.state.value.isIdle)

        controller.removeExternal(failed)
        assertTrue(controller.state.value.items.isEmpty())
        val cancelled = controller.startExternal(url, "Video")
        controller.cancel(cancelled)
        assertFalse(controller.isExternal(cancelled))
        assertTrue(controller.state.value.items.isEmpty())
        assertTrue(controller.state.value.isIdle)
    }

    private fun withController(block: suspend (DownloadQueueController, InMemoryDownloadStore) -> Unit) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = InMemoryDownloadStore()
        val controller = DownloadQueueController(SegDownloadEngine(OkHttpClient(), store), store, scope)
        try {
            runBlocking { block(controller, store) }
        } finally {
            scope.cancel()
        }
    }

    private val url = "https://www.youtube.com/watch?v=example"
}
