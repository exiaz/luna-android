package com.luna.android.extractor

import com.luna.android.engine.DownloadSource
import com.luna.android.ui.components.DetectedMediaItem
import com.luna.android.ui.components.canonicalMediaKey
import com.luna.android.ui.components.extractAccountFromUrl
import com.luna.android.ui.components.isAvatarMediaUrl
import com.luna.android.ui.components.mediaQualityScore
import com.luna.android.ui.components.normalizeAuthor
import com.luna.android.ui.components.stripByteRangeParams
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
        assertEquals(1, items.size)
        assertTrue(items[0].isVideo)
        assertTrue(items[0].fileName.endsWith(".mp4"))
        assertEquals("https://scontent.cdninstagram.com/v/cover.jpg?k=1", items[0].thumbnailUrl)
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

    @Test
    fun convertsShortcodeToMediaIdAndParsesGqlAndMobileApiResponses() {
        val extractor = Tier1SocialExtractor(OkHttpClient())
        assertEquals("66", extractor.shortcodeToMediaId("BC"))
        assertTrue((extractor.shortcodeToMediaId("B0a1b2C3d4E")?.toBigIntegerOrNull() != null))

        val gqlVideo = """
            {"data":{"xdt_shortcode_media":{"__typename":"XDTGraphVideo","display_url":"https:\/\/scontent.cdninstagram.com\/v\/thumb.jpg","video_url":"https:\/\/scontent.cdninstagram.com\/v\/reel.mp4?k=1"}}}
        """.trimIndent()
        val videoItems = extractor.parseInstagramGqlJson(gqlVideo, "aespa_official")
        assertEquals(1, videoItems.size)
        assertTrue(videoItems[0].isVideo)
        assertEquals("https://scontent.cdninstagram.com/v/reel.mp4?k=1", videoItems[0].url)
        assertTrue(videoItems[0].videoVariants.isEmpty())

        val gqlCarousel = """
            {"data":{"xdt_shortcode_media":{"edge_sidecar_to_children":{"edges":[
              {"node":{"display_url":"https:\/\/scontent.cdninstagram.com\/v\/slide1.jpg"}},
              {"node":{"display_url":"https:\/\/scontent.cdninstagram.com\/v\/slide2_thumb.jpg","video_url":"https:\/\/scontent.cdninstagram.com\/v\/slide2.mp4"}}
            ]}}}}
        """.trimIndent()
        val carouselItems = extractor.parseInstagramGqlJson(gqlCarousel)
        assertEquals(2, carouselItems.size)
        assertFalse(carouselItems[0].isVideo)
        assertTrue(carouselItems[1].isVideo)

        val mobileInfo = """
            {"items":[{"video_versions":[{"url":"https:\/\/scontent.cdninstagram.com\/v\/low.mp4","width":360,"height":640},{"url":"https:\/\/scontent.cdninstagram.com\/v\/hd.mp4","width":1080,"height":1920}],"image_versions2":{"candidates":[{"url":"https:\/\/scontent.cdninstagram.com\/v\/poster.jpg","width":640,"height":640}]}}]}
        """.trimIndent()
        val mobileItems = extractor.parseInstagramMediaInfoJson(mobileInfo)
        assertEquals(1, mobileItems.size)
        assertTrue(mobileItems[0].isVideo)
        assertEquals("https://scontent.cdninstagram.com/v/hd.mp4", mobileItems[0].url)
        assertEquals(1080, mobileItems[0].width)
    }

    @Test
    fun selectsHighestResMediaAndNeverFallsBackToThumbnailForVideos() {
        val extractor = Tier1SocialExtractor(OkHttpClient())

        val gqlPhoto = """
            {"data":{"xdt_shortcode_media":{"__typename":"XDTGraphImage","owner":{"username":"natgeo"},"display_url":"https:\/\/scontent.cdninstagram.com\/v\/small.jpg","display_resources":[{"src":"https:\/\/scontent.cdninstagram.com\/v\/s640.jpg","config_width":640,"config_height":640},{"src":"https:\/\/scontent.cdninstagram.com\/v\/hd1080.jpg","config_width":1080,"config_height":1350}]}}}
        """.trimIndent()
        val photoItems = extractor.parseInstagramGqlJson(gqlPhoto)
        assertEquals(1, photoItems.size)
        assertFalse(photoItems[0].isVideo)
        assertEquals("https://scontent.cdninstagram.com/v/hd1080.jpg", photoItems[0].url)
        assertEquals("natgeo", photoItems[0].author)

        val videoPosterOnlyEmbed = """
            <html><body>
              <script>{"is_video":true}</script>
              <img class="EmbeddedMediaImage" src="https://scontent.cdninstagram.com/v/t51.2885-15/thumb.jpg" />
            </body></html>
        """.trimIndent()
        val blockedThumb = extractor.parseInstagramEmbedHtml(videoPosterOnlyEmbed)
        assertTrue(blockedThumb.isEmpty())

        val reorderedCarousel = """
            {"items":[{"carousel_media":[
              {"image_versions2":{"candidates":[{"url":"https:\/\/scontent.cdninstagram.com\/v\/slide1_hd.jpg","width":1080,"height":1350}]},"media_type":1},
              {"video_versions":[{"url":"https:\/\/scontent.cdninstagram.com\/v\/slide2_hd.mp4","width":1080,"height":1920}],"image_versions2":{"candidates":[{"url":"https:\/\/scontent.cdninstagram.com\/v\/slide2_thumb.jpg","width":640,"height":640}]},"media_type":2}
            ]}]}
        """.trimIndent()
        val carouselItems = extractor.parseInstagramGqlJson(reorderedCarousel)
        assertEquals(2, carouselItems.size)
        assertFalse(carouselItems[0].isVideo)
        assertEquals("https://scontent.cdninstagram.com/v/slide1_hd.jpg", carouselItems[0].url)
        assertTrue(carouselItems[1].isVideo)
        assertEquals("https://scontent.cdninstagram.com/v/slide2_hd.mp4", carouselItems[1].url)
    }

    @Test
    fun parsesInstagramSjsHtmlWithIfNotGatedAndSkipsCroppedCandidates() {
        val extractor = Tier1SocialExtractor(OkHttpClient())
        // shortcode "BC" -> mediaId = "66"
        val html = """
            <html><head></head><body>
              <script data-sjs>{"require":[["ScheduledServerJS","handle",null,[{"if_not_gated_logged_out":{"pk":"66","user":{"username":"luna_creator"},"carousel_media":[
                {"image_versions2":{"candidates":[
                  {"url":"https:\/\/scontent.cdninstagram.com\/v\/t51.2885-15\/pic1_crop.jpg?stp=c0.180.1440.1440a_dst-jpg_e35_s640x640","width":640,"height":640},
                  {"url":"https:\/\/scontent.cdninstagram.com\/v\/t51.2885-15\/pic1_640.jpg","width":640,"height":800},
                  {"url":"https:\/\/scontent.cdninstagram.com\/v\/t51.2885-15\/pic1_orig.jpg"}
                ]}},
                {"video_versions":[
                  {"url":"https:\/\/scontent.cdninstagram.com\/v\/reel_low.mp4","width":480,"height":854},
                  {"url":"https:\/\/scontent.cdninstagram.com\/v\/reel_hd.mp4","width":1080,"height":1920}
                ],"image_versions2":{"candidates":[
                  {"url":"https:\/\/scontent.cdninstagram.com\/v\/reel_thumb.jpg","width":640,"height":1137}
                ]}}
              ]}}]]]}</script>
            </body></html>
        """.trimIndent()

        val items = extractor.parseInstagramSjsHtml(html, shortcode = "BC")
        assertEquals(2, items.size)
        assertFalse(items[0].isVideo)
        // A candidate with no size info is the un-resized original and outranks the sized 640x800 one.
        assertEquals("https://scontent.cdninstagram.com/v/t51.2885-15/pic1_orig.jpg", items[0].url)
        assertEquals("https://scontent.cdninstagram.com/v/t51.2885-15/pic1_640.jpg", items[0].thumbnailUrl)
        assertEquals("luna_creator", items[0].author)
        assertTrue(items[1].isVideo)
        assertEquals("https://scontent.cdninstagram.com/v/reel_hd.mp4", items[1].url)
        assertEquals("https://scontent.cdninstagram.com/v/reel_thumb.jpg", items[1].thumbnailUrl)
    }

    @Test
    fun normalizesTwitterImageToOrigAndSnifferDeduplicatesByCanonicalKey() {
        val extractor = Tier1SocialExtractor(OkHttpClient())
        assertEquals(
            "https://pbs.twimg.com/media/AbCdEfG.jpg?format=jpg&name=orig",
            extractor.normalizeTwitterImageUrl("https://pbs.twimg.com/media/AbCdEfG.jpg?format=jpg&name=small"),
        )
        assertEquals(
            "https://pbs.twimg.com/media/AbCdEfG.jpg?name=orig",
            extractor.normalizeTwitterImageUrl("https://pbs.twimg.com/media/AbCdEfG.jpg"),
        )

        val lowUrl = "https://scontent.cdninstagram.com/v/t51.2885-15/s640x640/12345_n.jpg?stp=c0.100.640.640a"
        val hdUrl = "https://scontent.cdninstagram.com/v/t51.2885-15/12345_n.jpg"
        assertEquals(canonicalMediaKey(lowUrl), canonicalMediaKey(hdUrl))

        val lowItem = DetectedMediaItem(url = lowUrl, width = 640, height = 640, fromApi = false)
        val hdItem = DetectedMediaItem(url = hdUrl, width = 1080, height = 1350, fromApi = true)
        assertTrue(mediaQualityScore(hdItem) > mediaQualityScore(lowItem))

        assertEquals(
            "https://video.cdninstagram.com/v/clip.mp4?efg=123",
            stripByteRangeParams("https://video.cdninstagram.com/v/clip.mp4?efg=123&bytestart=0&byteend=65535"),
        )
        assertNull(stripByteRangeParams("https://video.cdninstagram.com/v/audio_init.mp4?bytestart=0&byteend=999"))
    }

    @Test
    fun detectsCroppedInstagramUrlsAndPrefersFullRes() {
        val extractor = Tier1SocialExtractor(okhttp3.OkHttpClient())
        assertTrue(extractor.isCroppedThumbnailUrl("https://scontent.cdninstagram.com/v/t51/123.jpg?stp=c0.180.1080.1080a_dst-jpg_e35"))
        assertTrue(extractor.isCroppedThumbnailUrl("https://scontent.cdninstagram.com/v/t51/123.jpg?stp=dst-jpg_e35_c0.180.1080.1080a"))
        assertTrue(extractor.isCroppedThumbnailUrl("https://scontent.cdninstagram.com/v/t51/123.jpg?stp%3Dc0.180.1080.1080a"))
        assertTrue(extractor.isCroppedThumbnailUrl("https://scontent.cdninstagram.com/v/t51.29350-15/c0.180.1440.1440a/123.jpg"))
        assertFalse(extractor.isCroppedThumbnailUrl("https://scontent.cdninstagram.com/v/t51.29350-15/123_n.jpg?stp=dst-jpg_e35_p1080x1080"))

        val gqlJson = """
            {
              "data": {
                "xdt_shortcode_media": {
                  "image_versions2": {
                    "candidates": [
                      {"url": "https://cdn.example.com/v/c0.180.1440.1440a/thumb.jpg"},
                      {"url": "https://cdn.example.com/v/full.jpg", "width": 1080, "height": 1350}
                    ]
                  }
                }
              }
            }
        """.trimIndent()
        val media = extractor.parseInstagramGqlJson(gqlJson)
        assertEquals(1, media.size)
        assertEquals("https://cdn.example.com/v/full.jpg", media.first().url)
    }

    @Test
    fun parseInstagramSjsHtmlPrefersFullCarouselOverSinglePreviewStub() {
        val extractor = Tier1SocialExtractor(okhttp3.OkHttpClient())
        val shortcode = "C7example01"
        val mediaId = extractor.shortcodeToMediaId(shortcode)!!
        val html = """
            <html><body>
            <script type="application/json" data-sjs>{"media":{"pk":"$mediaId","image_versions2":{"candidates":[{"url":"https://cdn.example.com/cover.jpg","width":1080,"height":1080}]}}}</script>
            <script type="application/json" data-sjs>{"require":[["Polaris","init",[],{"item":{"id":"${mediaId}_99999","carousel_media":[
              {"image_versions2":{"candidates":[{"url":"https://cdn.example.com/slide1.jpg","width":1080,"height":1350}]}},
              {"image_versions2":{"candidates":[{"url":"https://cdn.example.com/slide2.jpg","width":1080,"height":1350}]}},
              {"image_versions2":{"candidates":[{"url":"https://cdn.example.com/slide3.jpg","width":1080,"height":1350}]}}
            ]}}]]}</script>
            </body></html>
        """.trimIndent()
        val media = extractor.parseInstagramSjsHtml(html, shortcode)
        assertEquals(3, media.size)
        assertEquals("https://cdn.example.com/slide1.jpg", media[0].url)
        assertEquals("https://cdn.example.com/slide2.jpg", media[1].url)
        assertEquals("https://cdn.example.com/slide3.jpg", media[2].url)
    }

    @Test
    fun parseInstagramEmbedHtmlDecodesDoubleEscapedContextJsonCarousel() {
        val extractor = Tier1SocialExtractor(okhttp3.OkHttpClient())
        val innerJson = """
            {
              "shortcode_media": {
                "owner": {"username": "f1"},
                "edge_sidecar_to_children": {
                  "edges": [
                    {"node": {"display_resources": [
                      {"src": "https://cdn.example.com/e1.jpg", "config_width": 1080, "config_height": 1350},
                      {"src": "https://cdn.example.com/e1_small.jpg", "config_width": 150, "config_height": 188}
                    ]}},
                    {"node": {"display_resources": [{"src": "https://cdn.example.com/e2.jpg", "config_width": 1080, "config_height": 1350}]}},
                    {"node": {"display_resources": [{"src": "https://cdn.example.com/e3.jpg", "config_width": 1080, "config_height": 1350}]}}
                  ]
                }
              }
            }
        """.trimIndent().replace("\n", "")
        val escaped = org.json.JSONObject.quote(innerJson)
        val html = """<html><body><script>"contextJSON":$escaped</script></body></html>"""
        val media = extractor.parseInstagramEmbedHtml(html)
        assertEquals(3, media.size)
        assertEquals("https://cdn.example.com/e1.jpg", media[0].url)
        assertEquals("https://cdn.example.com/e1_small.jpg", media[0].thumbnailUrl)
        assertEquals("https://cdn.example.com/e2.jpg", media[1].url)
        assertEquals(media[1].url, media[1].thumbnailUrl)
        assertEquals("https://cdn.example.com/e3.jpg", media[2].url)
        assertEquals(1080, media[0].width)
        assertEquals("f1", media[0].author)
    }

    @Test
    fun resolveRedirectUrlWithGooglebotFollowsShareLinkRedirect() {
        val extractor = Tier1SocialExtractor(okhttp3.OkHttpClient())
        okhttp3.mockwebserver.MockWebServer().use { server ->
            server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
                override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): okhttp3.mockwebserver.MockResponse {
                    val ua = request.getHeader("User-Agent").orEmpty()
                    return if (request.path == "/share/FGK0bnnyb" && ua.contains("Googlebot")) {
                        okhttp3.mockwebserver.MockResponse()
                            .setResponseCode(302)
                            .setHeader("Location", server.url("/p/DgUoA-NFB1K/").toString())
                    } else {
                        okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody("<html></html>")
                    }
                }
            }
            server.start()
            val shareUrl = server.url("/share/FGK0bnnyb").toString()
            assertEquals(shareUrl, extractor.resolveRedirectUrl(shareUrl))
            assertEquals(
                server.url("/p/DgUoA-NFB1K/").toString(),
                extractor.resolveRedirectUrl(shareUrl, userAgent = "Googlebot/2.1 (+http://www.google.com/bot.html)"),
            )
        }
    }

    @Test
    fun parseInstagramSjsHtmlDeduplicatesDuplicateAssetUrlsAcrossSlides() {
        val extractor = Tier1SocialExtractor(okhttp3.OkHttpClient())
        val shortcode = "C7example02"
        val mediaId = extractor.shortcodeToMediaId(shortcode)!!
        val html = """
            <html><body>
            <script type="application/json" data-sjs>{"item":{"pk":"$mediaId","carousel_media":[
              {"pk":"1001","image_versions2":{"candidates":[{"url":"https://scontent.cdninstagram.com/v/t51.29350-15/999_n.jpg?stp=dst-jpg_e35_p1080x1080&oe=AAA","width":1080,"height":1350}]}},
              {"image_versions2":{"candidates":[{"url":"https://scontent.cdninstagram.com/v/t51.29350-15/999_n.jpg?stp=dst-jpg_e35_p720x720&oe=BBB","width":720,"height":900}]}},
              {"pk":"1002","image_versions2":{"candidates":[{"url":"https://scontent.cdninstagram.com/v/t51.29350-15/888_n.jpg?oe=CCC","width":1080,"height":1350}]}}
            ]}}</script>
            </body></html>
        """.trimIndent()
        val media = extractor.parseInstagramSjsHtml(html, shortcode)
        assertEquals(2, media.size)
        assertTrue(media[0].url.contains("999_n.jpg"))
        assertTrue(media[1].url.contains("888_n.jpg"))
    }

    @Test
    fun classifiesAndExtractsYouTubeAndTikTok() {
        assertEquals(SocialPlatform.YOUTUBE, UrlExtractor.classifyPlatform("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(SocialPlatform.YOUTUBE, UrlExtractor.classifyPlatform("https://youtu.be/dQw4w9WgXcQ"))
        assertEquals(SocialPlatform.TIKTOK, UrlExtractor.classifyPlatform("https://vm.tiktok.com/ZM8xyz123/"))
        assertTrue(UrlExtractor.isGrabbableSocialUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(UrlExtractor.isGrabbableSocialUrl("https://www.youtube.com/shorts/dQw4w9WgXcQ"))
        assertFalse(UrlExtractor.isGrabbableSocialUrl("https://www.youtube.com/feed/subscriptions"))

        val extractor = Tier1SocialExtractor(okhttp3.OkHttpClient())
        assertEquals("dQw4w9WgXcQ", extractor.extractYouTubeVideoId("https://youtu.be/dQw4w9WgXcQ?si=abc"))
        assertEquals("dQw4w9WgXcQ", extractor.extractYouTubeVideoId("https://www.youtube.com/shorts/dQw4w9WgXcQ"))

        val ytJson = """
            {
              "playabilityStatus": {"status": "OK"},
              "videoDetails": {
                "videoId": "dQw4w9WgXcQ",
                "title": "Sample Video",
                "author": "LunaChannel",
                "thumbnail": {"thumbnails": [{"url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", "width": 480}]}
              },
              "streamingData": {
                "formats": [
                  {"url": "https://rr1.googlevideo.com/videoplayback?itag=18", "mimeType": "video/mp4; codecs=\"avc1.42001E\"", "width": 640, "height": 360}
                ],
                "adaptiveFormats": [
                  {"url": "https://rr1.googlevideo.com/videoplayback?itag=140", "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "bitrate": 128000}
                ]
              }
            }
        """.trimIndent()
        val ytMedia = extractor.parseYouTubePlayerJson(ytJson)
        assertEquals(2, ytMedia.size)
        assertTrue(ytMedia[0].isVideo)
        assertEquals("Sample_Video_360p.mp4", ytMedia[0].fileName)
        assertEquals("Sample_Video_audio.m4a", ytMedia[1].fileName)

        val ttHtml = """
            <html><body>
            <script id="__UNIVERSAL_DATA_FOR_REHYDRATION__" type="application/json">
            {"__DEFAULT_SCOPE__":{"webapp.video-detail":{"itemInfo":{"itemStruct":{
              "author":{"uniqueId":"tt_creator"},
              "imagePost":{"images":[
                {"imageURL":{"urlList":["https://p16.tiktokcdn.com/slide1.jpeg"]}},
                {"imageURL":{"urlList":["https://p16.tiktokcdn.com/slide2.jpeg"]}}
              ]}
            }}}}}
            </script>
            </body></html>
        """.trimIndent()
        val ttMedia = extractor.parseTikTokUniversalHtml(ttHtml)
        assertEquals(2, ttMedia.size)
        assertEquals("tt_creator", ttMedia[0].author)
        assertEquals("https://p16.tiktokcdn.com/slide1.jpeg", ttMedia[0].url)

        val tikwmVideoJson = """
            {"code":0,"msg":"success","data":{
              "id":"7647168976966995221",
              "author":{"unique_id":"_oyanemsi"},
              "cover":"https://p19-common-sign.tiktokcdn-us.com/cover.jpeg",
              "play":"https://v16m.tiktokcdn-us.com/sd.mp4",
              "hdplay":"https://v16-notes.tiktokcdn-us.com/hd.mp4"
            }}
        """.trimIndent()
        val tikwmVideo = extractor.parseTikTokTikwmJson(tikwmVideoJson).single()
        assertTrue(tikwmVideo.isVideo)
        assertEquals("https://v16-notes.tiktokcdn-us.com/hd.mp4", tikwmVideo.url)
        assertEquals("_oyanemsi", tikwmVideo.author)
        assertTrue(tikwmVideo.fileName.endsWith(".mp4"))

        val tikwmSlidesJson = """
            {"code":0,"msg":"success","data":{
              "id":"7647000000000000001",
              "author":{"unique_id":"slides_user"},
              "images":["https://p16.tiktokcdn.com/a.jpeg","https://p16.tiktokcdn.com/b.jpeg"]
            }}
        """.trimIndent()
        val tikwmSlides = extractor.parseTikTokTikwmJson(tikwmSlidesJson)
        assertEquals(2, tikwmSlides.size)
        assertFalse(tikwmSlides[0].isVideo)
        assertEquals("https://p16.tiktokcdn.com/a.jpeg", tikwmSlides[0].url)
    }

    @Test
    fun parseInstagramSjsHtmlPrefersSizeLessOriginalOverSizedVariant() {
        val extractor = Tier1SocialExtractor(OkHttpClient())
        val shortcode = "C7example03"
        val mediaId = extractor.shortcodeToMediaId(shortcode)!!
        val html = """
            <html><body>
            <script type="application/json" data-sjs>{"media":{"pk":"$mediaId","image_versions2":{"candidates":[
              {"url":"https://cdn.example.com/unknown.jpg"},
              {"url":"https://cdn.example.com/full.jpg","width":1080,"height":1350}
            ]}}}</script>
            </body></html>
        """.trimIndent()

        val photo = extractor.parseInstagramSjsHtml(html, shortcode).single()
        assertEquals("https://cdn.example.com/unknown.jpg", photo.url)
    }

    @Test
    fun parseInstagramSjsHtmlPrefersHighestResolutionVideo() {
        val extractor = Tier1SocialExtractor(OkHttpClient())
        val shortcode = "C7example04"
        val mediaId = extractor.shortcodeToMediaId(shortcode)!!
        val html = """
            <html><body>
            <script type="application/json" data-sjs>{"media":{"pk":"$mediaId","video_versions":[
              {"url":"https://cdn.example.com/clip.mp4?quality=low","width":360,"height":640,"file_size":125000},
              {"url":"https://cdn.example.com/clip.mp4?quality=high","width":1080,"height":1920},
              {"url":"https://cdn.example.com/mirror.mp4","width":360,"height":640}
            ],"image_versions2":{"candidates":[
              {"url":"https://cdn.example.com/poster.jpg","width":640,"height":640}
            ]}}}</script>
            </body></html>
        """.trimIndent()

        val video = extractor.parseInstagramSjsHtml(html, shortcode).single()
        assertEquals("https://cdn.example.com/clip.mp4?quality=high", video.url)
        assertTrue(video.isVideo)
        assertEquals(listOf(1080, 360), video.videoVariants.map { it.width })
        assertEquals(video.url, video.videoVariants.first().url)
        assertEquals("https://cdn.example.com/clip.mp4?quality=low", video.videoVariants.last().url)
        assertEquals(125000L, video.videoVariants.last().sizeBytes)
    }

    @Test
    fun socialFileNamesUseAuthorAndCaptionAndStayStable() {
        val extractor = Tier1SocialExtractor(OkHttpClient())
        fun name(url: String, caption: String) = extractor.parseInstagramMediaInfoJson(
            """{"items":[{"user":{"username":"dapur.ibu"},"caption":{"text":"$caption"},
              "video_versions":[{"url":"$url","width":720,"height":1280}]}]}""",
        ).single().fileName

        val first = name("https://a.cdninstagram.com/v/AQMsBUN.mp4?sig=1", "Ayam geprek: resep #1 / pedas")
        assertTrue(first, first.matches(Regex("ig_dapur\\.ibu - Ayam geprek resep 1 pedas_[a-z0-9]+\\.mp4")))
        // A refreshed signature is the same asset; another asset with the same caption is not.
        assertEquals(first, name("https://b.cdninstagram.com/v/AQMsBUN.mp4?sig=2", "Ayam geprek: resep #1 / pedas"))
        assertTrue(first != name("https://a.cdninstagram.com/v/AQNIwgy.mp4?sig=1", "Ayam geprek: resep #1 / pedas"))

        assertEquals("tiktok_a", captionedPrefix("tiktok_a", null))
        assertEquals("tiktok_a", captionedPrefix("tiktok_a", " \u2764\uFE0F/.. "))
        assertTrue(captionedPrefix("x", "kata ".repeat(40)).length <= 52)
    }

    @Test
    fun refreshMatchesTheSameCarouselAssetAndVideoResolution() {
        val extractor = Tier1SocialExtractor(OkHttpClient())
        val source = DownloadSource("https://www.instagram.com/p/ABC/", 360, 640, true)
        val old = "https://one.cdninstagram.com/v/slide.mp4?old"
        val hd = VideoVariant("https://two.cdninstagram.com/v/slide.mp4?hd", "slide.mp4", 1080, 1920)
        val sd = VideoVariant("https://two.cdninstagram.com/v/slide.mp4?sd", "slide.mp4", 360, 640)
        val item = ExtractedMedia(hd.url, hd.fileName, true, videoVariants = listOf(hd, sd))
        val other = ExtractedMedia("https://two.cdninstagram.com/v/other.mp4", "other.mp4", true, width = 360, height = 640)

        assertEquals(sd.url, extractor.matchRefreshedMedia(source, old, listOf(other, item)))
        assertNull(extractor.matchRefreshedMedia(source, old, listOf(other, item.copy(videoVariants = listOf(hd)))))
    }
}
