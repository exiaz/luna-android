package com.luna.android.service

import com.luna.android.engine.DownloadRecord
import com.luna.android.engine.DownloadSource
import com.luna.android.engine.EngineStatus
import com.luna.android.engine.InMemoryDownloadStore
import com.luna.android.engine.SegDownloadEngine
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadQueueControllerTest {

    @Test
    fun enqueueTwoDownloadsCompletesAndBecomesIdle() = withController { fixture ->
        val payloadA = ByteArray(128 * 1024) { (it % 251).toByte() }
        val payloadB = ByteArray(96 * 1024) { ((it * 3) % 241).toByte() }
        fixture.serve(mapOf("/a.bin" to payloadA, "/b.bin" to payloadB))

        val idA = fixture.controller.enqueue(fixture.server.url("/a.bin").toString(), fixture.dir, "a.bin")
        val idB = fixture.controller.enqueue(fixture.server.url("/b.bin").toString(), fixture.dir, "b.bin")

        withTimeout(10_000L) {
            fixture.controller.state.first { snap ->
                snap.isIdle &&
                    snap.items.any { it.id == idA && it.status == EngineStatus.COMPLETED } &&
                    snap.items.any { it.id == idB && it.status == EngineStatus.COMPLETED }
            }
        }

        assertArrayEquals(payloadA, File(fixture.dir, "a.bin").readBytes())
        assertArrayEquals(payloadB, File(fixture.dir, "b.bin").readBytes())
        assertTrue(fixture.controller.state.value.isIdle)
    }

    @Test
    fun completionHookContentUriSurvivesRestoreAndCancelRemovesRow() = withController { fixture ->
        val contentUri = "content://x/1"
        val controller = fixture.newController { record ->
            record.copy(contentUri = contentUri).also { fixture.store.complete(it) }
        }
        fixture.serve(mapOf("/media.bin" to byteArrayOf(1, 2, 3)))
        val id = controller.enqueue(fixture.server.url("/media.bin").toString(), fixture.dir, "media.bin")

        val completed = withTimeout(10_000L) {
            controller.state.first { it.items.single().status == EngineStatus.COMPLETED }.items.single()
        }
        assertEquals(contentUri, completed.contentUri)

        val restored = fixture.newController()
        restored.restoreFromStore()
        assertEquals(contentUri, restored.state.value.items.single().contentUri)

        assertNull(restored.cancel(id, pendingOnly = true))
        assertEquals(EngineStatus.COMPLETED, fixture.store.getDownload(id)?.status)

        restored.cancel(id)
        withTimeout(5_000L) { fixture.store.observeDownloads().first { it.isEmpty() } }
        assertNull(fixture.store.getDownload(id))
        assertTrue(restored.state.value.items.isEmpty())
        assertTrue(File(fixture.dir, "media.bin").isFile)
    }

    @Test
    fun pendingCancellationKeepsAnAlreadySavedDownloadDuringFinalization() = withController { fixture ->
        val finalizing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val contentUri = "content://media/external/downloads/42"
        val controller = fixture.newController { record ->
            finalizing.complete(Unit)
            release.await()
            record.copy(contentUri = contentUri).also { fixture.store.complete(it) }
        }
        fixture.serve(mapOf("/media.bin" to byteArrayOf(1, 2, 3)))
        val savedId = controller.enqueue(fixture.server.url("/media.bin").toString(), fixture.dir, "media.bin")
        withTimeout(10_000L) { finalizing.await() }

        controller.startExternal("https://test.example/another", "Another file")
        controller.pauseAll()
        controller.state.value.items.forEach { controller.cancel(it.id, pendingOnly = true) }
        release.complete(Unit)

        withTimeout(5_000L) {
            controller.state.first { snapshot ->
                snapshot.items.singleOrNull()?.let {
                    it.id == savedId && it.status == EngineStatus.COMPLETED && it.contentUri == contentUri
                } == true
            }
        }
        assertEquals(contentUri, fixture.store.getDownload(savedId)?.contentUri)
        assertTrue(File(fixture.dir, "media.bin").isFile)
    }

    @Test
    fun cancelDeletesPartFileAndRemovesFromStoreAndState() = withController { fixture ->
        val payload = ByteArray(64 * 1024) { 7 }
        val bodyGate = CountDownLatch(1)
        val started = CountDownLatch(1)
        fixture.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse()
                        .setHeader("Accept-Ranges", "bytes")
                        .setHeader("Content-Length", payload.size)
                }
                started.countDown()
                bodyGate.await(5, TimeUnit.SECONDS)
                return MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Range", "bytes 0-${payload.lastIndex}/${payload.size}")
                    .setBody(Buffer().write(payload))
            }
        }

        val id = fixture.controller.enqueue(fixture.server.url("/hold.bin").toString(), fixture.dir, "hold.bin", maxSegments = 1)
        assertTrue(started.await(5, TimeUnit.SECONDS))
        Thread.sleep(100)

        fixture.controller.cancel(id)
        bodyGate.countDown()

        withTimeout(10_000L) {
            fixture.controller.state.first { snap -> snap.items.none { it.id == id } && snap.isIdle }
        }
        Thread.sleep(150)
        assertNull(fixture.store.getDownload(id))
        assertFalse(File(fixture.dir, "hold.bin.lpart").exists())
    }

    @Test
    fun pauseAllForWifiAndResumeWifiPausedCompletesDownload() = withController { fixture ->
        val payload = ByteArray(64 * 1024) { 11 }
        val gate = CountDownLatch(1)
        val started = CountDownLatch(1)
        val hold = java.util.concurrent.atomic.AtomicBoolean(true)

        fixture.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse()
                        .setHeader("Accept-Ranges", "bytes")
                        .setHeader("Content-Length", payload.size)
                }
                if (hold.get()) {
                    started.countDown()
                    gate.await(5, TimeUnit.SECONDS)
                }
                return MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Range", "bytes 0-${payload.lastIndex}/${payload.size}")
                    .setBody(Buffer().write(payload))
            }
        }

        val id = fixture.controller.enqueue(fixture.server.url("/wifi.bin").toString(), fixture.dir, "wifi.bin", maxSegments = 1)
        assertTrue(started.await(5, TimeUnit.SECONDS))

        fixture.controller.pauseAllForWifi()
        assertTrue(fixture.controller.hasWifiPausedItems())
        gate.countDown()

        withTimeout(10_000L) {
            fixture.controller.state.first { snap ->
                snap.items.any { it.id == id && it.status == EngineStatus.PAUSED && it.pausedByWifiConstraint }
            }
        }

        hold.set(false)
        fixture.controller.resumeWifiPaused(fixture.dir)
        assertFalse(fixture.controller.hasWifiPausedItems())

        withTimeout(10_000L) {
            fixture.controller.state.first { snap ->
                snap.isIdle && snap.items.any { it.id == id && it.status == EngineStatus.COMPLETED }
            }
        }
        assertArrayEquals(payload, File(fixture.dir, "wifi.bin").readBytes())
    }

    @Test
    fun resumeWithSingleIdRetriesFailedDownload() = withController { fixture ->
        val payload = ByteArray(64 * 1024) { 5 }
        val fail = java.util.concurrent.atomic.AtomicBoolean(true)
        fixture.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse().setHeader("Accept-Ranges", "bytes").setHeader("Content-Length", payload.size)
                }
                if (fail.get()) return MockResponse().setResponseCode(404)
                return MockResponse()
                    .setResponseCode(206)
                    .setHeader("Content-Range", "bytes 0-${payload.lastIndex}/${payload.size}")
                    .setBody(Buffer().write(payload))
            }
        }

        val id = fixture.controller.enqueue(fixture.server.url("/retry.bin").toString(), fixture.dir, "retry.bin", maxSegments = 1)
        withTimeout(10_000L) {
            fixture.controller.state.first { snap -> snap.items.any { it.id == id && it.status == EngineStatus.FAILED } }
        }

        fail.set(false)
        fixture.controller.resume(id, fixture.dir)

        withTimeout(10_000L) {
            fixture.controller.state.first { snap -> snap.items.any { it.id == id && it.status == EngineStatus.COMPLETED } }
        }
        assertArrayEquals(payload, File(fixture.dir, "retry.bin").readBytes())
    }

    private fun withController(block: suspend (Fixture) -> Unit) {
        val dir = Files.createTempDirectory("luna-ctrl-test").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            MockWebServer().use { server ->
                server.start()
                runBlocking {
                    block(Fixture(dir, server, scope))
                }
            }
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }

    @Test
    fun retryFindsFreshMediaAfterRestoringAFailedProbe() = withController { fixture ->
        val payload = ByteArray(64 * 1024) { 5 }
        fixture.serve(mapOf("/fresh.jpg" to payload))
        val expired = fixture.server.url("/expired.jpg").toString()
        val fresh = fixture.server.url("/fresh.jpg").toString()
        val source = DownloadSource("https://www.instagram.com/p/ABC/", isVideo = false)
        val id = fixture.controller.enqueue(expired, fixture.dir, "photo.jpg", source = source)
        withTimeout(10_000L) {
            fixture.controller.state.first { snap -> snap.items.any { it.id == id && it.status == EngineStatus.FAILED } }
        }
        assertEquals(source, fixture.store.getDownload(id)?.source)

        val restored = fixture.newController(refreshMedia = { savedSource, oldUrl ->
            assertEquals(source, savedSource)
            assertEquals(expired, oldUrl)
            fresh
        })
        restored.restoreFromStore()
        restored.resume(id, fixture.dir)
        withTimeout(10_000L) {
            restored.state.first { snap -> snap.items.any { it.id == id && it.status == EngineStatus.COMPLETED } }
        }
        assertEquals(fresh, fixture.store.getDownload(id)?.url)
        assertArrayEquals(payload, File(fixture.dir, "photo.jpg").readBytes())
    }

    private class Fixture(
        val dir: File,
        val server: MockWebServer,
        private val scope: CoroutineScope,
    ) {
        val store = InMemoryDownloadStore()
        val engine = SegDownloadEngine(OkHttpClient(), store)
        val controller = newController()

        fun newController(
            refreshMedia: (suspend (DownloadSource, String) -> String?)? = null,
            onDownloadCompleted: (suspend (DownloadRecord) -> DownloadRecord)? = null,
        ) = DownloadQueueController(
            engine, store, scope, maxParallel = 3, onDownloadCompleted = onDownloadCompleted, refreshMedia = refreshMedia,
        )

        fun serve(files: Map<String, ByteArray>) {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val data = files[request.path] ?: return MockResponse().setResponseCode(404)
                    if (request.method == "HEAD") {
                        return MockResponse()
                            .setHeader("Accept-Ranges", "bytes")
                            .setHeader("Content-Length", data.size)
                    }
                    val range = request.getHeader("Range") ?: return MockResponse().setBody(Buffer().write(data))
                    val (start, end) = range.removePrefix("bytes=").split('-').map(String::toInt)
                    return MockResponse()
                        .setResponseCode(206)
                        .setHeader("Content-Range", "bytes $start-$end/${data.size}")
                        .setBody(Buffer().write(data, start, end - start + 1))
                }
            }
        }
    }
}
