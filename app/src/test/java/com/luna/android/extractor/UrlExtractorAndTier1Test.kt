package com.luna.android.extractor

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlExtractorAndTier1Test {

    @Test
    fun extractsFirstHttpUrlFromNoisyShareText() {
        val raw = "Check out this Reel! https://www.instagram.com/reel/ABC123/?igsh=xyz, amazing!"
        assertEquals("https://www.instagram.com/reel/ABC123/?igsh=xyz", UrlExtractor.extractFirstHttpUrl(raw))
        assertNull(UrlExtractor.extractFirstHttpUrl("no link here"))
    }

    @Test
    fun classifiesSocialPlatformsAndDirectUrls() {
        assertEquals(SocialPlatform.INSTAGRAM, UrlExtractor.classifyPlatform("https://www.instagram.com/p/123/"))
        assertEquals(SocialPlatform.TIKTOK, UrlExtractor.classifyPlatform("https://vt.tiktok.com/ZS123/"))
        assertEquals(SocialPlatform.X, UrlExtractor.classifyPlatform("https://x.com/user/status/123"))
        assertEquals(SocialPlatform.DIRECT, UrlExtractor.classifyPlatform("https://releases.ubuntu.com/24.04/ubuntu.iso"))
    }

    @Test
    fun tier1ExtractorParsesOgVideoAndDecodesEntities() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val html = """
                <html><head>
                  <meta property="og:video:secure_url" content="https://cdn.example.com/reel.mp4?a=1&amp;b=2" />
                  <meta property="og:image" content="https://cdn.example.com/thumb.jpg" />
                </head></html>
            """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody(html))

            val extractor = Tier1SocialExtractor(OkHttpClient())
            val parsed = extractor.parseMetaMedia(html, SocialPlatform.INSTAGRAM)
            assertEquals(1, parsed.size)
            assertTrue(parsed.first().isVideo)
            assertEquals("https://cdn.example.com/reel.mp4?a=1&b=2", parsed.first().url)

            val direct = extractor.extract("https://cdn.example.com/file.bin")
            assertEquals(1, direct.size)
            assertFalse(direct.first().isVideo)
        }
    }
}
