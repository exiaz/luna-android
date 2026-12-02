package com.luna.android.engine

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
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
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SegDownloadEngineTest {
    @Test
    fun downloadsFourRangesAndPublishesFinalFile() = withDownload { fixture ->
        val payload = payload(4 * 1024 * 1024)
        fixture.serve(payload)

        val record = fixture.engine.download("id", fixture.url, fixture.directory, maxSegments = 4)

        assertCompleted(fixture, record, payload)
        val size = payload.size / 4
        assertEquals((0 until 4).map { "bytes=${it * size}-${(it + 1) * size - 1}" }.toSet(),
            fixture.getRequests.toSet())
        assertEquals(4, fixture.getRequests.size)
        assertEquals("bytes=0-${size - 1}", fixture.getRequests.peek())
        assertEquals(4, fixture.store.getSegments("id").count { it.completed })
    }

    @Test
    fun fallsBackToFullGetWhenServerIgnoresRange() = withDownload { fixture ->
        val payload = payload(96 * 1024)
        fixture.serve(payload, supportsRange = false)

        val record = fixture.engine.download("id", fixture.url, fixture.directory)

        assertCompleted(fixture, record, payload)
        assertFalse(record.supportsRange)
        assertEquals(listOf("bytes=0-0", "full"), fixture.getRequests.toList())
    }

    @Test
    fun resumesFromPersistedOffsetWithSameEtag() = withDownload { fixture ->
        val payload = payload(300 * 1024)
        val offset = 117 * 1024
        fixture.serve(payload)
        fixture.savePaused(payload, offset)

        val record = fixture.engine.download("id", fixture.url, fixture.directory)

        assertCompleted(fixture, record, payload)
        assertEquals(listOf("bytes=$offset-${payload.lastIndex}"), fixture.getRequests.toList())
    }

    @Test
    fun refreshedUrlKeepsPartialBytesWithSameStrongEtag() = withDownload { fixture ->
        val payload = payload(300 * 1024)
        val offset = 117 * 1024
        fixture.serve(payload)
        fixture.savePaused(payload, offset)
        val url = fixture.url + "?fresh=1"

        val record = fixture.engine.download("id", url, fixture.directory, refreshed = true)

        assertCompleted(fixture, record, payload)
        assertEquals(url, record.url)
        assertEquals(listOf("bytes=$offset-${payload.lastIndex}"), fixture.getRequests.toList())
    }

    @Test
    fun refreshedUrlRestartsWithChangedEtag() = withDownload { fixture ->
        val payload = payload(300 * 1024)
        fixture.serve(payload, etag = "\"v2\"")
        fixture.savePaused(ByteArray(payload.size), 117 * 1024)

        val record = fixture.engine.download("id", fixture.url + "?fresh=1", fixture.directory, refreshed = true)

        assertCompleted(fixture, record, payload)
        assertEquals(listOf("bytes=0-${payload.lastIndex}"), fixture.getRequests.toList())
    }

    @Test
    fun preservesPartFileWhenEtagChanges() = withDownload { fixture ->
        val payload = payload(300 * 1024)
        val offset = 117 * 1024
        fixture.serve(payload, etag = "\"v2\"")
        val paused = fixture.savePaused(payload, offset)
        val progress = mutableListOf<DownloadProgress>()

        val expired = fixture.engine.download("id", fixture.url, fixture.directory, onProgress = { progress += it })

        assertEquals(EngineStatus.LINK_EXPIRED, expired.status)
        assertEquals("Link expired", expired.errorMessage)
        assertEquals(expired, fixture.store.getDownload("id"))
        assertEquals(EngineStatus.LINK_EXPIRED, progress.single().status)
        assertEquals(offset.toLong(), fixture.store.getSegments("id").single().currentOffset)
        assertArrayEquals(payload.copyOf(offset), File(paused.partFilePath).readBytes())
        assertFalse(File(expired.finalFilePath).exists())
        assertTrue(fixture.getRequests.isEmpty())
    }

    @Test
    fun marksLinkExpiredWhenTotalSizeChangesOnResume() = withDownload { fixture ->
        val payload = payload(300 * 1024)
        fixture.serve(payload.copyOf(payload.size + 1024))
        fixture.savePaused(payload, 117 * 1024)

        val expired = fixture.engine.download("id", fixture.url, fixture.directory)

        assertEquals(EngineStatus.LINK_EXPIRED, expired.status)
        assertTrue(fixture.getRequests.isEmpty())
    }

    @Test
    fun nonRangedRetryRestartsFromZeroWithoutCorruption() = withDownload { fixture ->
        val payload = payload(300 * 1024)
        val fullGets = AtomicInteger(0)
        fixture.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val response = MockResponse().setHeader("Accept-Ranges", "none")
                if (request.method == "HEAD") return response.setHeader("Content-Length", payload.size)
                if (request.getHeader("Range") != null) return response.setBody(Buffer().write(payload))
                return if (fullGets.incrementAndGet() == 1) {
                    response.setHeader("Content-Length", payload.size)
                        .setBody(Buffer().write(payload, 0, 150 * 1024)) // cut after a checkpoint
                } else {
                    response.setBody(Buffer().write(payload))
                }
            }
        }
        val engine = SegDownloadEngine(OkHttpClient(), fixture.store, bufferSizeBytes = 64 * 1024, retryBaseDelayMs = 10L)

        val record = engine.download("id", fixture.url, fixture.directory)

        assertEquals(EngineStatus.COMPLETED, record.status)
        assertEquals(payload.size.toLong(), record.downloadedBytes)
        assertArrayEquals(payload, File(record.finalFilePath).readBytes())
    }

    @Test
    fun retriesTransient503AndMidStreamTruncation() {
        val directory = Files.createTempDirectory("luna-retry-test").toFile()
        try {
            MockWebServer().use { server ->
                server.start()
                val payload = payload(320 * 1024)
                val firstHalf = payload.copyOfRange(0, 128 * 1024)
                val secondHalf = payload.copyOfRange(128 * 1024, payload.size)
                val attempts = AtomicInteger(0)
                server.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        if (request.method == "HEAD") {
                            return MockResponse()
                                .setHeader("Content-Length", payload.size)
                                .setHeader("Accept-Ranges", "bytes")
                                .setHeader("ETag", "\"retry-v1\"")
                        }
                        val n = attempts.incrementAndGet()
                        return when (n) {
                            1 -> MockResponse().setResponseCode(503)
                            2 -> MockResponse()
                                .setResponseCode(206)
                                .setHeader("Content-Range", "bytes 0-${payload.lastIndex}/${payload.size}")
                                .setHeader("Content-Length", payload.size)
                                .setBody(Buffer().write(firstHalf)) // truncated early!
                            else -> {
                                val range = request.getHeader("Range") ?: "bytes=0-${payload.lastIndex}"
                                val start = range.removePrefix("bytes=").substringBefore('-').toInt()
                                val slice = payload.copyOfRange(start, payload.size)
                                MockResponse()
                                    .setResponseCode(206)
                                    .setHeader("Content-Range", "bytes $start-${payload.lastIndex}/${payload.size}")
                                    .setBody(Buffer().write(slice))
                            }
                        }
                    }
                }

                runBlocking {
                    val store = InMemoryDownloadStore()
                    val engine = SegDownloadEngine(
                        OkHttpClient(),
                        store,
                        bufferSizeBytes = 64 * 1024,
                        maxRetries = 5,
                        retryBaseDelayMs = 10L,
                    )
                    val record = engine.download("retry-id", server.url("/video.mp4").toString(), directory, maxSegments = 1)
                    assertEquals(EngineStatus.COMPLETED, record.status)
                    assertArrayEquals(payload, File(record.finalFilePath).readBytes())
                    assertTrue(attempts.get() >= 3)
                }
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun splitsSlowSegmentViaDynamicWorkStealing() {
        val directory = Files.createTempDirectory("luna-split-test").toFile()
        try {
            MockWebServer().use { server ->
                server.start()
                val payload = payload(3 * 1024 * 1024) // 3 MB -> 2 initial segments of 1.5 MB each
                server.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        if (request.method == "HEAD") {
                            return MockResponse()
                                .setHeader("Content-Length", payload.size)
                                .setHeader("Accept-Ranges", "bytes")
                                .setHeader("ETag", "\"split-v1\"")
                        }
                        val range = request.getHeader("Range")!!
                        val (start, end) = range.removePrefix("bytes=").split('-').map(String::toInt)
                        val resp = MockResponse()
                            .setResponseCode(206)
                            .setHeader("Content-Range", "bytes $start-$end/${payload.size}")
                            .setBody(Buffer().write(payload, start, end - start + 1))
                        if (start == 0) {
                            // Throttle segment 0 so segment 1 finishes first and steals work from segment 0
                            resp.throttleBody(64 * 1024, 60, java.util.concurrent.TimeUnit.MILLISECONDS)
                        }
                        return resp
                    }
                }

                runBlocking {
                    val store = InMemoryDownloadStore()
                    val engine = SegDownloadEngine(
                        OkHttpClient(),
                        store,
                        bufferSizeBytes = 64 * 1024,
                        minSplitBytes = 256 * 1024L,
                        safeZoneBytes = 64 * 1024L,
                    )
                    val record = engine.download("split-id", server.url("/large.mp4").toString(), directory, maxSegments = 2)
                    assertEquals(EngineStatus.COMPLETED, record.status)
                    assertArrayEquals(payload, File(record.finalFilePath).readBytes())
                    assertTrue(store.getSegments("split-id").size > 2)
                }
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun rejectsHtmlResponseWhenTargetIsMediaFileAndDecodesMimeFilename() {
        val directory = Files.createTempDirectory("luna-html-guard").toFile()
        try {
            MockWebServer().use { server ->
                server.start()
                server.enqueue(
                    MockResponse()
                        .setResponseCode(405), // HEAD rejected -> fallback to GET Range 0-0
                )
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "text/html; charset=utf-8")
                        .setHeader("Content-Disposition", "attachment; filename=\"=?UTF-8?B?bHVuYV92aWRlby5tcDQ=?=\"")
                        .setBody("<html><body>Login required</body></html>"),
                )

                runBlocking {
                    val client = OkHttpClient()
                    val probeResult = HttpProbe(client).probe(server.url("/media").toString())
                    assertEquals("luna_video.mp4", probeResult.suggestedFileName)

                    server.enqueue(MockResponse().setResponseCode(405))
                    server.enqueue(
                        MockResponse()
                            .setResponseCode(200)
                            .setHeader("Content-Type", "text/html; charset=utf-8")
                            .setBody("<html><body>Login required</body></html>"),
                    )
                    val engine = SegDownloadEngine(client, InMemoryDownloadStore())
                    var thrown: IOException? = null
                    try {
                        engine.download("html-id", server.url("/clip.mp4").toString(), directory, fileName = "clip.mp4")
                    } catch (e: IOException) {
                        thrown = e
                    }
                    assertTrue(thrown?.message?.contains("HTML") == true)
                }
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun withDownload(test: suspend (Fixture) -> Unit) {
        val directory = Files.createTempDirectory("luna-download-test").toFile()
        try {
            MockWebServer().use { server ->
                server.start()
                runBlocking { test(Fixture(directory, server)) }
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    private suspend fun assertCompleted(fixture: Fixture, record: DownloadRecord, payload: ByteArray) {
        assertEquals(EngineStatus.COMPLETED, record.status)
        assertEquals(record, fixture.store.getDownload("id"))
        assertEquals(record, fixture.store.getHistory("id"))
        assertEquals(payload.size.toLong(), record.downloadedBytes)
        assertFalse(File(record.partFilePath).exists())
        val finalFile = File(record.finalFilePath)
        assertTrue(finalFile.isFile)
        assertArrayEquals(payload, finalFile.readBytes())
    }

    private fun payload(size: Int) = ByteArray(size) { (it xor (it ushr 11) xor (it ushr 19)).toByte() }

    private class Fixture(val directory: File, val server: MockWebServer) {
        val url = server.url("/payload.bin").toString()
        val store = InMemoryDownloadStore()
        val engine = SegDownloadEngine(OkHttpClient(), store)
        val getRequests = ConcurrentLinkedQueue<String>()

        fun serve(
            payload: ByteArray,
            supportsRange: Boolean = true,
            etag: String = "\"v1\"",
            ignoresRange: Boolean = false,
        ) {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val response = MockResponse()
                        .setHeader("ETag", etag)
                        .setHeader("Accept-Ranges", if (supportsRange) "bytes" else "none")
                    if (request.method == "HEAD") return response.setHeader("Content-Length", payload.size)

                    val range = request.getHeader("Range")
                    getRequests.add(range ?: "full")
                    if (!supportsRange || ignoresRange || range == null) return response.setBody(Buffer().write(payload))

                    val (start, end) = range.removePrefix("bytes=").split('-').map(String::toInt)
                    return response.setResponseCode(206)
                        .setHeader("Content-Range", "bytes $start-$end/${payload.size}")
                        .setBody(Buffer().write(payload, start, end - start + 1))
                }
            }
        }

        suspend fun savePaused(payload: ByteArray, offset: Int): DownloadRecord {
            val partFile = File(directory, "payload.bin.lpart").apply { writeBytes(payload.copyOf(offset)) }
            val record = DownloadRecord(
                "id", url, "payload.bin", partFile.absolutePath, File(directory, "payload.bin").absolutePath,
                payload.size.toLong(), offset.toLong(), true, 1, "\"v1\"", null, EngineStatus.PAUSED, null, 0L, 0L,
            )
            store.savePlan(record, listOf(SegmentRecord("id", 0, 0L, payload.lastIndex.toLong(), offset.toLong())))
            return record
        }
    }

    @Test
    fun rateLimiterAcquireDoesNotStallWhenRequestExceedsBurst() = runBlocking {
        val realLimiter = TokenBucketRateLimiter(initialBytesPerSec = 4096L)
        withTimeout(6_000L) { realLimiter.acquire(10_000) }
        assertEquals(4096L, realLimiter.getLimitBytesPerSec())
    }

    @Test
    fun sendsIfRangeAndRejectsMismatchedContentRangeTotal() = withDownload { fixture ->
        val payload = payload(2 * 1024 * 1024)
        var capturedIfRange: String? = null
        fixture.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse()
                        .setHeader("ETag", "\"v1\"")
                        .setHeader("Accept-Ranges", "bytes")
                        .setHeader("Content-Length", payload.size)
                }
                capturedIfRange = request.getHeader("If-Range")
                return MockResponse()
                    .setResponseCode(206)
                    .setHeader("ETag", "\"v1\"")
                    .setHeader("Content-Range", "bytes 0-1048575/${payload.size + 123}")
                    .setBody(Buffer().write(payload, 0, 1048576))
            }
        }
        try {
            fixture.engine.download("id", fixture.url, fixture.directory, maxSegments = 2)
            fail("Expected Content-Range total mismatch to fail")
        } catch (_: IOException) {
            // Expected
        }
        assertEquals("\"v1\"", capturedIfRange)
    }

    @Test
    fun restartsAsFullGetWhenServerIgnoresFirstSegmentRange() = withDownload { fixture ->
        val payload = payload(2 * 1024 * 1024)
        fixture.serve(payload, ignoresRange = true)

        val record = fixture.engine.download("id", fixture.url, fixture.directory, maxSegments = 2)

        assertCompleted(fixture, record, payload)
        assertFalse(record.supportsRange)
        assertTrue(fixture.store.getSegments("id").single().completed)
        assertEquals(listOf("bytes=0-1048575", "full"), fixture.getRequests.toList())
    }

    @Test
    fun restartsFromZeroWhenServerIgnoresPersistedRange() = withDownload { fixture ->
        val payload = payload(300 * 1024)
        val offset = 117 * 1024
        fixture.savePaused(ByteArray(payload.size), offset)
        fixture.serve(payload, ignoresRange = true)

        val record = fixture.engine.download("id", fixture.url, fixture.directory)

        assertCompleted(fixture, record, payload)
        assertEquals(listOf("bytes=$offset-${payload.lastIndex}", "full"), fixture.getRequests.toList())
    }

    @Test
    fun rejectsHtmlFromFullGetAfterServerIgnoresRange() = withDownload { fixture ->
        val payload = "Login required"
        fixture.server.enqueue(MockResponse().setHeader("Accept-Ranges", "bytes")
            .setHeader("Content-Length", payload.length))
        fixture.server.enqueue(MockResponse().setBody(payload))
        fixture.server.enqueue(MockResponse().setBody(payload).setHeader("Content-Type", "text/html"))

        try {
            fixture.engine.download("id", fixture.url, fixture.directory, fileName = "photo.jpg")
            fail("Expected HTML download to fail")
        } catch (failure: IOException) {
            assertTrue(failure.message.orEmpty().contains("HTML response"))
        }
        assertFalse(File(fixture.directory, "photo.jpg").exists())
    }
}
