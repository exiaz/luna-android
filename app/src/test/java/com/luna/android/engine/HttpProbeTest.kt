package com.luna.android.engine

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpProbeTest {
    @Test
    fun parseContentRangeHandlesStandardMissingPrefixAndWildcard() {
        assertEquals(ParsedContentRange(0L, 99L, 1000L), parseContentRange("bytes 0-99/1000"))
        assertEquals(ParsedContentRange(0L, 99L, 1000L), parseContentRange("0-99/1000"))
        assertEquals(ParsedContentRange(0L, 99L, null), parseContentRange("bytes 0-99/*"))
    }

    @Test
    fun parseContentRangeRejectsInvalidInputs() {
        assertNull(parseContentRange("bytes 100-50/1000"))
        assertNull(parseContentRange("bytes 0-1000/1000"))
        assertNull(parseContentRange("bytes -1-10/100"))
        assertNull(parseContentRange("malformed"))
        assertNull(parseContentRange("   "))
        assertNull(parseContentRange(null))
    }

    @Test
    fun probeParses206StandardAndMissingBytesPrefix() = runTest {
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.method == "HEAD") return MockResponse().setResponseCode(405)
                    return MockResponse()
                        .setResponseCode(206)
                        .setHeader("Content-Range", "0-0/512")
                        .setHeader("Content-Disposition", "attachment; filename*=UTF-8''hello%20world.mp4")
                        .setBody("a")
                }
            }
            server.start()
            val result = HttpProbe(OkHttpClient()).probe(server.url("/file").toString())
            assertEquals(512L, result.totalBytes)
            assertTrue(result.supportsRange)
            assertEquals("hello world.mp4", result.suggestedFileName)
        }
    }

    @Test
    fun probeHandles200FallbackAnd416ZeroAndMimeDisposition() = runTest {
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when (request.path) {
                        "/fallback" -> {
                            if (request.method == "HEAD") MockResponse().setResponseCode(404)
                            else MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Length", "2048")
                                .setHeader("Content-Disposition", "attachment; filename=\"=?UTF-8?B?dmlkZW8ubXA0?=\"")
                                .setBody("x".repeat(2048))
                        }
                        "/empty" -> {
                            if (request.method == "HEAD") MockResponse().setResponseCode(405)
                            else MockResponse()
                                .setResponseCode(416)
                                .setHeader("Content-Range", "bytes */0")
                        }
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
            server.start()
            val probe = HttpProbe(OkHttpClient())

            val fallback = probe.probe(server.url("/fallback").toString())
            assertEquals(2048L, fallback.totalBytes)
            assertFalse(fallback.supportsRange)
            assertEquals("video.mp4", fallback.suggestedFileName)

            val empty = probe.probe(server.url("/empty").toString())
            assertEquals(0L, empty.totalBytes)
            assertFalse(empty.supportsRange)
        }
    }
}
