package com.luna.android.extractor

import java.net.URI
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class ExtractedMedia(
    val url: String,
    val fileName: String,
    val isVideo: Boolean,
)

internal data class InstagramTarget(
    val shortcode: String? = null,
    val authorHint: String? = null,
    val profileUsername: String? = null,
)

class Tier1SocialExtractor(
    private val client: OkHttpClient,
    private val cookieProvider: (String) -> String? = { null },
) {
    suspend fun extract(url: String): List<ExtractedMedia> = withContext(Dispatchers.IO) {
        val platform = UrlExtractor.classifyPlatform(url)
        if (platform == SocialPlatform.DIRECT) {
            return@withContext listOf(ExtractedMedia(url, guessFileName(url, isVideo = false), isVideo = false))
        }

        val extracted = when (platform) {
            SocialPlatform.INSTAGRAM -> extractInstagramPublic(url)
            SocialPlatform.X -> extractXPublic(url)
            SocialPlatform.TIKTOK -> extractTikTokPublic(url)
            else -> extractGenericSocialPublic(url, platform)
        }

        extracted.filterNot { isStaticJunkAsset(it.url) }
    }

    private fun extractInstagramPublic(url: String): List<ExtractedMedia> {
        val initialUri = runCatching { URI(url) }.getOrNull()
        val initialHost = initialUri?.host.orEmpty().lowercase(Locale.ROOT).removePrefix("www.")
        val initialFirst = initialUri?.path?.split('/')?.firstOrNull { it.isNotBlank() }?.lowercase(Locale.ROOT)
        val resolvedUrl = if (initialHost == "instagr.am" || initialFirst == "share") {
            resolveRedirectUrl(url)
        } else {
            url
        }

        val target = parseInstagramTarget(resolvedUrl)
        val shortcode = target.shortcode
        if (!shortcode.isNullOrBlank()) {
            val canonicalPostUrl = "https://www.instagram.com/p/$shortcode/"
            val embedUrl = "https://www.instagram.com/p/$shortcode/embed/captioned/"
            val embedHtml = fetchText(embedUrl, userAgent = DESKTOP_UA)
            if (embedHtml.isNotBlank()) {
                val fromEmbed = parseInstagramEmbedHtml(embedHtml, target.authorHint)
                if (fromEmbed.isNotEmpty()) return fromEmbed
            }

            val crawlerHtml = fetchText(canonicalPostUrl, userAgent = CRAWLER_UA)
            if (crawlerHtml.isNotBlank()) {
                val fromCrawler = parseMetaMedia(crawlerHtml, SocialPlatform.INSTAGRAM)
                if (fromCrawler.isNotEmpty()) return fromCrawler
            }

            if (!cookieProvider(canonicalPostUrl).isNullOrBlank()) {
                val apiJson = fetchText(
                    url = "https://www.instagram.com/p/$shortcode/?__a=1&__d=dis",
                    userAgent = DESKTOP_UA,
                    includeCookies = true,
                    extraHeaders = mapOf(
                        "x-ig-app-id" to "936619743392459",
                        "X-Requested-With" to "XMLHttpRequest",
                        "Referer" to canonicalPostUrl,
                        "Accept" to "application/json, text/plain, */*",
                    ),
                )
                if (apiJson.isNotBlank()) {
                    val fromApi = parseInstagramEmbedHtml(apiJson, target.authorHint)
                    if (fromApi.isNotEmpty()) return fromApi
                }
                val authedHtml = fetchText(canonicalPostUrl, userAgent = DESKTOP_UA, includeCookies = true)
                if (authedHtml.isNotBlank()) {
                    val fromAuthed = parseInstagramEmbedHtml(authedHtml, target.authorHint)
                    if (fromAuthed.isNotEmpty()) return fromAuthed
                }
            }

            val pageHtml = fetchText(canonicalPostUrl, userAgent = DESKTOP_UA)
            if (pageHtml.isNotBlank()) {
                val fromMeta = parseMetaMedia(pageHtml, SocialPlatform.INSTAGRAM)
                if (fromMeta.isNotEmpty()) return fromMeta
            }
            return emptyList()
        }

        val username = target.profileUsername
        if (!username.isNullOrBlank()) {
            val apiUrl = "https://www.instagram.com/api/v1/users/web_profile_info/?username=$username"
            val apiJson = fetchText(
                url = apiUrl,
                userAgent = DESKTOP_UA,
                includeCookies = true,
                extraHeaders = mapOf(
                    "x-ig-app-id" to "936619743392459",
                    "X-Requested-With" to "XMLHttpRequest",
                    "Referer" to "https://www.instagram.com/$username/",
                    "Accept" to "application/json, text/plain, */*",
                ),
            )
            if (apiJson.isNotBlank()) {
                val fromApi = parseInstagramProfileJson(apiJson)
                if (fromApi.isNotEmpty()) return fromApi
            }

            val crawlerHtml = fetchText("https://www.instagram.com/$username/", userAgent = CRAWLER_UA)
            if (crawlerHtml.isNotBlank()) {
                val fromCrawler = parseMetaMedia(crawlerHtml, SocialPlatform.INSTAGRAM)
                if (fromCrawler.isNotEmpty()) return fromCrawler
            }

            val profileHtml = fetchText(resolvedUrl, userAgent = DESKTOP_UA, includeCookies = true)
            if (profileHtml.isNotBlank()) {
                val fromMeta = parseMetaMedia(profileHtml, SocialPlatform.INSTAGRAM)
                if (fromMeta.isNotEmpty()) return fromMeta
            }
            return emptyList()
        }

        val crawlerHtml = fetchText(resolvedUrl, userAgent = CRAWLER_UA)
        return if (crawlerHtml.isNotBlank()) parseMetaMedia(crawlerHtml, SocialPlatform.INSTAGRAM) else emptyList()
    }

    internal fun parseInstagramTarget(url: String): InstagramTarget {
        val uri = runCatching { URI(url) }.getOrNull() ?: return InstagramTarget()
        val segments = uri.path
            ?.split('/')
            ?.filter { it.isNotBlank() }
            .orEmpty()
        if (segments.isEmpty()) return InstagramTarget()

        val postIdx = segments.indexOfFirst { it.lowercase(Locale.ROOT) in IG_POST_PATHS }
        if (postIdx >= 0) {
            val shortcode = segments.getOrNull(postIdx + 1)
            val authorHint = if (postIdx == 1 && segments[0].lowercase(Locale.ROOT) !in IG_RESERVED_PATHS) {
                segments[0]
            } else {
                null
            }
            return InstagramTarget(shortcode = shortcode, authorHint = authorHint)
        }

        val first = segments.first()
        val profile = if (first.lowercase(Locale.ROOT) !in IG_RESERVED_PATHS) first else null
        return InstagramTarget(profileUsername = profile)
    }

    private fun extractXPublic(url: String): List<ExtractedMedia> {
        val uri = runCatching { URI(url) }.getOrNull()
        val segments = uri?.path?.split('/')?.filter { it.isNotBlank() }.orEmpty()
        val statusIdx = segments.indexOfFirst { it.equals("status", ignoreCase = true) }
        val statusId = if (statusIdx >= 0) segments.getOrNull(statusIdx + 1)?.takeWhile(Char::isDigit) else null

        if (!statusId.isNullOrBlank()) {
            val syndicationJson = fetchText(
                "https://cdn.syndication.twimg.com/tweet-result?id=$statusId&token=a",
                desktop = true,
                extraHeaders = mapOf("Accept" to "application/json"),
            )
            if (syndicationJson.isNotBlank()) {
                val parsed = parseXSyndicationJson(syndicationJson)
                if (parsed.isNotEmpty()) return parsed
            }
            val user = segments.firstOrNull().orEmpty()
            if (user.isNotBlank()) {
                val fxJson = fetchText(
                    "https://api.fxtwitter.com/$user/status/$statusId",
                    desktop = true,
                    extraHeaders = mapOf("Accept" to "application/json"),
                )
                if (fxJson.isNotBlank()) {
                    val parsed = parseXSyndicationJson(fxJson)
                    if (parsed.isNotEmpty()) return parsed
                }
            }
        } else {
            val username = segments.firstOrNull()?.removePrefix("@").orEmpty()
            if (username.isNotBlank() && username.lowercase(Locale.ROOT) !in X_RESERVED_PATHS) {
                val fxUserJson = fetchText(
                    "https://api.fxtwitter.com/$username",
                    desktop = true,
                    extraHeaders = mapOf("Accept" to "application/json"),
                )
                if (fxUserJson.isNotBlank()) {
                    val results = linkedMapOf<String, ExtractedMedia>()
                    for (field in listOf("avatar_url", "banner_url")) {
                        val mediaUrl = Regex(""""$field"\s*:\s*"([^"]+)"""")
                            .find(fxUserJson)?.groupValues?.get(1)?.let(::unescapeJsonUrl)
                        if (!mediaUrl.isNullOrBlank() && mediaUrl.startsWith("http") && !isStaticJunkAsset(mediaUrl)) {
                            results.putIfAbsent(
                                mediaUrl,
                                ExtractedMedia(mediaUrl, guessFileName(mediaUrl, isVideo = false, prefix = "x"), isVideo = false),
                            )
                        }
                    }
                    if (results.isNotEmpty()) return results.values.toList()
                }
            }
        }

        val html = fetchText(url, desktop = true)
        return if (html.isNotBlank()) parseMetaMedia(html, SocialPlatform.X) else emptyList()
    }

    private fun extractTikTokPublic(url: String): List<ExtractedMedia> {
        val html = fetchText(url, desktop = true)
        if (html.isBlank()) return emptyList()

        val results = linkedMapOf<String, ExtractedMedia>()
        val videoPatterns = listOf(
            Regex(""""downloadAddr"\s*:\s*"([^"]+)""""),
            Regex(""""playAddr"\s*:\s*"([^"]+)""""),
        )
        for (pattern in videoPatterns) {
            for (match in pattern.findAll(html)) {
                val mediaUrl = unescapeJsonUrl(match.groupValues[1])
                if (mediaUrl.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(mediaUrl)) {
                    results.putIfAbsent(
                        mediaUrl,
                        ExtractedMedia(mediaUrl, guessFileName(mediaUrl, isVideo = true, prefix = "tiktok"), isVideo = true),
                    )
                    break
                }
            }
            if (results.isNotEmpty()) break
        }

        if (results.isEmpty() && url.contains("/@")) {
            val avatarMatch = Regex(""""avatarLarger"\s*:\s*"([^"]+)"""").find(html)
            val avatarUrl = avatarMatch?.groupValues?.get(1)?.let(::unescapeJsonUrl)
            if (!avatarUrl.isNullOrBlank() && avatarUrl.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(avatarUrl)) {
                results.putIfAbsent(
                    avatarUrl,
                    ExtractedMedia(avatarUrl, guessFileName(avatarUrl, isVideo = false, prefix = "tiktok"), isVideo = false),
                )
            }
        }

        if (results.isNotEmpty()) return results.values.toList()
        return parseMetaMedia(html, SocialPlatform.TIKTOK)
    }

    private fun extractGenericSocialPublic(url: String, platform: SocialPlatform): List<ExtractedMedia> {
        val html = fetchText(url, desktop = true)
        if (html.isBlank()) return emptyList()

        val meta = parseMetaMedia(html, platform)
        if (meta.isNotEmpty()) return meta

        val results = linkedMapOf<String, ExtractedMedia>()
        val jsonLdVideo = Regex(""""contentUrl"\s*:\s*"([^"]+)"""").findAll(html)
        for (match in jsonLdVideo) {
            val mediaUrl = unescapeJsonUrl(match.groupValues[1])
            if (mediaUrl.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(mediaUrl)) {
                val isVid = mediaUrl.contains(".mp4", ignoreCase = true) || mediaUrl.contains("video", ignoreCase = true)
                results.putIfAbsent(
                    mediaUrl,
                    ExtractedMedia(mediaUrl, guessFileName(mediaUrl, isVideo = isVid, prefix = platform.name.lowercase()), isVideo = isVid),
                )
            }
        }
        return results.values.take(12).toList()
    }

    internal fun parseInstagramProfileJson(json: String): List<ExtractedMedia> {
        val results = linkedMapOf<String, ExtractedMedia>()

        for (key in listOf("profile_pic_url_hd", "profile_pic_url")) {
            val match = Regex(""""$key"\s*:\s*"([^"]+)"""").find(json)
            val picUrl = match?.groupValues?.get(1)?.let(::unescapeJsonUrl)
            if (!picUrl.isNullOrBlank() && picUrl.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(picUrl)) {
                results.putIfAbsent(
                    picUrl,
                    ExtractedMedia(picUrl, guessFileName(picUrl, isVideo = false, prefix = "ig_avatar"), isVideo = false),
                )
                break
            }
        }

        val videoRegex = Regex(""""video_url"\s*:\s*"([^"]+)"""")
        for (match in videoRegex.findAll(json)) {
            if (results.size >= MAX_PROFILE_MEDIA) break
            val videoUrl = unescapeJsonUrl(match.groupValues[1])
            if (videoUrl.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(videoUrl)) {
                results.putIfAbsent(
                    videoUrl,
                    ExtractedMedia(videoUrl, guessFileName(videoUrl, isVideo = true, prefix = "instagram"), isVideo = true),
                )
            }
        }

        val displayRegex = Regex(""""display_url"\s*:\s*"([^"]+)"""")
        for (match in displayRegex.findAll(json)) {
            if (results.size >= MAX_PROFILE_MEDIA) break
            val imgUrl = unescapeJsonUrl(match.groupValues[1])
            if (imgUrl.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(imgUrl)) {
                results.putIfAbsent(
                    imgUrl,
                    ExtractedMedia(imgUrl, guessFileName(imgUrl, isVideo = false, prefix = "instagram"), isVideo = false),
                )
            }
        }

        return results.values.toList()
    }

    internal fun parseInstagramEmbedHtml(html: String, authorHint: String? = null): List<ExtractedMedia> {
        val videos = linkedMapOf<String, ExtractedMedia>()
        val photos = linkedMapOf<String, ExtractedMedia>()
        val prefix = authorHint?.takeIf { it.isNotBlank() }?.let { "ig_$it" } ?: "instagram"

        val videoPatterns = listOf(
            Regex(""""video_url"\s*:\s*"([^"]+)""""),
            Regex("""\\"video_url\\"\s*:\s*\\"((?:[^"\\]|\\.)+)\\""""),
        )
        for (pattern in videoPatterns) {
            for (match in pattern.findAll(html)) {
                val videoUrl = unescapeJsonUrl(match.groupValues[1])
                if (videoUrl.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(videoUrl)) {
                    videos.putIfAbsent(
                        videoUrl,
                        ExtractedMedia(videoUrl, guessFileName(videoUrl, isVideo = true, prefix = prefix), isVideo = true),
                    )
                }
            }
        }

        val displayPatterns = listOf(
            Regex(""""display_url"\s*:\s*"([^"]+)""""),
            Regex("""\\"display_url\\"\s*:\s*\\"((?:[^"\\]|\\.)+)\\""""),
        )
        for (pattern in displayPatterns) {
            for (match in pattern.findAll(html)) {
                val imgUrl = unescapeJsonUrl(match.groupValues[1])
                if (imgUrl.startsWith("http", ignoreCase = true) &&
                    !isStaticJunkAsset(imgUrl) &&
                    !isInstagramAvatarUrl(imgUrl)
                ) {
                    photos.putIfAbsent(
                        imgUrl,
                        ExtractedMedia(imgUrl, guessFileName(imgUrl, isVideo = false, prefix = prefix), isVideo = false),
                    )
                }
            }
        }

        val imgTagRegex = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
        val classRegex = Regex("""\bclass\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        val srcRegex = Regex("""\b(?:data-src|src)\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        for (tagMatch in imgTagRegex.findAll(html)) {
            val tag = tagMatch.value
            val cls = classRegex.find(tag)?.groupValues?.get(1).orEmpty()
            val isEmbedMedia = "EmbeddedMediaImage" in cls || "Content" in cls
            if (!isEmbedMedia) continue
            val rawSrc = srcRegex.find(tag)?.groupValues?.get(1)?.let(::decodeHtmlEntities)?.trim().orEmpty()
            if (rawSrc.startsWith("http", ignoreCase = true) &&
                !isStaticJunkAsset(rawSrc) &&
                !isInstagramAvatarUrl(rawSrc)
            ) {
                photos.putIfAbsent(
                    rawSrc,
                    ExtractedMedia(rawSrc, guessFileName(rawSrc, isVideo = false, prefix = prefix), isVideo = false),
                )
            }
        }

        val combined = (videos.values + photos.values).toList()
        if (combined.isNotEmpty()) return combined
        return parseMetaMedia(html, SocialPlatform.INSTAGRAM)
    }

    internal fun isInstagramAvatarUrl(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return "t51.2885-19" in lower ||
            "t51.82787-19" in lower ||
            "s150x150" in lower ||
            "p150x150" in lower ||
            "c0.0.150.150" in lower
    }

    internal fun parseXSyndicationJson(json: String): List<ExtractedMedia> {
        val results = linkedMapOf<String, ExtractedMedia>()

        val variantRegex = Regex("""\{[^{}]*"content_type"\s*:\s*"video/mp4"[^{}]*\}""")
        val bestMp4 = variantRegex.findAll(json)
            .mapNotNull { match ->
                val block = match.value
                val url = Regex(""""url"\s*:\s*"([^"]+)"""").find(block)?.groupValues?.get(1)?.let(::unescapeJsonUrl)
                val bitrate = Regex(""""bitrate"\s*:\s*(\d+)""").find(block)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                if (url != null && url.startsWith("http", ignoreCase = true)) url to bitrate else null
            }
            .maxByOrNull { it.second }
            ?.first

        if (!bestMp4.isNullOrBlank() && !isStaticJunkAsset(bestMp4)) {
            results.putIfAbsent(
                bestMp4,
                ExtractedMedia(bestMp4, guessFileName(bestMp4, isVideo = true, prefix = "x"), isVideo = true),
            )
        } else {
            val rawMp4 = Regex(""""(https?:\\/\\/video\.twimg\.com\\/[^"]+\.mp4[^"]*)"""").find(json)
                ?.groupValues?.get(1)?.let(::unescapeJsonUrl)
            if (!rawMp4.isNullOrBlank() && !isStaticJunkAsset(rawMp4)) {
                results.putIfAbsent(
                    rawMp4,
                    ExtractedMedia(rawMp4, guessFileName(rawMp4, isVideo = true, prefix = "x"), isVideo = true),
                )
            }
        }

        if (results.isEmpty()) {
            val mediaRegex = Regex(""""media_url_https"\s*:\s*"([^"]+)"""")
            for (match in mediaRegex.findAll(json)) {
                val imgUrl = unescapeJsonUrl(match.groupValues[1])
                if (imgUrl.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(imgUrl)) {
                    results.putIfAbsent(
                        imgUrl,
                        ExtractedMedia(imgUrl, guessFileName(imgUrl, isVideo = false, prefix = "x"), isVideo = false),
                    )
                }
            }
        }

        if (results.isEmpty()) {
            val fxUrlRegex = Regex(""""url"\s*:\s*"(https?:\\/\\/pbs\.twimg\.com\\/media\\/[^"]+)"""")
            for (match in fxUrlRegex.findAll(json)) {
                val imgUrl = unescapeJsonUrl(match.groupValues[1])
                if (!isStaticJunkAsset(imgUrl)) {
                    results.putIfAbsent(
                        imgUrl,
                        ExtractedMedia(imgUrl, guessFileName(imgUrl, isVideo = false, prefix = "x"), isVideo = false),
                    )
                }
            }
        }

        return results.values.toList()
    }

    internal fun parseMetaMedia(html: String, platform: SocialPlatform): List<ExtractedMedia> {
        val results = linkedMapOf<String, ExtractedMedia>()
        val videoTags = listOf("og:video:secure_url", "og:video", "twitter:player:stream")
        val imageTags = listOf("og:image:secure_url", "og:image", "twitter:image")

        for (tag in videoTags) {
            for (mediaUrl in findMetaContents(html, tag)) {
                if (isStaticJunkAsset(mediaUrl)) continue
                results.putIfAbsent(
                    mediaUrl,
                    ExtractedMedia(
                        url = mediaUrl,
                        fileName = guessFileName(mediaUrl, isVideo = true, prefix = platform.name.lowercase()),
                        isVideo = true,
                    ),
                )
            }
        }
        if (results.isEmpty()) {
            for (tag in imageTags) {
                for (mediaUrl in findMetaContents(html, tag)) {
                    if (isStaticJunkAsset(mediaUrl)) continue
                    results.putIfAbsent(
                        mediaUrl,
                        ExtractedMedia(
                            url = mediaUrl,
                            fileName = guessFileName(mediaUrl, isVideo = false, prefix = platform.name.lowercase()),
                            isVideo = false,
                        ),
                    )
                }
            }
        }
        return results.values.toList()
    }

    internal fun isStaticJunkAsset(url: String): Boolean {
        val lower = url.lowercase(Locale.ROOT)
        return JUNK_ASSET_PATTERNS.any { it in lower }
    }

    private fun resolveRedirectUrl(url: String): String = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_UA)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        client.newCall(request).execute().use { response ->
            response.request.url.toString()
        }
    }.getOrDefault(url)

    private fun fetchText(
        url: String,
        desktop: Boolean = true,
        userAgent: String = if (desktop) DESKTOP_UA else MOBILE_UA,
        includeCookies: Boolean = false,
        extraHeaders: Map<String, String> = emptyMap(),
    ): String {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept-Language", "en-US,en;q=0.9")
        if (includeCookies) {
            val cookie = cookieProvider(url)?.takeIf { it.isNotBlank() }
            if (cookie != null) {
                builder.header("Cookie", cookie)
                val csrf = Regex("""(?:^|;\s*)csrftoken=([^;]+)""").find(cookie)?.groupValues?.get(1)
                if (!csrf.isNullOrBlank()) {
                    builder.header("x-csrftoken", csrf)
                }
            }
        }
        for ((k, v) in extraHeaders) {
            builder.header(k, v)
        }
        return runCatching {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) return@use ""
                response.body?.string().orEmpty()
            }
        }.getOrDefault("")
    }

    private fun findMetaContents(html: String, propertyName: String): List<String> {
        val escaped = Regex.escape(propertyName)
        val forward = Regex(
            """<meta[^>]+(?:property|name)\s*=\s*["']$escaped["'][^>]+content\s*=\s*["']([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
        val reverse = Regex(
            """<meta[^>]+content\s*=\s*["']([^"']+)["'][^>]+(?:property|name)\s*=\s*["']$escaped["']""",
            RegexOption.IGNORE_CASE,
        )
        return (forward.findAll(html) + reverse.findAll(html))
            .map { decodeHtmlEntities(it.groupValues[1]).trim() }
            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .distinct()
            .toList()
    }

    private fun decodeHtmlEntities(value: String): String = value
        .replace("&amp;", "&")
        .replace("&#38;", "&")
        .replace("&quot;", "\"")
        .replace("&#x27;", "'")

    private fun unescapeJsonUrl(value: String): String = value
        .replace("""\\/""", "/")
        .replace("""\/""", "/")
        .replace("""\\u0026""", "&")
        .replace("""\u0026""", "&")
        .replace("""\u002F""", "/")
        .replace("""\u002f""", "/")
        .replace("&amp;", "&")
        .trim()

    private fun guessFileName(url: String, isVideo: Boolean, prefix: String = "luna"): String {
        val segment = runCatching { URI(url).path.trimEnd('/').substringAfterLast('/') }
            .getOrNull()
            ?.takeIf { it.isNotBlank() && '.' in it }
        if (segment != null) {
            if (isVideo && !segment.endsWith(".mp4", ignoreCase = true)) {
                val base = segment.substringBeforeLast('.')
                if (base.isNotBlank()) return "$base.mp4"
            }
            return segment
        }
        val ext = if (isVideo) "mp4" else "jpg"
        return "${prefix}_media_${System.currentTimeMillis()}.$ext"
    }

    private companion object {
        const val MAX_PROFILE_MEDIA = 12
        const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        const val CRAWLER_UA =
            "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"

        val IG_POST_PATHS = setOf("p", "reel", "reels", "tv")
        val IG_RESERVED_PATHS = setOf(
            "p", "reel", "reels", "tv", "share", "stories", "explore", "accounts",
            "direct", "api", "about", "legal", "developer", "directory", "nametag",
        )
        val X_RESERVED_PATHS = setOf("i", "home", "explore", "search", "settings", "notifications", "messages", "compose")
        val JUNK_ASSET_PATTERNS = listOf(
            "static.cdninstagram.com",
            "/rsrc.php/",
            "/static/",
            "favicon",
            "sprite",
            "blank.gif",
            "1x1",
            "emoji",
            "instagram_logo",
        )
    }
}
