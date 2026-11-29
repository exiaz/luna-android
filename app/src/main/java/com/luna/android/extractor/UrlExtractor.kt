package com.luna.android.extractor

import java.net.URI
import java.util.Locale

enum class SocialPlatform {
    INSTAGRAM,
    TIKTOK,
    X,
    THREADS,
    PINTEREST,
    FACEBOOK,
    DIRECT,
}

object UrlExtractor {
    private val URL_REGEX = Regex("""https?://[^\s"'<>\]\)]+""", RegexOption.IGNORE_CASE)

    fun extractFirstHttpUrl(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val match = URL_REGEX.find(text) ?: return null
        return match.value.trimEnd('.', ',', ';', '!', '?', ')', ']')
    }

    fun classifyPlatform(url: String): SocialPlatform {
        val host = runCatching { URI(url).host.orEmpty() }
            .getOrDefault("")
            .lowercase(Locale.ROOT)
            .removePrefix("www.")
            .removePrefix("m.")

        return when {
            host == "instagram.com" || host.endsWith(".instagram.com") || host == "instagr.am" ->
                SocialPlatform.INSTAGRAM
            host == "tiktok.com" || host.endsWith(".tiktok.com") || host == "vt.tiktok.com" ->
                SocialPlatform.TIKTOK
            host == "x.com" || host == "twitter.com" || host.endsWith(".twitter.com") || host == "t.co" ->
                SocialPlatform.X
            host == "threads.net" || host.endsWith(".threads.net") || host == "threads.com" ->
                SocialPlatform.THREADS
            host == "pinterest.com" || host.endsWith(".pinterest.com") || host == "pin.it" ->
                SocialPlatform.PINTEREST
            host == "facebook.com" || host.endsWith(".facebook.com") || host == "fb.watch" ->
                SocialPlatform.FACEBOOK
            else -> SocialPlatform.DIRECT
        }
    }
}
