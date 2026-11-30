package com.luna.android.extractor

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Tier1HardeningTest {
    private val extractor = Tier1SocialExtractor(OkHttpClient())

    @Test
    fun unsafePathSegmentsAreDroppedFromInstagramTarget() {
        assertNull(extractor.parseInstagramTarget("https://www.instagram.com/p/AB%0D%0Ax/").shortcode)
        assertNull(extractor.parseInstagramTarget("https://www.instagram.com/p/AAAAAAAAAAAA/").shortcode)
        assertNull(extractor.parseInstagramTarget("https://www.instagram.com/bad%20name/").profileUsername)
        assertNull(extractor.parseInstagramTarget("https://www.instagram.com/%2e%2e/").profileUsername)
        assertNull(extractor.parseInstagramTarget("https://www.instagram.com/bad%20name/p/ABC123/").authorHint)
        val ok = extractor.parseInstagramTarget("https://www.instagram.com/nat.geo_1/p/ABC-123_x/")
        assertEquals("ABC-123_x", ok.shortcode)
        assertEquals("nat.geo_1", ok.authorHint)
    }

    @Test
    fun handleAndShortcodeValidators() {
        assertTrue(extractor.isSafeHandle("user.name-1_x"))
        assertFalse(extractor.isSafeHandle("a b"))
        assertFalse(extractor.isSafeHandle("a".repeat(65)))
        assertFalse(extractor.isSafeHandle(".."))
        assertTrue(extractor.isSafeShortcode("C7example01"))
        assertFalse(extractor.isSafeShortcode("C7example012"))
        assertFalse(extractor.isSafeShortcode("a.b"))
    }

    @Test
    fun badInputFailsInsteadOfThrowing() {
        assertTrue(extractor.fetchInstagramPublicPostPage("p", "bad code!").isEmpty())
        // Unbuildable base URL used to throw from Request.Builder().url(); now a plain failure.
        assertTrue(extractor.fetchInstagramPublicPostPage("p", "C7example01", baseUrl = "http://").isEmpty())
    }

    @Test
    fun hugeScriptlessBodyIsBoundedAndReturnsEmpty() {
        MockWebServer().use { server ->
            server.start()
            val body = Buffer().write(ByteArray(24 * 1024 * 1024) { 'a'.code.toByte() })
            server.enqueue(MockResponse().setResponseCode(200).setBody(body))
            val result = extractor.fetchInstagramPublicPostPage("p", "C7example01", baseUrl = server.url("/").toString())
            assertTrue(result.isEmpty())
        }
    }

    @Test
    fun tcoIsResolvedBeforeClassification() = runBlocking {
        val interceptor = Interceptor { chain ->
            val req = chain.request()
            // Simulate t.co redirecting to a direct file: the final request URL is what the extractor reads.
            Response.Builder()
                .request(req.newBuilder().url("https://cdn.example.com/file.bin").build())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("".toResponseBody())
                .build()
        }
        val tco = Tier1SocialExtractor(OkHttpClient.Builder().addInterceptor(interceptor).build())
        val media = tco.extract("https://t.co/abc123")
        assertEquals(1, media.size)
        assertEquals("https://cdn.example.com/file.bin", media.first().url)
    }

    @Test
    fun mobileXHostIsClassifiedAsX() {
        assertEquals(SocialPlatform.X, UrlExtractor.classifyPlatform("https://mobile.x.com/user/status/1"))
    }

    @Test
    fun instagramReelsFeedIsNotGrabbableButReelsPostIs() {
        assertFalse(UrlExtractor.isGrabbableSocialUrl("https://www.instagram.com/reels/"))
        assertTrue(UrlExtractor.isGrabbableSocialUrl("https://www.instagram.com/reels/ABC123xyz/"))
    }

    @Test
    fun junkMatchingIgnoresQueryString() {
        assertFalse(extractor.isStaticJunkAsset("https://cdn.example.com/photo.jpg?ref=emoji&x=1x1"))
        assertTrue(extractor.isStaticJunkAsset("https://cdn.example.com/emoji/smile.png"))
        assertTrue(extractor.isStaticJunkAsset("https://static.cdninstagram.com/rsrc.php/a.webp"))
    }

    @Test
    fun cdnHostCheckRequiresExactDomainOrSubdomain() {
        assertEquals("ig:abc", extractor.canonicalMediaKey("https://scontent.cdninstagram.com/v/p150x150/abc.jpg"))
        assertEquals("ig:abc", extractor.canonicalMediaKey("https://fbcdn.net/s320x320/abc.jpg"))
        val lookalike = "https://evilfbcdn.net.example.com/s320x320/abc.jpg"
        assertEquals(lookalike, extractor.canonicalMediaKey(lookalike))
    }
}
