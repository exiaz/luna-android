package com.luna.android.engine

import java.io.File
import java.nio.file.Files
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.runBlocking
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

    private class Fixture(val directory: File, private val server: MockWebServer) {
        val url = server.url("/payload.bin").toString()
        val store = InMemoryDownloadStore()
        val engine = SegDownloadEngine(OkHttpClient(), store)
        val getRequests = ConcurrentLinkedQueue<String>()

        fun serve(payload: ByteArray, supportsRange: Boolean = true, etag: String = "\"v1\"") {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val response = MockResponse()
                        .setHeader("ETag", etag)
                        .setHeader("Accept-Ranges", if (supportsRange) "bytes" else "none")
                    if (request.method == "HEAD") return response.setHeader("Content-Length", payload.size)

                    val range = request.getHeader("Range")
                    getRequests.add(range ?: "full")
                    if (!supportsRange || range == null) return response.setBody(Buffer().write(payload))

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
}
