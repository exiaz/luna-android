package com.luna.android.extractor

import com.luna.android.engine.DownloadSource
import java.io.IOException
import java.math.BigInteger
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSource
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONArray
import org.json.JSONObject

data class ExtractedMedia(
    val url: String,
    val fileName: String,
    val isVideo: Boolean,
    val thumbnailUrl: String? = if (isVideo) null else url,
    val width: Int? = null,
    val height: Int? = null,
    val author: String? = null,
    val videoVariants: List<VideoVariant> = emptyList(),
    val source: DownloadSource? = null,
)

private val CAPTION_JUNK_REGEX = Regex("""(?:[^\p{L}\p{M}\p{N}_-]|[\x{FE00}-\x{FE0F}])+""")

/** Appends a short, filesystem-safe caption so files from one account can be told apart. */
internal fun captionedPrefix(prefix: String, caption: String?): String {
    val clean = caption.orEmpty().replace(CAPTION_JUNK_REGEX, " ").trim()
    val short = if (clean.length <= 48) clean else clean.take(48).substringBeforeLast(' ').trimEnd()
    return if (short.isEmpty()) prefix else "$prefix - $short"
}

data class VideoVariant(
    val url: String,
    val fileName: String,
    val width: Int?,
    val height: Int?,
    val sizeBytes: Long? = null,
)

internal data class InstagramTarget(
    val shortcode: String? = null,
    val authorHint: String? = null,
    val profileUsername: String? = null,
    val route: String = "p",
)

