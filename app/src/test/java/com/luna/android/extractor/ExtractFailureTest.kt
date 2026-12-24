package com.luna.android.extractor

import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExtractFailureTest {
    private fun extractor(reply: (String) -> Pair<Int, String>) = Tier1SocialExtractor(
        OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val (code, body) = reply(chain.request().url.toString())
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("x")
                .body(body.toResponseBody())
                .build()
        }).build(),
    )

    private val post = "https://www.pinterest.com/pin/1/"

    private fun failureFor(code: Int) = runBlocking { extractor { code to "" }.extractResult(post).failure }

    @Test
    fun certainFailuresAreReported() = runBlocking {
        assertEquals(ExtractFailure.RATE_LIMITED, failureFor(429))
        assertEquals(ExtractFailure.LOGIN_REQUIRED, failureFor(401))
        assertEquals(ExtractFailure.LOGIN_REQUIRED, failureFor(403))
        val offline = extractor { throw IOException("offline") }
        assertEquals(ExtractFailure.NETWORK, offline.extractResult(post).failure)
        assertNull(failureFor(404))
        assertNull(failureFor(200))
    }

    @Test
    fun mixedEvidenceStaysGeneric() {
        assertNull(classifyFailure(emptyList()))
        assertNull(classifyFailure(listOf(null, 404)))
        assertNull(classifyFailure(listOf(403, 200)))
        assertEquals(ExtractFailure.LOGIN_REQUIRED, classifyFailure(listOf(null, 403)))
        assertEquals(ExtractFailure.RATE_LIMITED, classifyFailure(listOf(200, 429)))
    }

    @Test
    fun foundMediaHasNoFailure() = runBlocking {
        val html = """<meta property="og:video" content="https://cdn.example.com/a.mp4" />"""
        val result = extractor { 200 to html }.extractResult(post)
        assertEquals(1, result.media.size)
        assertNull(result.failure)
    }

    @Test
    fun concurrentCallsKeepTheirOwnOutcomes() = runBlocking {
        // Both requests are in flight together before either one is answered.
        val bothStarted = CountDownLatch(2)
        val shared = extractor { url ->
            bothStarted.countDown()
            bothStarted.await(5, TimeUnit.SECONDS)
            (if ("/pin/1/" in url) 429 else 403) to ""
        }
        val limited = async { shared.extractResult(post) }
        val gated = async { shared.extractResult("https://www.pinterest.com/pin/2/") }
        assertEquals(ExtractFailure.RATE_LIMITED, limited.await().failure)
        assertEquals(ExtractFailure.LOGIN_REQUIRED, gated.await().failure)
    }
}
