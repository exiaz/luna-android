package com.luna.android.extractor

import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class ExtractedMedia(
    val url: String,
    val fileName: String,
    val isVideo: Boolean,
)

class Tier1SocialExtractor(
    private val client: OkHttpClient,
) {
    suspend fun extract(url: String): List<ExtractedMedia> = withContext(Dispatchers.IO) {
        val platform = UrlExtractor.classifyPlatform(url)
        if (platform == SocialPlatform.DIRECT) {
            return@withContext listOf(ExtractedMedia(url, guessFileName(url, isVideo = false), isVideo = false))
        }

        val request = Request.Builder()
            .url(url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
            )
            .build()

        val html = runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use ""
                response.body?.string().orEmpty()
            }
        }.getOrDefault("")

        if (html.isBlank()) {
            return@withContext listOf(ExtractedMedia(url, guessFileName(url, isVideo = true), isVideo = true))
        }

        parseMetaMedia(html, platform).ifEmpty {
            listOf(ExtractedMedia(url, guessFileName(url, isVideo = true), isVideo = true))
        }
    }

    internal fun parseMetaMedia(html: String, platform: SocialPlatform): List<ExtractedMedia> {
        val results = linkedMapOf<String, ExtractedMedia>()
        val videoTags = listOf("og:video:secure_url", "og:video", "twitter:player:stream")
        val imageTags = listOf("og:image:secure_url", "og:image", "twitter:image")

        for (tag in videoTags) {
            for (mediaUrl in findMetaContents(html, tag)) {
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

    private fun guessFileName(url: String, isVideo: Boolean, prefix: String = "luna"): String {
        val segment = runCatching { URI(url).path.trimEnd('/').substringAfterLast('/') }
            .getOrNull()
            ?.takeIf { it.isNotBlank() && '.' in it }
        if (segment != null) return segment
        val ext = if (isVideo) "mp4" else "jpg"
        return "${prefix}_media_${System.currentTimeMillis()}.$ext"
    }
}
