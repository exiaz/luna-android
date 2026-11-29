package com.luna.android.extractor

import com.luna.android.ui.components.extractAccountFromUrl
import com.luna.android.ui.components.isAvatarMediaUrl
import com.luna.android.ui.components.normalizeAuthor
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

    @Test
    fun parsesInstagramPublicProfileJsonWithoutLogin() {
        val json = """
            {
              "data": {
                "user": {
                  "profile_pic_url_hd": "https:\/\/scontent.cdninstagram.com\/v\/avatar_hd.jpg?a=1\u0026b=2",
                  "edge_owner_to_timeline_media": {
                    "edges": [
                      {
                        "node": {
                          "video_url": "https:\/\/scontent.cdninstagram.com\/v\/reel.mp4?x=1",
                          "display_url": "https:\/\/scontent.cdninstagram.com\/v\/thumb.jpg?x=1"
                        }
                      },
                      {
                        "node": {
                          "display_url": "https:\/\/scontent.cdninstagram.com\/v\/photo.webp?x=2"
                        }
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val extractor = Tier1SocialExtractor(OkHttpClient())
        val items = extractor.parseInstagramProfileJson(json)
        assertEquals(4, items.size)
        assertEquals("https://scontent.cdninstagram.com/v/avatar_hd.jpg?a=1&b=2", items[0].url)
        assertFalse(items[0].isVideo)
        assertTrue(items[1].isVideo)
        assertTrue(items[1].fileName.endsWith(".mp4"))
        assertEquals("https://scontent.cdninstagram.com/v/photo.webp?x=2", items[3].url)
    }

    @Test
    fun parsesInstagramEmbedHtmlAndFiltersStaticJunkAssets() {
        val html = """
            <html><head>
              <meta property="og:image" content="https://static.cdninstagram.com/rsrc.php/yQ/r/WJI0PrMp5z2.webp" />
            </head><body>
              <script>{"video_url":"https:\/\/scontent.cdninstagram.com\/v\/clip.mp4?k=1","display_url":"https:\/\/scontent.cdninstagram.com\/v\/cover.jpg?k=1"}</script>
            </body></html>
        """.trimIndent()

        val extractor = Tier1SocialExtractor(OkHttpClient())
        val items = extractor.parseInstagramEmbedHtml(html)
        assertEquals(2, items.size)
        assertTrue(items[0].isVideo)
        assertTrue(items[0].fileName.endsWith(".mp4"))
        assertFalse(items[1].isVideo)
        assertTrue(extractor.isStaticJunkAsset("https://static.cdninstagram.com/rsrc.php/yQ/r/WJI0PrMp5z2.webp"))
    }

    @Test
    fun parsesXSyndicationJsonAndSelectsHighestBitrateMp4() {
        val json = """
            {
              "video": {
                "variants": [
                  {"content_type":"application/x-mpegURL","url":"https://video.twimg.com/ext_tw_video/1/pl/a.m3u8"},
                  {"content_type":"video/mp4","bitrate":832000,"url":"https:\/\/video.twimg.com\/ext_tw_video\/1\/pu\/vid\/low.mp4"},
                  {"content_type":"video/mp4","bitrate":2176000,"url":"https:\/\/video.twimg.com\/ext_tw_video\/1\/pu\/vid\/hd.mp4"}
                ]
              }
            }
        """.trimIndent()

        val extractor = Tier1SocialExtractor(OkHttpClient())
        val items = extractor.parseXSyndicationJson(json)
        assertEquals(1, items.size)
        assertTrue(items.first().isVideo)
        assertEquals("https://video.twimg.com/ext_tw_video/1/pu/vid/hd.mp4", items.first().url)
        assertTrue(items.first().fileName.endsWith(".mp4"))
    }

    @Test
    fun identifiesGrabbableSocialUrlsAndIgnoresHomeFeeds() {
        assertFalse(UrlExtractor.isGrabbableSocialUrl("https://www.instagram.com/"))
        assertFalse(UrlExtractor.isGrabbableSocialUrl("https://www.instagram.com/explore/"))
        assertTrue(UrlExtractor.isGrabbableSocialUrl("https://www.instagram.com/p/C8xK9abc/"))
        assertTrue(UrlExtractor.isGrabbableSocialUrl("https://www.instagram.com/natgeo/p/C8xK9abc/"))
        assertTrue(UrlExtractor.isGrabbableSocialUrl("https://www.instagram.com/share/p/C8xK9abc/"))
        assertTrue(UrlExtractor.isGrabbableSocialUrl("https://www.instagram.com/natgeo/"))
    }

    @Test
    fun parsesInstagramTargetWithUsernamePrefixAndProfile() {
        val extractor = Tier1SocialExtractor(OkHttpClient())
        val userPost = extractor.parseInstagramTarget("https://www.instagram.com/natgeo/p/ABC123xyz/")
        assertEquals("ABC123xyz", userPost.shortcode)
        assertEquals("natgeo", userPost.authorHint)
        assertNull(userPost.profileUsername)

        val directReel = extractor.parseInstagramTarget("https://www.instagram.com/reel/XYZ987/")
        assertEquals("XYZ987", directReel.shortcode)
        assertNull(directReel.authorHint)

        val profile = extractor.parseInstagramTarget("https://www.instagram.com/natgeo/")
        assertNull(profile.shortcode)
        assertEquals("natgeo", profile.profileUsername)
    }

    @Test
    fun parsesInstagramEmbedMarkupAndExcludesAvatars() {
        val html = """
            <html><body>
              <img class="Avatar" src="https://scontent.cdninstagram.com/v/t51.82787-19/avatar.jpg" />
              <img class="EmbeddedMediaImage" src="https://scontent.cdninstagram.com/v/t51.2885-15/photo.jpg?a=1&amp;b=2" />
              <script>var x = "{\"display_url\":\"https:\/\/scontent.cdninstagram.com\/v\/t51.2885-15\/escaped.jpg?k=1\\u0026x=2\"}";</script>
            </body></html>
        """.trimIndent()

        val extractor = Tier1SocialExtractor(OkHttpClient())
        val items = extractor.parseInstagramEmbedHtml(html, authorHint = "natgeo")
        assertEquals(2, items.size)
        assertTrue(items.any { it.url == "https://scontent.cdninstagram.com/v/t51.2885-15/photo.jpg?a=1&b=2" })
        assertTrue(items.any { it.url == "https://scontent.cdninstagram.com/v/t51.2885-15/escaped.jpg?k=1&x=2" })
        assertFalse(items.any { it.url.contains("t51.82787-19") })
    }

    @Test
    fun snifferHelpersDetectAvatarsAndAccountHandles() {
        assertTrue(isAvatarMediaUrl("https://instagram.fsub8-2.fna.fbcdn.net/v/t51.82787-19/72525.jpg"))
        assertTrue(isAvatarMediaUrl("https://scontent.cdninstagram.com/v/photo.jpg", width = 150, height = 150))
        assertFalse(isAvatarMediaUrl("https://scontent.cdninstagram.com/v/t51.2885-15/photo.jpg", width = 1080, height = 1350))

        assertEquals("@natgeo", extractAccountFromUrl("https://www.instagram.com/natgeo/p/ABC123/"))
        assertNull(extractAccountFromUrl("https://www.instagram.com/p/ABC123/"))
        assertEquals("@luna.dev", normalizeAuthor("Luna.Dev"))
        assertNull(normalizeAuthor("explore"))
    }
}
