package com.luna.android

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class RedirectGuardTest {
    private lateinit var origin: MockWebServer
    private lateinit var other: MockWebServer
    private val client = OkHttpClient.Builder().addNetworkInterceptor(instagramRedirectGuard).build()

    @Before
    fun start() {
        origin = MockWebServer().apply { start() }
        other = MockWebServer().apply { start() }
    }

    @After
    fun stop() {
        origin.shutdown()
        other.shutdown()
    }

    @Test
    fun cookieIsDroppedWhenRedirectLeavesTheSite() {
        origin.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "http://127.0.0.1:${other.port}/x"))
        other.enqueue(MockResponse().setBody("ok"))

        client.newCall(
            Request.Builder().url("http://localhost:${origin.port}/start").header("Cookie", "sessionid=secret").build(),
        ).execute().close()

        assertEquals("sessionid=secret", origin.takeRequest().getHeader("Cookie"))
        assertNull(other.takeRequest().getHeader("Cookie"))
    }

    @Test
    fun cookieIsKeptOnSameHostRedirect() {
        origin.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/next"))
        origin.enqueue(MockResponse().setBody("ok"))

        client.newCall(
            Request.Builder().url("http://localhost:${origin.port}/start").header("Cookie", "a=b").build(),
        ).execute().close()

        origin.takeRequest()
        assertEquals("a=b", origin.takeRequest().getHeader("Cookie"))
    }

    @Test
    fun siteKeyTreatsSubdomainsAsOneSiteAndIpsAsThemselves() {
        assertEquals(siteKey("api.x.com"), siteKey("x.com"))
        assertEquals(false, siteKey("scontent.cdninstagram.com") == siteKey("www.instagram.com"))
        assertEquals(false, siteKey("127.0.0.1") == siteKey("10.0.0.1"))
    }
}