class Tier1SocialExtractor(
    private val client: OkHttpClient,
    private val cookieProvider: (String) -> String? = { null },
    /** When true, photo candidates are compared by real file size (network); off in unit tests. */
    private val probeSizes: Boolean = false,
) {
    // Per-thread so concurrent calls don't mix; extraction never suspends, so one call stays on one thread.
    private val outcomes = ThreadLocal<MutableList<Int?>>()

    /** Records each request's HTTP status, or null when it got no response at all. */
    private val outcomeRecorder = Interceptor { chain ->
        try {
            chain.proceed(chain.request()).also { outcomes.get()?.add(it.code) }
        } catch (e: IOException) {
            outcomes.get()?.add(null)
            throw e
        }
    }

    private val http: OkHttpClient = client.newBuilder()
        .callTimeout(30, TimeUnit.SECONDS)
        .apply { interceptors().add(0, outcomeRecorder) }
        .build()
    private val sizeProbeHttp: OkHttpClient = client.newBuilder().callTimeout(6, TimeUnit.SECONDS).build()

    /** Total byte size of a remote file via a 1-byte ranged GET, or -1 when it cannot be determined. */
    private fun probeContentLength(url: String): Long = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_UA)
            .header("Range", "bytes=0-0")
            .build()
        sizeProbeHttp.newCall(request).execute().use { response ->
            when {
                !response.isSuccessful -> -1L
                response.code == 206 -> response.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: -1L
                else -> response.header("Content-Length")?.toLongOrNull() ?: -1L
            }
        }
    }.getOrDefault(-1L)

    suspend fun extract(inputUrl: String): List<ExtractedMedia> = extractResult(inputUrl).media

    /** Like [extract], but also says why nothing was found when the reason is certain. */
    suspend fun extractResult(inputUrl: String): ExtractResult = withContext(Dispatchers.IO) {
        val log = mutableListOf<Int?>()
        outcomes.set(log)
        try {
            val media = extractBlocking(inputUrl)
            ExtractResult(media, if (media.isEmpty()) classifyFailure(log) else null)
        } finally {
            outcomes.remove()
        }
    }

    private fun extractBlocking(inputUrl: String): List<ExtractedMedia> {
        var url = inputUrl
        if (hostOf(url) == "t.co") {
            // t.co is only a shortener: resolve first, then classify the real destination.
            url = resolveRedirectUrl(url)
            if (hostOf(url) == "t.co") return emptyList()
        }
        val platform = UrlExtractor.classifyPlatform(url)
        if (platform == SocialPlatform.DIRECT) {
            return listOf(ExtractedMedia(url, guessFileName(url, isVideo = false), isVideo = false))
        }

        val extracted = when (platform) {
            SocialPlatform.INSTAGRAM -> extractInstagramPublic(url)
            SocialPlatform.X -> extractXPublic(url)
            SocialPlatform.TIKTOK -> extractTikTokPublic(url)
            SocialPlatform.YOUTUBE -> extractYouTubePublic(url)
            else -> extractGenericSocialPublic(url, platform)
        }

        return extracted.filterNot { isStaticJunkAsset(it.url) }
    }

    private fun extractInstagramPublic(url: String): List<ExtractedMedia> {
        val initialUri = runCatching { URI(url) }.getOrNull()
        val initialHost = initialUri?.host.orEmpty().lowercase(Locale.ROOT).removePrefix("www.")
        val initialFirst = initialUri?.path?.split('/')?.firstOrNull { it.isNotBlank() }?.lowercase(Locale.ROOT)
        val resolvedUrl = if (initialHost == "instagr.am" || initialFirst == "share") {
            val firstResolved = resolveRedirectUrl(url, userAgent = GOOGLEBOT_UA)
            if (parseInstagramTarget(firstResolved).shortcode.isNullOrBlank()) {
                resolveRedirectUrl(url, userAgent = CRAWLER_UA)
            } else {
                firstResolved
            }
        } else {
            url
        }

        val target = parseInstagramTarget(resolvedUrl)
        val shortcode = target.shortcode
        if (!shortcode.isNullOrBlank()) {
            val canonicalPostUrl = "https://www.instagram.com/p/$shortcode/"
            val sourceUrl = "https://www.instagram.com/${target.route}/$shortcode/"
            fun withSource(items: List<ExtractedMedia>) = items.map { media ->
                val source = if (media.isVideo) DownloadSource(sourceUrl, media.width, media.height, isVideo = true)
                else DownloadSource(sourceUrl, isVideo = false)
                media.copy(source = source)
            }
            val isKnownVideoUrl = resolvedUrl.contains("/reel/", ignoreCase = true) ||
                resolvedUrl.contains("/reels/", ignoreCase = true) ||
                resolvedUrl.contains("/tv/", ignoreCase = true)

            if (!cookieProvider("https://www.instagram.com/").isNullOrBlank() ||
                !cookieProvider("https://i.instagram.com/").isNullOrBlank()
            ) {
                val fromMobileApi = fetchInstagramMobileApi(shortcode, target.authorHint)
                if (fromMobileApi.isNotEmpty()) return withSource(fromMobileApi)
            }

            val fromPublicSjs = fetchInstagramPublicPostPage(target.route, shortcode, target.authorHint)
            if (fromPublicSjs.isNotEmpty()) return withSource(fromPublicSjs)

            // Fetched once and shared by the GraphQL token scrape and the HTML fallback below.
            val pageHtml by lazy {
                fetchText(canonicalPostUrl, userAgent = DESKTOP_UA, includeCookies = true, extraHeaders = EMBED_HEADERS)
            }
            val fromGql = fetchInstagramGraphQL(shortcode, target.authorHint, pageHtml)
            if (fromGql.isNotEmpty()) return withSource(fromGql)

            val embedUrl = "https://www.instagram.com/p/$shortcode/embed/captioned/"
            val embedHtml = fetchText(embedUrl, userAgent = DESKTOP_UA, extraHeaders = EMBED_HEADERS)
            if (embedHtml.isNotBlank()) {
                val fromEmbed = parseInstagramEmbedHtml(embedHtml, target.authorHint, requireVideo = isKnownVideoUrl)
                if (fromEmbed.isNotEmpty()) return withSource(fromEmbed)
            }

            if (pageHtml.isNotBlank()) {
                val fromPage = parseInstagramEmbedHtml(pageHtml, target.authorHint, requireVideo = isKnownVideoUrl)
                if (fromPage.isNotEmpty()) return withSource(fromPage)
            }

            val crawlerHtml = fetchText(canonicalPostUrl, userAgent = CRAWLER_UA)
            if (crawlerHtml.isNotBlank()) {
                val htmlIndicatesVideo = isKnownVideoUrl || indicatesInstagramVideo(crawlerHtml)
                val fromCrawler = parseMetaMedia(crawlerHtml, SocialPlatform.INSTAGRAM)
                if (fromCrawler.isNotEmpty() && (!htmlIndicatesVideo || fromCrawler.any { it.isVideo })) {
                    return withSource(fromCrawler)
                }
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

            val fromGooglebotPic = fetchInstagramProfilePictureGooglebot(username)
            if (fromGooglebotPic.isNotEmpty()) return fromGooglebotPic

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

    private fun fetchInstagramMobileApi(shortcode: String, authorHint: String?): List<ExtractedMedia> {
        val mediaId = shortcodeToMediaId(shortcode) ?: return emptyList()
        val apiUrl = "https://i.instagram.com/api/v1/media/$mediaId/info/"
        val cookie = cookieProvider(apiUrl)?.takeIf { it.isNotBlank() }
            ?: cookieProvider("https://www.instagram.com/")?.takeIf { it.isNotBlank() }
            ?: return emptyList()
        val json = executeText {
            val builder = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", MOBILE_API_UA)
                .header("Cookie", cookie)
            val csrf = Regex("""(?:^|;\s*)csrftoken=([^;]+)""").find(cookie)?.groupValues?.get(1)
            if (!csrf.isNullOrBlank()) {
                builder.header("x-csrftoken", csrf)
            }
            for ((k, v) in MOBILE_API_HEADERS) {
                builder.header(k, v)
            }
            builder.build()
        }.orEmpty()
        if (json.isBlank()) return emptyList()
        return parseInstagramMediaInfoJson(json, authorHint)
    }

    private fun fetchInstagramGraphQL(shortcode: String, authorHint: String?, pageHtml: String): List<ExtractedMedia> {
        val postUrl = "https://www.instagram.com/p/$shortcode/"
        fun scraped(regex: String): String? =
            safeHeaderValue(Regex(regex).find(pageHtml)?.groupValues?.get(1))
        val lsd = scraped("""\["LSD"[^\]]*?"token"\s*:\s*"([^"]+)"""") ?: "AVqbxe3J_YA"
        val csrfFromHtml = scraped(""""csrf_token"\s*:\s*"([^"]+)"""")
        val igDid = scraped(""""device_id"\s*:\s*"([^"]+)"""")
        val mid = scraped(""""machine_id"\s*:\s*"([^"]+)"""")
        val bloksVer = scraped(""""versioningID"\s*:\s*"([^"]+)"""")

        val userCookie = cookieProvider(postUrl)?.takeIf { it.isNotBlank() }
        val anonCookie = listOfNotNull(
            csrfFromHtml?.let { "csrftoken=$it" },
            igDid?.let { "ig_did=$it" },
            "wd=1280x720",
            "dpr=2",
            mid?.let { "mid=$it" },
            "ig_nrcb=1",
        ).joinToString("; ")

        val cookieCandidates = listOfNotNull(userCookie, anonCookie).distinct()
        val variables = """{"shortcode":"$shortcode","fetch_tagged_user_count":null,"hoisted_comment_id":null,"hoisted_reply_id":null}"""

        for (effectiveCookie in cookieCandidates) {
            val effectiveCsrf = Regex("""(?:^|;\s*)csrftoken=([^;]+)""").find(effectiveCookie)?.groupValues?.get(1)
                ?: csrfFromHtml
            val dsUserId = Regex("""(?:^|;\s*)ds_user_id=([^;]+)""").find(effectiveCookie)?.groupValues?.get(1)
                ?: "0"

            for (docId in listOf("8845758582119845", "27130156389949648")) {
                val form = FormBody.Builder()
                    .add("av", dsUserId)
                    .add("__d", "www")
                    .add("__a", "1")
                    .add("__user", dsUserId)
                    .add("lsd", lsd)
                    .add("fb_api_caller_class", "RelayModern")
                    .add("fb_api_req_friendly_name", "PolarisPostActionLoadPostQueryQuery")
                    .add("variables", variables)
                    .add("server_timestamps", "true")
                    .add("doc_id", docId)
                    .build()

                val json = executeText {
                    val builder = Request.Builder()
                        .url("https://www.instagram.com/graphql/query")
                        .post(form)
                        .header("User-Agent", DESKTOP_UA)
                        .header("Accept", "*/*")
                        .header("Accept-Language", "en-US,en;q=0.9")
                        .header("X-IG-App-ID", "936619743392459")
                        .header("X-FB-LSD", lsd)
                        .header("x-asbd-id", "129477")
                        .header("X-FB-Friendly-Name", "PolarisPostActionLoadPostQueryQuery")
                        .header("Sec-Fetch-Site", "same-origin")
                        .header("Referer", postUrl)
                        .header("Cookie", effectiveCookie)
                    if (!effectiveCsrf.isNullOrBlank()) {
                        builder.header("X-CSRFToken", effectiveCsrf)
                    }
                    if (!bloksVer.isNullOrBlank()) {
                        builder.header("X-Bloks-Version-Id", bloksVer)
                    }
                    builder.build()
                }.orEmpty()
                if (json.isNotBlank()) {
                    val parsed = parseInstagramGqlJson(json, authorHint)
                    if (parsed.isNotEmpty()) return parsed
                }
            }
        }
        return emptyList()
    }

    internal fun shortcodeToMediaId(shortcode: String): String? {
        val clean = shortcode.trim().takeWhile { it in IG_SHORTCODE_ALPHABET }
        if (clean.isEmpty()) return null
        var id = BigInteger.ZERO
        val base = BigInteger.valueOf(64L)
        for (ch in clean) {
            val idx = IG_SHORTCODE_ALPHABET.indexOf(ch)
            if (idx < 0) return null
            id = id.multiply(base).add(BigInteger.valueOf(idx.toLong()))
        }
        return id.toString()
    }

    private data class MediaCandidate(
        val url: String,
        val width: Int? = null,
        val height: Int? = null,
        val sizeBytes: Long? = null,
    ) {
        /** Area from JSON size or URL size token; one known side is assumed square. */
        val pixels: Long
            get() {
                val w = knownWidth ?: 0
                val h = effectiveHeight
                val sw = if (w > 0) w else h
                val sh = if (h > 0) h else w
                return sw.toLong() * sh
            }
        val knownWidth: Int?
            get() = width?.takeIf { it > 0 }
                ?: SIZE_TOKEN.find(url)?.groupValues?.get(1)?.toIntOrNull()
        val effectiveWidth: Int
            get() = knownWidth ?: if (CROPPED_STP_REGEX.containsMatchIn(url)) 0 else Int.MAX_VALUE
        val effectiveHeight: Int
            get() = height?.takeIf { it > 0 }
                ?: SIZE_TOKEN.find(url)?.groupValues?.get(2)?.toIntOrNull()
                ?: 0
    }

    internal fun isCroppedThumbnailUrl(url: String): Boolean =
        CROPPED_STP_REGEX.containsMatchIn(url)

    private fun rankedJsonCandidates(array: JSONArray?): List<MediaCandidate> {
        if (array == null) return emptyList()
        val raw = (0 until array.length()).mapNotNull { i ->
            val obj = array.optJSONObject(i) ?: return@mapNotNull null
            val url = unescapeJsonUrl(obj.optString("url").ifBlank { obj.optString("src") })
            if (!url.startsWith("http", ignoreCase = true) ||
                isStaticJunkAsset(url) ||
                isInstagramAvatarUrl(url)
            ) {
                return@mapNotNull null
            }
            val w = obj.optInt("width").takeIf { it > 0 } ?: obj.optInt("config_width").takeIf { it > 0 }
            val h = obj.optInt("height").takeIf { it > 0 } ?: obj.optInt("config_height").takeIf { it > 0 }
            val sizeBytes = obj.optLong("file_size").takeIf { it > 0L }
            MediaCandidate(url = url, width = w, height = h, sizeBytes = sizeBytes)
        }
        val nonCropped = raw.filterNot { isCroppedThumbnailUrl(it.url) }
        val pool = if (nonCropped.isNotEmpty()) nonCropped else raw
        // A candidate with no size info is probably the un-resized original, so it outranks sized variants.
        return pool.sortedWith(compareByDescending<MediaCandidate> { it.effectiveWidth }.thenByDescending { it.effectiveHeight })
    }

    private fun pickBestJsonImage(array: JSONArray?): MediaCandidate? {
        val pool = rankedJsonCandidates(array)
        val heuristic = pool.firstOrNull() ?: return null
        if (!probeSizes || pool.size < 2) return heuristic
        // The guess can be wrong (a size-less URL may be a thumbnail), so confirm with real file sizes.
        val probed = pool.take(4).map { it to probeContentLength(it.url) }
        val heuristicBytes = probed.firstOrNull { it.first === heuristic }?.second ?: -1L
        if (heuristicBytes <= 0L) return heuristic
        return probed.filter { it.second > 0L }.maxByOrNull { it.second }?.first ?: heuristic
    }

    private fun List<MediaCandidate>.videoVariants(prefix: String): List<VideoVariant> =
        distinctBy { it.url }
            .filterIndexed { index, candidate -> index == 0 || (candidate.width != null && candidate.height != null) }
            .distinctBy { it.width to it.height }
            .map { VideoVariant(it.url, guessFileName(it.url, isVideo = true, prefix = prefix), it.width, it.height, it.sizeBytes) }

    private fun pickPreviewThumbnail(
        array: JSONArray?,
        fallbackDisplayUrl: String?,
        maxWidth: Int = Int.MAX_VALUE,
    ): String? {
        if (array != null && array.length() > 0) {
            val candidates = (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                val url = unescapeJsonUrl(obj.optString("url").ifBlank { obj.optString("src") })
                if (!url.startsWith("http", ignoreCase = true) ||
                    isStaticJunkAsset(url) ||
                    isInstagramAvatarUrl(url) ||
                    isCroppedThumbnailUrl(url)
                ) {
                    return@mapNotNull null
                }
                val w = obj.optInt("width").takeIf { it > 0 } ?: obj.optInt("config_width").takeIf { it > 0 }
                val h = obj.optInt("height").takeIf { it > 0 } ?: obj.optInt("config_height").takeIf { it > 0 }
                MediaCandidate(url = url, width = w, height = h)
            }
            val preview = candidates
                .filter { it.effectiveWidth <= maxWidth }
                .minByOrNull { kotlin.math.abs(it.effectiveWidth - 640) }?.url
            if (!preview.isNullOrBlank()) return preview
        }
        return fallbackDisplayUrl?.takeIf {
            it.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(it) && !isInstagramAvatarUrl(it)
        }
    }

    internal fun fetchInstagramPublicPostPage(
        route: String,
        shortcode: String,
        authorHint: String? = null,
        baseUrl: String = "https://www.instagram.com",
    ): List<ExtractedMedia> {
        if (!isSafeShortcode(shortcode)) return emptyList()
        val cleanCode = shortcode.take(11)
        val expectedMediaId = shortcodeToMediaId(cleanCode) ?: return emptyList()
        val targetRoute = route.takeIf { it.lowercase(Locale.ROOT) in IG_POST_PATHS } ?: "p"
        return runCatching {
            val request = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/$targetRoute/$shortcode/")
                .header("User-Agent", GOOGLEBOT_UA)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .get()
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val source = response.body?.source() ?: return@use emptyList()
                val buf = source.buffer
                var scannedBytes = 0L
                var searchFrom = 0L
                var bestSoFar: List<ExtractedMedia> = emptyList()
                while (scannedBytes < MAX_SJS_SCAN_BYTES) {
                    // Pull from the network only until a terminator shows up or the chunk cap is hit,
                    // so a huge or script-less page cannot grow the buffer without bound.
                    var end = buf.indexOf(SCRIPT_END_BYTES, searchFrom)
                    while (end == -1L && buf.size < MAX_SJS_CHUNK_BYTES) {
                        searchFrom = maxOf(0L, buf.size - SCRIPT_END_BYTES.size)
                        val more = source.request(buf.size + 8192L)
                        end = buf.indexOf(SCRIPT_END_BYTES, searchFrom)
                        if (!more) break
                    }
                    if (end == -1L) {
                        if (buf.size < MAX_SJS_CHUNK_BYTES) break // end of body, no more scripts
                        scannedBytes += buf.size
                        buf.clear() // oversized chunk without terminator: drop it
                        searchFrom = 0L
                        continue
                    }
                    searchFrom = 0L
                    val chunkBytes = end + SCRIPT_END_BYTES.size
                    scannedBytes += chunkBytes
                    if (chunkBytes > MAX_SJS_CHUNK_BYTES) {
                        buf.skip(chunkBytes)
                        continue
                    }
                    val chunk = buf.readUtf8(chunkBytes)
                    if (!chunk.contains(expectedMediaId) && !chunk.contains(cleanCode)) continue
                    val parsed = parseSjsChunk(chunk, expectedMediaId, cleanCode, authorHint)
                    if (parsed.size > 1) return@use parsed
                    if (parsed.isNotEmpty() && bestSoFar.isEmpty()) {
                        bestSoFar = parsed
                    }
                }
                bestSoFar
            }
        }.getOrDefault(emptyList())
    }

    internal fun parseInstagramSjsHtml(
        html: String,
        shortcode: String,
        authorHint: String? = null,
    ): List<ExtractedMedia> {
        val cleanCode = shortcode.take(11)
        val expectedMediaId = shortcodeToMediaId(cleanCode) ?: return emptyList()
        var bestSoFar: List<ExtractedMedia> = emptyList()
        for (match in SJS_SCRIPT_REGEX.findAll(html)) {
            val jsonText = match.groupValues[1]
            if (!jsonText.contains(expectedMediaId) && !jsonText.contains(cleanCode)) continue
            val jsonObj = runCatching { JSONObject(jsonText) }.getOrNull() ?: continue
            val product = findPublicInstagramProduct(jsonObj, expectedMediaId, cleanCode) ?: continue
            val extracted = extractMediaFromInstagramObject(product, authorHint)
            if (extracted.size > 1) return extracted
            if (extracted.isNotEmpty() && bestSoFar.isEmpty()) {
                bestSoFar = extracted
            }
        }
        return bestSoFar
    }

    private fun parseSjsChunk(
        chunk: String,
        expectedMediaId: String,
        shortcode: String,
        authorHint: String?,
    ): List<ExtractedMedia> {
        val jsonText = SJS_SCRIPT_REGEX.find(chunk)?.groupValues?.get(1) ?: return emptyList()
        val jsonObj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val product = findPublicInstagramProduct(jsonObj, expectedMediaId, shortcode) ?: return emptyList()
        return extractMediaFromInstagramObject(product, authorHint)
    }

    private fun matchesInstagramMedia(obj: JSONObject, expectedMediaId: String, shortcode: String): Boolean {
        val pk = obj.optString("pk")
        val id = obj.optString("id")
        val code = obj.optString("code")
        return pk == expectedMediaId ||
            id == expectedMediaId ||
            id.startsWith("${expectedMediaId}_") ||
            (shortcode.isNotBlank() && code == shortcode)
    }

    private fun instagramProductScore(obj: JSONObject): Int {
        val carouselLen = obj.optJSONArray("carousel_media")?.length() ?: 0
        if (carouselLen > 0) return 10_000 + carouselLen
        val sidecarLen = obj.optJSONObject("edge_sidecar_to_children")?.optJSONArray("edges")?.length() ?: 0
        if (sidecarLen > 0) return 10_000 + sidecarLen
        if (obj.has("video_versions") || obj.has("video_url")) return 100
        if (obj.has("image_versions2") || obj.has("display_resources")) return 10
        return 0
    }

    private fun findPublicInstagramProduct(
        value: Any?,
        expectedMediaId: String,
        shortcode: String = "",
    ): JSONObject? {
        var best: JSONObject? = null
        var bestScore = -1

        fun consider(candidate: JSONObject) {
            val score = instagramProductScore(candidate)
            if (score > bestScore) {
                best = candidate
                bestScore = score
            }
        }

        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    node.optJSONObject("if_not_gated_logged_out")?.let { gated ->
                        if (matchesInstagramMedia(gated, expectedMediaId, shortcode) && instagramProductScore(gated) > 0) {
                            consider(gated)
                        }
                    }
                    if (matchesInstagramMedia(node, expectedMediaId, shortcode) && instagramProductScore(node) > 0) {
                        consider(node)
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) {
                        walk(node.opt(keys.next()))
                    }
                }
                is JSONArray -> {
                    for (i in 0 until node.length()) {
                        walk(node.opt(i))
                    }
                }
            }
        }

        walk(value)
        return best
    }

    private fun fetchInstagramProfilePictureGooglebot(username: String): List<ExtractedMedia> {
        val html = fetchText("https://www.instagram.com/$username/", userAgent = GOOGLEBOT_UA)
        if (html.isBlank()) return emptyList()
        val picUrl = findMetaContents(html, "og:image").firstOrNull { !isStaticJunkAsset(it) } ?: return emptyList()
        return listOf(
            ExtractedMedia(
                url = picUrl,
                fileName = guessFileName(picUrl, isVideo = false, prefix = "ig_$username"),
                isVideo = false,
                author = username,
            ),
        )
    }

    private fun extractMediaFromInstagramObject(item: JSONObject, authorHint: String?): List<ExtractedMedia> {
        val ownerUser = (item.optJSONObject("user") ?: item.optJSONObject("owner"))
            ?.optString("username")?.takeIf { it.isNotBlank() }
        val author = ownerUser ?: authorHint
        val caption = item.optJSONObject("caption")?.optString("text")
            ?: item.optJSONObject("edge_media_to_caption")?.optJSONArray("edges")
                ?.optJSONObject(0)?.optJSONObject("node")?.optString("text")
        val prefix = captionedPrefix(author?.takeIf { it.isNotBlank() }?.let { "ig_$it" } ?: "instagram", caption)
        val results = linkedMapOf<String, ExtractedMedia>()

        fun appendSingle(obj: JSONObject, isCarouselSlide: Boolean = false) {
            val videoVersions = obj.optJSONArray("video_versions")
            val imageCandidates = obj.optJSONObject("image_versions2")?.optJSONArray("candidates")
                ?: obj.optJSONArray("display_resources")
            val videoCandidates = rankedJsonCandidates(videoVersions)
            val bestVideo = videoCandidates.firstOrNull()
            val fallbackVideoUrl = obj.optString("video_url").takeIf { it.isNotBlank() }?.let(::unescapeJsonUrl)
                ?.takeIf { it.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(it) }
            val bestImg = pickBestJsonImage(imageCandidates)
            val fallbackDisplay = obj.optString("display_url").takeIf { it.isNotBlank() }?.let(::unescapeJsonUrl)
                ?.takeIf { it.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(it) && !isInstagramAvatarUrl(it) }

            val finalVideoUrl = bestVideo?.url ?: fallbackVideoUrl
            if (!finalVideoUrl.isNullOrBlank()) {
                results.putIfAbsent(
                    canonicalMediaKey(finalVideoUrl),
                    ExtractedMedia(
                        url = finalVideoUrl,
                        fileName = guessFileName(finalVideoUrl, isVideo = true, prefix = prefix),
                        isVideo = true,
                        thumbnailUrl = pickPreviewThumbnail(imageCandidates, fallbackDisplay),
                        width = bestVideo?.width,
                        height = bestVideo?.height,
                        author = author,
                        videoVariants = videoCandidates.videoVariants(prefix),
                    ),
                )
                return
            }

            val finalPhotoUrl = bestImg?.url ?: fallbackDisplay
            if (!finalPhotoUrl.isNullOrBlank()) {
                val thumbnailUrl = if (isCarouselSlide) {
                    pickPreviewThumbnail(imageCandidates, finalPhotoUrl, maxWidth = 640)
                } else {
                    finalPhotoUrl
                }
                results.putIfAbsent(
                    canonicalMediaKey(finalPhotoUrl),
                    ExtractedMedia(
                        url = finalPhotoUrl,
                        fileName = guessFileName(finalPhotoUrl, isVideo = false, prefix = prefix),
                        isVideo = false,
                        thumbnailUrl = thumbnailUrl,
                        width = bestImg?.width,
                        height = bestImg?.height,
                        author = author,
                    ),
                )
            }
        }

        val carousel = item.optJSONArray("carousel_media")
        if (carousel != null && carousel.length() > 0) {
            for (i in 0 until carousel.length()) {
                carousel.optJSONObject(i)?.let { appendSingle(it, isCarouselSlide = true) }
            }
            if (results.isNotEmpty()) return results.values.toList()
        }

        val sidecarEdges = item.optJSONObject("edge_sidecar_to_children")?.optJSONArray("edges")
        if (sidecarEdges != null && sidecarEdges.length() > 0) {
            for (i in 0 until sidecarEdges.length()) {
                sidecarEdges.optJSONObject(i)?.optJSONObject("node")?.let { appendSingle(it, isCarouselSlide = true) }
            }
            if (results.isNotEmpty()) return results.values.toList()
        }

        appendSingle(item)
        return results.values.toList()
    }

    private fun extractCandidateObjects(arrayContent: String): List<MediaCandidate> {
        return Regex("""\{[^{}]*"url"\s*:\s*"([^"]+)"[^{}]*\}""")
            .findAll(arrayContent)
            .mapNotNull { match ->
                val obj = match.value
                val url = unescapeJsonUrl(match.groupValues[1])
                if (!url.startsWith("http", ignoreCase = true) || isStaticJunkAsset(url)) return@mapNotNull null
                val w = Regex(""""(?:width|config_width)"\s*:\s*(\d+)""").find(obj)?.groupValues?.get(1)?.toIntOrNull()
                val h = Regex(""""(?:height|config_height)"\s*:\s*(\d+)""").find(obj)?.groupValues?.get(1)?.toIntOrNull()
                MediaCandidate(url = url, width = w, height = h)
            }
            .toList()
    }

    private fun rankedVideoVersions(block: String): List<MediaCandidate> {
        val arr = Regex(""""video_versions"\s*:\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL)
            .find(block)?.groupValues?.get(1) ?: return emptyList()
        return extractCandidateObjects(arr).sortedByDescending { it.pixels }
    }

    private fun selectBestImageCandidate(block: String): MediaCandidate? {
        val imgVer = Regex(""""image_versions2"\s*:\s*\{\s*"candidates"\s*:\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL)
            .find(block)?.groupValues?.get(1)
        if (imgVer != null) {
            val candidates = extractCandidateObjects(imgVer).filterNot { isInstagramAvatarUrl(it.url) }
            if (candidates.isNotEmpty()) {
                val nonCropped = candidates.filterNot { isCroppedThumbnailUrl(it.url) }
                val pool = if (nonCropped.isNotEmpty()) nonCropped else candidates
                return pool.maxByOrNull { it.pixels } ?: pool.first()
            }
        }
        val dispRes = Regex(""""display_resources"\s*:\s*\[(.*?)\]""", RegexOption.DOT_MATCHES_ALL)
            .find(block)?.groupValues?.get(1)
        if (dispRes != null) {
            val srcCandidates = Regex("""\{[^{}]*"src"\s*:\s*"([^"]+)"[^{}]*\}""")
                .findAll(dispRes)
                .mapNotNull { match ->
                    val obj = match.value
                    val url = unescapeJsonUrl(match.groupValues[1])
                    if (!url.startsWith("http", ignoreCase = true) || isStaticJunkAsset(url) || isInstagramAvatarUrl(url)) {
                        return@mapNotNull null
                    }
                    val w = Regex(""""config_width"\s*:\s*(\d+)""").find(obj)?.groupValues?.get(1)?.toIntOrNull()
                    val h = Regex(""""config_height"\s*:\s*(\d+)""").find(obj)?.groupValues?.get(1)?.toIntOrNull()
                    MediaCandidate(url = url, width = w, height = h)
                }
                .toList()
            if (srcCandidates.isNotEmpty()) {
                val nonCropped = srcCandidates.filterNot { isCroppedThumbnailUrl(it.url) }
                val pool = if (nonCropped.isNotEmpty()) nonCropped else srcCandidates
                return pool.maxByOrNull { it.pixels } ?: pool.first()
            }
        }
        return null
    }

    private fun extractJsonArrayObjects(json: String, arrayKey: String): List<String> {
        val keyMatch = Regex(""""$arrayKey"\s*:\s*\[""").find(json) ?: return emptyList()
        var idx = keyMatch.range.last + 1
        val objects = mutableListOf<String>()
        var depth = 0
        var objStart = -1
        var inString = false
        var escaped = false

        while (idx < json.length) {
            val ch = json[idx]
            if (escaped) {
                escaped = false
            } else if (ch == '\\' && inString) {
                escaped = true
            } else if (ch == '"') {
                inString = !inString
            } else if (!inString) {
                when (ch) {
                    '{' -> {
                        if (depth == 0) objStart = idx
                        depth++
                    }
                    '}' -> {
                        if (depth > 0) {
                            depth--
                            if (depth == 0 && objStart >= 0) {
                                objects.add(json.substring(objStart, idx + 1))
                                objStart = -1
                            }
                        }
                    }
                    ']' -> if (depth == 0) break
                }
            }
            idx++
        }
        return objects
    }

    internal fun parseInstagramMediaInfoJson(json: String, authorHint: String? = null): List<ExtractedMedia> {
        val jsonParsed = runCatching {
            val root = JSONObject(json)
            val items = root.optJSONArray("items")
            val target = items?.optJSONObject(0) ?: root
            extractMediaFromInstagramObject(target, authorHint)
        }.getOrNull()
        if (!jsonParsed.isNullOrEmpty()) return jsonParsed

        val author = extractJsonUsername(json) ?: authorHint
        val prefix = author?.takeIf { it.isNotBlank() }?.let { "ig_$it" } ?: "instagram"
        val results = linkedMapOf<String, ExtractedMedia>()

        val slides = extractJsonArrayObjects(json, "carousel_media")
        if (slides.isNotEmpty()) {
            for (slide in slides) {
                val videoCandidates = rankedVideoVersions(slide)
                val bestVideo = videoCandidates.firstOrNull()
                val bestImg = selectBestImageCandidate(slide)
                if (bestVideo != null) {
                    results.putIfAbsent(
                        bestVideo.url,
                        ExtractedMedia(
                            url = bestVideo.url,
                            fileName = guessFileName(bestVideo.url, isVideo = true, prefix = prefix),
                            isVideo = true,
                            thumbnailUrl = bestImg?.url,
                            width = bestVideo.width,
                            height = bestVideo.height,
                            author = author,
                            videoVariants = videoCandidates.videoVariants(prefix),
                        ),
                    )
                } else if (bestImg != null) {
                    results.putIfAbsent(
                        bestImg.url,
                        ExtractedMedia(
                            url = bestImg.url,
                            fileName = guessFileName(bestImg.url, isVideo = false, prefix = prefix),
                            isVideo = false,
                            thumbnailUrl = bestImg.url,
                            width = bestImg.width,
                            height = bestImg.height,
                            author = author,
                        ),
                    )
                }
            }
            if (results.isNotEmpty()) return results.values.toList()
        }

        val videoCandidates = rankedVideoVersions(json)
        val bestVideo = videoCandidates.firstOrNull()
        val bestImg = selectBestImageCandidate(json)
        if (bestVideo != null) {
            results.putIfAbsent(
                bestVideo.url,
                ExtractedMedia(
                    url = bestVideo.url,
                    fileName = guessFileName(bestVideo.url, isVideo = true, prefix = prefix),
                    isVideo = true,
                    thumbnailUrl = bestImg?.url,
                    width = bestVideo.width,
                    height = bestVideo.height,
                    author = author,
                    videoVariants = videoCandidates.videoVariants(prefix),
                ),
            )
            return results.values.toList()
        }

        if (bestImg != null) {
            results.putIfAbsent(
                bestImg.url,
                ExtractedMedia(
                    url = bestImg.url,
                    fileName = guessFileName(bestImg.url, isVideo = false, prefix = prefix),
                    isVideo = false,
                    thumbnailUrl = bestImg.url,
                    width = bestImg.width,
                    height = bestImg.height,
                    author = author,
                ),
            )
        }
        return results.values.toList()
    }

    internal fun parseInstagramGqlJson(json: String, authorHint: String? = null): List<ExtractedMedia> {
        val jsonParsed = runCatching {
            val root = JSONObject(json)
            val data = root.optJSONObject("data")
            val mediaObj = data?.optJSONObject("xdt_shortcode_media")
                ?: data?.optJSONObject("shortcode_media")
                ?: root.optJSONObject("xdt_shortcode_media")
                ?: root.optJSONObject("shortcode_media")
                ?: root.optJSONArray("items")?.optJSONObject(0)
                ?: root.takeIf {
                    it.has("carousel_media") || it.has("edge_sidecar_to_children") ||
                        it.has("video_versions") || it.has("image_versions2") ||
                        it.has("display_resources") || it.has("video_url") || it.has("display_url")
                }
            mediaObj?.let { extractMediaFromInstagramObject(it, authorHint) }.orEmpty()
        }.getOrNull()
        if (!jsonParsed.isNullOrEmpty()) return jsonParsed

        if ("\"carousel_media\"" in json) {
            val fromCarousel = parseInstagramMediaInfoJson(json, authorHint)
            if (fromCarousel.isNotEmpty()) return fromCarousel
        }
        val author = extractJsonUsername(json) ?: authorHint
        val prefix = author?.takeIf { it.isNotBlank() }?.let { "ig_$it" } ?: "instagram"
        val results = linkedMapOf<String, ExtractedMedia>()

        val sidecarIdx = json.indexOf("edge_sidecar_to_children")
        if (sidecarIdx >= 0) {
            val sidecarSlice = json.substring(sidecarIdx)
            val nodeChunks = extractJsonArrayObjects(sidecarSlice, "edges")
            for (chunk in nodeChunks) {
                val videoCandidates = rankedVideoVersions(chunk)
                val bestVideo = videoCandidates.firstOrNull()
                val videoUrl = bestVideo?.url ?: Regex(""""video_url"\s*:\s*"([^"]+)"""").find(chunk)?.groupValues?.get(1)?.let(::unescapeJsonUrl)
                val bestImg = selectBestImageCandidate(chunk)
                val fallbackDisplay = Regex(""""display_url"\s*:\s*"([^"]+)"""").find(chunk)?.groupValues?.get(1)?.let(::unescapeJsonUrl)
                val thumbUrl = bestImg?.url ?: fallbackDisplay?.takeUnless { isInstagramAvatarUrl(it) }

                if (!videoUrl.isNullOrBlank() && videoUrl.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(videoUrl)) {
                    results.putIfAbsent(
                        canonicalMediaKey(videoUrl),
                        ExtractedMedia(
                            url = videoUrl,
                            fileName = guessFileName(videoUrl, isVideo = true, prefix = prefix),
                            isVideo = true,
                            thumbnailUrl = thumbUrl,
                            width = bestVideo?.width,
                            height = bestVideo?.height,
                            author = author,
                            videoVariants = videoCandidates.videoVariants(prefix),
                        ),
                    )
                    continue
                }
                val photoUrl = bestImg?.url ?: fallbackDisplay
                if (!photoUrl.isNullOrBlank() && photoUrl.startsWith("http", ignoreCase = true) &&
                    !isStaticJunkAsset(photoUrl) && !isInstagramAvatarUrl(photoUrl)
                ) {
                    results.putIfAbsent(
                        canonicalMediaKey(photoUrl),
                        ExtractedMedia(
                            url = photoUrl,
                            fileName = guessFileName(photoUrl, isVideo = false, prefix = prefix),
                            isVideo = false,
                            thumbnailUrl = photoUrl,
                            width = bestImg?.width,
                            height = bestImg?.height,
                            author = author,
                        ),
                    )
                }
            }
            if (results.isNotEmpty()) return results.values.toList()
        }

        val videoCandidates = rankedVideoVersions(json)
        val bestVideo = videoCandidates.firstOrNull()
        val videoUrl = bestVideo?.url ?: Regex(""""video_url"\s*:\s*"([^"]+)"""").find(json)?.groupValues?.get(1)?.let(::unescapeJsonUrl)
        val bestImg = selectBestImageCandidate(json)
        val fallbackDisplay = Regex(""""display_url"\s*:\s*"([^"]+)"""").find(json)?.groupValues?.get(1)?.let(::unescapeJsonUrl)
        val thumbUrl = bestImg?.url ?: fallbackDisplay?.takeUnless { isInstagramAvatarUrl(it) }

        if (!videoUrl.isNullOrBlank() && videoUrl.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(videoUrl)) {
            results.putIfAbsent(
                videoUrl,
                ExtractedMedia(
                    url = videoUrl,
                    fileName = guessFileName(videoUrl, isVideo = true, prefix = prefix),
                    isVideo = true,
                    thumbnailUrl = thumbUrl,
                    width = bestVideo?.width,
                    height = bestVideo?.height,
                    author = author,
                    videoVariants = videoCandidates.videoVariants(prefix),
                ),
            )
            return results.values.toList()
        }

        val photoUrl = bestImg?.url ?: fallbackDisplay
        if (!photoUrl.isNullOrBlank() && photoUrl.startsWith("http", ignoreCase = true) &&
            !isStaticJunkAsset(photoUrl) && !isInstagramAvatarUrl(photoUrl)
        ) {
            results.putIfAbsent(
                photoUrl,
                ExtractedMedia(
                    url = photoUrl,
                    fileName = guessFileName(photoUrl, isVideo = false, prefix = prefix),
                    isVideo = false,
                    thumbnailUrl = photoUrl,
                    width = bestImg?.width,
                    height = bestImg?.height,
                    author = author,
                ),
            )
        }
        return results.values.toList()
    }

    private fun extractJsonUsername(json: String): String? {
        return Regex(""""(?:owner|user)"\s*:\s*\{[^{}]*"username"\s*:\s*"([^"]+)"""")
            .find(json)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
    }

    private fun indicatesInstagramVideo(html: String): Boolean {
        return """"is_video"\s*:\s*true""".toRegex().containsMatchIn(html) ||
            """\\"is_video\\"\s*:\s*true""".toRegex().containsMatchIn(html) ||
            "XDTGraphVideo" in html ||
            "GraphVideo" in html ||
            "EmbeddedMediaVideo" in html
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
            val route = segments[postIdx].lowercase(Locale.ROOT)
            // Path segments are percent-decoded and later interpolated into URLs: whitelist them.
            val shortcode = segments.getOrNull(postIdx + 1)?.takeIf(::isSafeShortcode)
            val authorHint = if (postIdx == 1 && segments[0].lowercase(Locale.ROOT) !in IG_RESERVED_PATHS) {
                segments[0].takeIf(::isSafeHandle)
            } else {
                null
            }
            return InstagramTarget(shortcode = shortcode, authorHint = authorHint, route = route)
        }

        val first = segments.first()
        val profile = if (first.lowercase(Locale.ROOT) !in IG_RESERVED_PATHS) first.takeIf(::isSafeHandle) else null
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
            if (isSafeHandle(user)) {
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
            if (isSafeHandle(username) && username.lowercase(Locale.ROOT) !in X_RESERVED_PATHS) {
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
        val resolvedUrl = if (url.contains("vt.tiktok.com", ignoreCase = true) ||
            url.contains("vm.tiktok.com", ignoreCase = true) ||
            url.contains("/t/", ignoreCase = true)
        ) {
            resolveRedirectUrl(url, userAgent = MOBILE_UA)
        } else {
            url
        }
        val html = fetchText(resolvedUrl, desktop = true, includeCookies = true)
        if (html.isNotBlank()) {
            val universal = parseTikTokUniversalHtml(html)
            if (universal.isNotEmpty()) return universal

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
            if (results.isNotEmpty()) return results.values.toList()
        }

        // TikTok's web HTML frequently serves a 1.4 KB JS challenge without video JSON; fall back to TikWM public API.
        val viaApi = extractTikTokViaTikwm(resolvedUrl)
        if (viaApi.isNotEmpty()) return viaApi

        if (html.isNotBlank()) {
            if (resolvedUrl.contains("/@")) {
                val avatarMatch = Regex(""""avatarLarger"\s*:\s*"([^"]+)"""").find(html)
                val avatarUrl = avatarMatch?.groupValues?.get(1)?.let(::unescapeJsonUrl)
                if (!avatarUrl.isNullOrBlank() && avatarUrl.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(avatarUrl)) {
                    return listOf(
                        ExtractedMedia(avatarUrl, guessFileName(avatarUrl, isVideo = false, prefix = "tiktok"), isVideo = false),
                    )
                }
            }
            return parseMetaMedia(html, SocialPlatform.TIKTOK)
        }
        return emptyList()
    }

    private fun extractTikTokViaTikwm(postUrl: String): List<ExtractedMedia> {
        val encoded = URLEncoder.encode(postUrl, "UTF-8")
        val json = fetchText(
            url = "https://www.tikwm.com/api/?url=$encoded&hd=1",
            desktop = true,
            extraHeaders = mapOf("Accept" to "application/json"),
        )
        if (json.isBlank()) return emptyList()
        return parseTikTokTikwmJson(json)
    }

    internal fun parseTikTokTikwmJson(rawJson: String): List<ExtractedMedia> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        if (root.optInt("code", -1) != 0) return emptyList()
        val data = root.optJSONObject("data") ?: return emptyList()

        fun normalizeTikwmUrl(raw: String?): String? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            return when {
                trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                trimmed.startsWith("/") -> "https://www.tikwm.com$trimmed"
                else -> null
            }
        }

        val author = data.optJSONObject("author")?.optString("unique_id")?.takeIf { it.isNotBlank() }
        val prefix = captionedPrefix(listOfNotNull("tiktok", author).joinToString("_"), data.optString("title"))

        // Photo slideshow posts return an images array.
        val images = data.optJSONArray("images")
        if (images != null && images.length() > 0) {
            val out = linkedMapOf<String, ExtractedMedia>()
            for (i in 0 until images.length()) {
                val imgUrl = normalizeTikwmUrl(images.optString(i)) ?: continue
                if (isStaticJunkAsset(imgUrl)) continue
                val baseName = guessFileName(imgUrl, isVideo = false, prefix = "${prefix}_${i + 1}")
                out.putIfAbsent(
                    imgUrl,
                    ExtractedMedia(
                        url = imgUrl,
                        fileName = baseName,
                        isVideo = false,
                        thumbnailUrl = imgUrl,
                        author = author,
                    ),
                )
            }
            if (out.isNotEmpty()) return out.values.toList()
        }

        val videoUrl = listOf("hdplay", "play", "wmplay")
            .asSequence()
            .mapNotNull { normalizeTikwmUrl(data.optString(it)) }
            .firstOrNull { !isStaticJunkAsset(it) }
            ?: return emptyList()
        val coverUrl = listOf("origin_cover", "cover")
            .asSequence()
            .mapNotNull { normalizeTikwmUrl(data.optString(it)) }
            .firstOrNull()
        val rawName = guessFileName(videoUrl, isVideo = true, prefix = prefix)
        val mp4Name = if (rawName.endsWith(".mp4", ignoreCase = true)) rawName else "${rawName.substringBeforeLast('.')}.mp4"
        return listOf(
            ExtractedMedia(
                url = videoUrl,
                fileName = mp4Name,
                isVideo = true,
                thumbnailUrl = coverUrl,
                author = author,
            ),
        )
    }

    internal fun parseTikTokUniversalHtml(html: String): List<ExtractedMedia> {
        val match = TIKTOK_UNIVERSAL_DATA_REGEX.find(html) ?: return emptyList()
        val root = runCatching { JSONObject(match.groupValues[1]) }.getOrNull() ?: return emptyList()
        val itemStruct = root.optJSONObject("__DEFAULT_SCOPE__")
            ?.optJSONObject("webapp.video-detail")
            ?.optJSONObject("itemInfo")
            ?.optJSONObject("itemStruct")
            ?: return emptyList()

        val author = itemStruct.optJSONObject("author")?.optString("uniqueId")?.takeIf { it.isNotBlank() }
        val prefix = captionedPrefix(author?.let { "tiktok_$it" } ?: "tiktok", itemStruct.optString("desc"))
        val results = linkedMapOf<String, ExtractedMedia>()

        val imageList = itemStruct.optJSONObject("imagePost")?.optJSONArray("images")
        if (imageList != null && imageList.length() > 0) {
            for (i in 0 until imageList.length()) {
                val urlList = imageList.optJSONObject(i)?.optJSONObject("imageURL")?.optJSONArray("urlList") ?: continue
                val imgUrl = (0 until urlList.length())
                    .mapNotNull { idx -> urlList.optString(idx).takeIf { it.startsWith("http", ignoreCase = true) } }
                    .firstOrNull { !isStaticJunkAsset(it) }
                    ?: continue
                results.putIfAbsent(
                    imgUrl,
                    ExtractedMedia(
                        url = imgUrl,
                        fileName = guessFileName(imgUrl, isVideo = false, prefix = prefix),
                        isVideo = false,
                        thumbnailUrl = imgUrl,
                        author = author,
                    ),
                )
            }
            if (results.isNotEmpty()) return results.values.toList()
        }

        val video = itemStruct.optJSONObject("video") ?: return emptyList()
        val videoUrl = listOf("playAddr", "downloadAddr")
            .asSequence()
            .mapNotNull { video.optString(it).takeIf { s -> s.isNotBlank() }?.let(::unescapeJsonUrl) }
            .firstOrNull { it.startsWith("http", ignoreCase = true) && !isStaticJunkAsset(it) }
            ?: return emptyList()
        val cover = listOf("originCover", "cover")
            .asSequence()
            .mapNotNull { video.optString(it).takeIf { s -> s.isNotBlank() }?.let(::unescapeJsonUrl) }
            .firstOrNull { it.startsWith("http", ignoreCase = true) }
        val width = video.optInt("width").takeIf { it > 0 }
        val height = video.optInt("height").takeIf { it > 0 }
        return listOf(
            ExtractedMedia(
                url = videoUrl,
                fileName = guessFileName(videoUrl, isVideo = true, prefix = prefix),
                isVideo = true,
                thumbnailUrl = cover,
                width = width,
                height = height,
                author = author,
            ),
        )
    }

    internal fun extractYouTubeVideoId(url: String): String? {
        val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return null
        val host = uri.host.orEmpty().lowercase(Locale.ROOT).removePrefix("www.").removePrefix("m.")
        val segments = uri.path?.split('/')?.filter { it.isNotBlank() }.orEmpty()
        val rawId = when {
            host == "youtu.be" -> segments.firstOrNull()
            host == "youtube.com" || host.endsWith(".youtube.com") -> {
                when (segments.firstOrNull()?.lowercase(Locale.ROOT)) {
                    "watch" -> uri.rawQuery?.split('&')
                        ?.firstOrNull { it.startsWith("v=") }
                        ?.substringAfter("v=")
                        ?.substringBefore('&')
                    "shorts", "live", "embed" -> segments.getOrNull(1)
                    else -> null
                }
            }
            else -> null
        }
        return rawId?.takeIf { YT_ID_REGEX.matches(it) }
    }

    private fun extractYouTubePublic(url: String): List<ExtractedMedia> {
        val videoId = extractYouTubeVideoId(url) ?: return emptyList()
        val payload = JSONObject().apply {
            put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "ANDROID_VR")
                        .put("clientVersion", "1.60.19")
                        .put("deviceMake", "Oculus")
                        .put("deviceModel", "Quest 3")
                        .put("osName", "Android")
                        .put("osVersion", "12L")
                        .put("androidSdkVersion", 32)
                        .put("hl", "en")
                        .put("gl", "US"),
                ),
            )
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }.toString()

        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("User-Agent", YOUTUBE_VR_UA)
            .header("Accept", "application/json")
            .build()

        val playerJson = executeText { request }.orEmpty()

        if (playerJson.isNotBlank()) {
            val fromPlayer = parseYouTubePlayerJson(playerJson)
            if (fromPlayer.isNotEmpty()) return fromPlayer
        }

        val watchHtml = fetchText("https://www.youtube.com/watch?v=$videoId", desktop = true)
        val initialMatch = YT_INITIAL_PLAYER_REGEX.find(watchHtml)?.groupValues?.get(1)
        if (!initialMatch.isNullOrBlank()) {
            val fromHtml = parseYouTubePlayerJson(initialMatch)
            if (fromHtml.isNotEmpty()) return fromHtml
        }
        return emptyList()
    }

    internal fun parseYouTubePlayerJson(json: String): List<ExtractedMedia> {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
        val status = root.optJSONObject("playabilityStatus")?.optString("status")
        if (!status.isNullOrBlank() && status != "OK") return emptyList()

        val details = root.optJSONObject("videoDetails")
        val title = details?.optString("title")?.takeIf { it.isNotBlank() }
        val author = details?.optString("author")?.takeIf { it.isNotBlank() }
        val baseTitle = sanitizeFileStem(title ?: details?.optString("videoId") ?: "youtube_video")
        val thumbs = details?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val bestThumb = (0 until (thumbs?.length() ?: 0))
            .mapNotNull { thumbs?.optJSONObject(it) }
            .maxByOrNull { it.optInt("width") }
            ?.optString("url")
            ?.takeIf { it.startsWith("http", ignoreCase = true) }

        val streamingData = root.optJSONObject("streamingData") ?: return emptyList()
        val results = linkedMapOf<String, ExtractedMedia>()

        val formats = streamingData.optJSONArray("formats")
        (0 until (formats?.length() ?: 0))
            .mapNotNull { formats?.optJSONObject(it) }
            .filter { obj ->
                val u = obj.optString("url")
                val mime = obj.optString("mimeType")
                u.startsWith("http", ignoreCase = true) && mime.contains("video/mp4", ignoreCase = true)
            }
            .sortedByDescending { it.optInt("height") }
            .forEach { fmt ->
                val mediaUrl = fmt.optString("url")
                val w = fmt.optInt("width").takeIf { it > 0 }
                val h = fmt.optInt("height").takeIf { it > 0 }
                val tag = h?.let { "${it}p" } ?: "mp4"
                results.putIfAbsent(
                    mediaUrl,
                    ExtractedMedia(
                        url = mediaUrl,
                        fileName = "${baseTitle}_$tag.mp4",
                        isVideo = true,
                        thumbnailUrl = bestThumb,
                        width = w,
                        height = h,
                        author = author,
                    ),
                )
            }

        val adaptive = streamingData.optJSONArray("adaptiveFormats")
        val bestAudio = (0 until (adaptive?.length() ?: 0))
            .mapNotNull { adaptive?.optJSONObject(it) }
            .filter { obj ->
                val u = obj.optString("url")
                val mime = obj.optString("mimeType")
                u.startsWith("http", ignoreCase = true) && mime.contains("audio/mp4", ignoreCase = true)
            }
            .maxByOrNull { it.optInt("bitrate") }
        if (bestAudio != null) {
            val audioUrl = bestAudio.optString("url")
            results.putIfAbsent(
                audioUrl,
                ExtractedMedia(
                    url = audioUrl,
                    fileName = "${baseTitle}_audio.m4a",
                    isVideo = false,
                    thumbnailUrl = bestThumb,
                    author = author,
                ),
            )
        }

        return results.values.toList()
    }

    private fun sanitizeFileStem(raw: String): String =
        raw.replace(Regex("""[^\p{L}\p{N}_-]+"""), "_")
            .trim('_')
            .take(48)
            .ifBlank { "youtube_video" }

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

    internal fun parseInstagramEmbedHtml(
        html: String,
        authorHint: String? = null,
        requireVideo: Boolean = false,
    ): List<ExtractedMedia> {
        val contextMatch = Regex(""""contextJSON"\s*:\s*"((?:[^"\\]|\\.)+)"""").find(html)
        if (contextMatch != null) {
            val rawEscaped = contextMatch.groupValues[1]
            val decodedContext = runCatching {
                JSONObject("""{"s":"$rawEscaped"}""").getString("s")
            }.getOrElse {
                rawEscaped.replace("""\"""", "\"").replace("""\\""", "\\")
            }
            val fromContext = parseInstagramGqlJson(decodedContext, authorHint)
            if (fromContext.isNotEmpty()) return fromContext
        }

        val videos = linkedMapOf<String, ExtractedMedia>()
        val photos = linkedMapOf<String, ExtractedMedia>()
        val prefix = authorHint?.takeIf { it.isNotBlank() }?.let { "ig_$it" } ?: "instagram"
        val htmlIsVideo = requireVideo || indicatesInstagramVideo(html)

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
                        ExtractedMedia(
                            url = videoUrl,
                            fileName = guessFileName(videoUrl, isVideo = true, prefix = prefix),
                            isVideo = true,
                            author = authorHint,
                        ),
                    )
                }
            }
        }

        if (videos.isNotEmpty()) {
            val coverUrl = Regex(""""display_url"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.get(1)?.let(::unescapeJsonUrl)
                ?.takeUnless { isStaticJunkAsset(it) || isInstagramAvatarUrl(it) }
            return videos.values.map { if (it.thumbnailUrl == null) it.copy(thumbnailUrl = coverUrl) else it }
        }
        if (htmlIsVideo) {
            return emptyList()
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
                        ExtractedMedia(
                            url = imgUrl,
                            fileName = guessFileName(imgUrl, isVideo = false, prefix = prefix),
                            isVideo = false,
                            author = authorHint,
                        ),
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
                    ExtractedMedia(
                        url = rawSrc,
                        fileName = guessFileName(rawSrc, isVideo = false, prefix = prefix),
                        isVideo = false,
                        author = authorHint,
                    ),
                )
            }
        }

        if (photos.isNotEmpty()) {
            val list = photos.values.toList()
            val nonCropped = list.filterNot { isCroppedThumbnailUrl(it.url) }
            return if (nonCropped.isNotEmpty()) nonCropped else list
        }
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
                val imgUrl = normalizeTwitterImageUrl(unescapeJsonUrl(match.groupValues[1]))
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
                val imgUrl = normalizeTwitterImageUrl(unescapeJsonUrl(match.groupValues[1]))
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

    internal fun normalizeTwitterImageUrl(url: String): String {
        if (!url.contains("pbs.twimg.com/media/", ignoreCase = true)) return url
        return if (Regex("""([?&])name=[^&]+""", RegexOption.IGNORE_CASE).containsMatchIn(url)) {
            url.replace(Regex("""([?&])name=[^&]+""", RegexOption.IGNORE_CASE), "$1name=orig")
        } else if ('?' in url) {
            "$url&name=orig"
        } else {
            "$url?name=orig"
        }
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

    suspend fun refreshMedia(source: DownloadSource, previousUrl: String): String? =
        matchRefreshedMedia(source, previousUrl, extract(source.postUrl))

    internal fun matchRefreshedMedia(source: DownloadSource, previousUrl: String, fresh: List<ExtractedMedia>): String? {
        val key = canonicalMediaKey(previousUrl)
        fun matches(url: String, width: Int?, height: Int?) =
            canonicalMediaKey(url) == key && (source.videoWidth == null || source.videoWidth == width) &&
                (source.videoHeight == null || source.videoHeight == height)
        return fresh.filter { source.isVideo == null || it.isVideo == source.isVideo }.flatMap { item ->
            if (item.videoVariants.isEmpty()) {
                listOfNotNull(item.url.takeIf { matches(it, item.width, item.height) })
            } else {
                item.videoVariants.filter { matches(it.url, it.width, it.height) }.map { it.url }
            }
        }.distinct().singleOrNull()
    }

    internal fun canonicalMediaKey(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull() ?: return url.substringBefore('#')
        val host = uri.host.orEmpty().lowercase(Locale.ROOT)
        val path = uri.path.orEmpty()
        if (IG_CDN_DOMAINS.any { host == it || host.endsWith(".$it") }) {
            val cleanedPath = IG_RESIZE_SEG_REGEX.replace(path, "/")
            val leaf = cleanedPath.substringAfterLast('/').substringBefore('.')
            if (leaf.isNotBlank()) return "ig:$leaf"
        }
        return url.substringBefore('#')
    }

    internal fun isStaticJunkAsset(url: String): Boolean {
        // Match host + path only: a query string such as ?q=emoji must not make a real asset "junk".
        val uri = runCatching { URI(url) }.getOrNull()
        val target = if (uri?.host != null) uri.host + uri.path.orEmpty() else url.substringBefore('#').substringBefore('?')
        val lower = target.lowercase(Locale.ROOT)
        return JUNK_ASSET_PATTERNS.any { it in lower }
    }

    private fun hostOf(url: String): String =
        runCatching { URI(url).host.orEmpty() }.getOrDefault("").lowercase(Locale.ROOT).removePrefix("www.")

    internal fun isSafeHandle(value: String): Boolean =
        SAFE_HANDLE_REGEX.matches(value) && !value.all { it == '.' }

    internal fun isSafeShortcode(value: String): Boolean = SAFE_SHORTCODE_REGEX.matches(value)

    // Header values scraped from pages: printable ASCII only, no whitespace or cookie separators.
    private fun safeHeaderValue(value: String?): String? =
        value?.takeIf { v -> v.isNotEmpty() && v.all { it.code in 0x21..0x7E && it != ';' } }

    internal fun resolveRedirectUrl(url: String, userAgent: String = DESKTOP_UA): String = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .header("Accept-Language", "en-US,en;q=0.9")
            .build()
        http.newCall(request).execute().use { response ->
            response.request.url.toString()
        }
    }.getOrDefault(url)

    /** Runs the request built by [build] (inside runCatching); null on build/IO failure or non-2xx. */
    private fun executeText(build: () -> Request): String? = runCatching {
        http.newCall(build()).execute().use { response ->
            if (!response.isSuccessful) null else response.body?.source()?.let(::readBoundedUtf8).orEmpty()
        }
    }.getOrNull()

    private fun fetchText(
        url: String,
        desktop: Boolean = true,
        userAgent: String = if (desktop) DESKTOP_UA else MOBILE_UA,
        includeCookies: Boolean = false,
        extraHeaders: Map<String, String> = emptyMap(),
    ): String {
        // Callers treat "" as "nothing fetched"; failures (bad URL, IO, non-2xx) all map to null in executeText.
        return executeText {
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
            builder.build()
        }.orEmpty()
    }

    private fun readBoundedUtf8(source: BufferedSource, maxBytes: Long = MAX_TEXT_BYTES): String {
        val buffer = okio.Buffer()
        var total = 0L
        while (total < maxBytes) {
            val toRead = minOf(8192L, maxBytes - total)
            val read = source.read(buffer, toRead)
            if (read == -1L) break
            total += read
        }
        return buffer.readUtf8()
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

    private fun unescapeJsonUrl(value: String): String {
        // Decode real JSON escapes (\uXXXX, \/) first; a raw quote would break out of the literal, so skip it.
        val decoded = if ('\\' in value && '"' !in value) {
            runCatching { JSONObject("{\"s\":\"$value\"}").getString("s") }.getOrNull()
        } else {
            null
        }
        return legacyUnescapeJsonUrl(decoded ?: value)
    }

    private fun legacyUnescapeJsonUrl(value: String): String = value
        .replace("""\\/""", "/")
        .replace("""\/""", "/")
        .replace("""\\u0026""", "&")
        .replace("""\u0026""", "&")
        .replace("""\u002F""", "/")
        .replace("""\u002f""", "/")
        .replace("&amp;", "&")
        .trim()

    /** Social CDN names are opaque ids, so [prefix] (author + caption) names the file; direct links keep their own name. */
    private fun guessFileName(url: String, isVideo: Boolean, prefix: String? = null): String {
        val segment = runCatching { URI(url).path.trimEnd('/').substringAfterLast('/') }
            .getOrNull()
            ?.takeIf { it.isNotBlank() && '.' in it }
        if (prefix != null) {
            val ext = segment?.substringAfterLast('.')?.lowercase(Locale.ROOT)
                ?.takeIf { !isVideo && it in PHOTO_EXTENSIONS } ?: if (isVideo) "mp4" else "jpg"
            val id = (canonicalMediaKey(url).hashCode() and 0x7FFFFFFF).toString(36)
            return "${prefix}_$id.$ext"
        }
        if (segment != null) {
            if (isVideo && !segment.endsWith(".mp4", ignoreCase = true)) {
                val base = segment.substringBeforeLast('.')
                if (base.isNotBlank()) return "$base.mp4"
            }
            return segment
        }
        val ext = if (isVideo) "mp4" else "jpg"
        return "luna_media_${System.currentTimeMillis()}.$ext"
    }

    private companion object {
        val PHOTO_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "heic", "heif")
        const val MAX_PROFILE_MEDIA = 12
        const val MAX_TEXT_BYTES = 2L * 1024L * 1024L
        const val MAX_SJS_CHUNK_BYTES = 4L * 1024L * 1024L
        const val MAX_SJS_SCAN_BYTES = 16L * 1024L * 1024L
        const val MOBILE_UA =
            "Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        const val MOBILE_API_UA =
            "Instagram 275.0.0.27.98 Android (33/13; 280dpi; 720x1423; Xiaomi; Redmi 7; onclite; qcom; en_US; 458229237)"
        const val CRAWLER_UA =
            "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"
        const val GOOGLEBOT_UA =
            "Googlebot/2.1 (+http://www.google.com/bot.html)"
        const val YOUTUBE_VR_UA =
            "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
        val YT_ID_REGEX = Regex("""^[A-Za-z0-9_-]{11}$""")
        val YT_INITIAL_PLAYER_REGEX = Regex("""ytInitialPlayerResponse\s*=\s*(\{.+?\})\s*;""", RegexOption.DOT_MATCHES_ALL)
        val TIKTOK_UNIVERSAL_DATA_REGEX = Regex(
            """<script\b[^>]*id=["']__UNIVERSAL_DATA_FOR_REHYDRATION__["'][^>]*>\s*(\{.+?\})\s*</script>""",
            RegexOption.DOT_MATCHES_ALL,
        )
        const val IG_SHORTCODE_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val SIZE_TOKEN = Regex("""_[ps](\d+)x(\d+)""")
        val CROPPED_STP_REGEX = Regex(
            """(?:stp=(?:[^&]*_)?c\d|stp%3D(?:[^&%]*_)?c\d|/c\d+\.\d+\.\d+\.\d+[a-z]?/|[&_]c\d+\.\d+\.\d+\.\d+)""",
            RegexOption.IGNORE_CASE,
        )
        val IG_RESIZE_SEG_REGEX = Regex("""/[sp]\d+x\d+/|/c\d+\.\d+\.\d+\.\d+[a-z]?/""", RegexOption.IGNORE_CASE)
        val SCRIPT_END_BYTES = "</script>".encodeUtf8()
        val SJS_SCRIPT_REGEX = Regex("""<script\b[^>]*\bdata-sjs[^>]*>(\{.+?\})</script>""", RegexOption.DOT_MATCHES_ALL)

        val EMBED_HEADERS = mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.9",
            "Cache-Control" to "max-age=0",
            "Sec-Fetch-Dest" to "document",
            "Sec-Fetch-Mode" to "navigate",
            "Sec-Fetch-Site" to "none",
            "Sec-Fetch-User" to "?1",
            "Upgrade-Insecure-Requests" to "1",
        )
        val MOBILE_API_HEADERS = mapOf(
            "x-ig-app-id" to "936619743392459",
            "x-ig-app-locale" to "en_US",
            "x-ig-device-locale" to "en_US",
            "x-ig-mapped-locale" to "en_US",
            "x-fb-http-engine" to "Liger",
            "x-fb-client-ip" to "True",
            "x-fb-server-cluster" to "True",
            "Accept" to "*/*",
        )

        val SAFE_HANDLE_REGEX = Regex("^[A-Za-z0-9._-]{1,64}$")
        val SAFE_SHORTCODE_REGEX = Regex("^[A-Za-z0-9_-]{1,11}$")
        val IG_CDN_DOMAINS = listOf("fbcdn.net", "cdninstagram.com")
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
