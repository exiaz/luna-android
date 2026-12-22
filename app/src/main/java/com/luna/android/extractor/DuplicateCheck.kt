package com.luna.android.extractor

import com.luna.android.engine.EngineStatus
import com.luna.android.service.TrackedDownload
import java.net.URI
import java.util.Locale

private val POST_ID_REGEX = Regex("""/(?:p|reels?|tv|video|photo|status|post|pin|shorts|live|embed)/([\w-]{5,})""")
private val SIGNED_CDN_HOSTS = listOf("cdninstagram.com", "fbcdn.net", "tiktokcdn.com", "tiktokcdn-us.com", "twimg.com")

/** Identity of a post or media URL without tracking parameters and expiring CDN signatures. */
internal fun duplicateKey(url: String): String {
    val plain = url.substringBefore('#')
    val uri = runCatching { URI(plain) }.getOrNull() ?: return plain
    val host = uri.host.orEmpty().lowercase(Locale.ROOT)
    val path = uri.path.orEmpty().trimEnd('/')
    val platform = UrlExtractor.classifyPlatform(plain)
    if (platform == SocialPlatform.DIRECT) {
        val leaf = path.substringAfterLast('/').substringBefore('~').substringBefore('.')
        val signed = SIGNED_CDN_HOSTS.any { host == it || host.endsWith(".$it") }
        return if (signed && leaf.length >= 8) "media:$leaf" else plain
    }
    val postId = when {
        platform == SocialPlatform.YOUTUBE && path == "/watch" ->
            uri.rawQuery.orEmpty().split('&').firstOrNull { it.startsWith("v=") }?.removePrefix("v=")
        host == "youtu.be" -> path.removePrefix("/")
        // Facebook ids can live in the query, so its links are compared as they are.
        platform == SocialPlatform.FACEBOOK -> null
        else -> POST_ID_REGEX.find(path)?.groupValues?.get(1)
    }
    return if (postId.isNullOrBlank()) plain else "$platform:$postId"
}

/**
 * The queued or saved download that already covers [url]. Pass [singlePostUrl] only when the post holds one
 * item: in a carousel the same post legitimately yields several different files.
 */
internal fun List<TrackedDownload>.findDuplicate(url: String, singlePostUrl: String? = null): TrackedDownload? {
    val key = duplicateKey(url)
    val postKey = singlePostUrl?.let(::duplicateKey)
    return firstOrNull { item ->
        item.status != EngineStatus.FAILED && item.status != EngineStatus.LINK_EXPIRED &&
            (duplicateKey(item.url).let { it == key || it == postKey } ||
                (postKey != null && item.source?.let { duplicateKey(it.postUrl) } == postKey))
    }
}
