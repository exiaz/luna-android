package com.luna.android.ui.components

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.sp
import com.luna.android.storage.PhotoDownloadFormat
import java.net.URI
import java.util.Locale

internal val MEDIA_SNIFF_REGEX = Regex("""\.(mp4|m3u8|webm|jpg|jpeg|png|webp)(\?|$)""", RegexOption.IGNORE_CASE)
internal val VIDEO_SNIFF_REGEX = Regex("""\.(mp4|m3u8|webm)(\?|$)""", RegexOption.IGNORE_CASE)
internal val SNIFF_JUNK_PATTERNS = listOf(
    "static.cdninstagram.com",
    "/rsrc.php/",
    "/static/",
    "favicon",
    "sprite",
    "emoji",
    "blank.gif",
    "1x1",
)
private val SNIFFER_RESERVED_HANDLES = setOf(
    "p", "reel", "reels", "tv", "share", "stories", "explore", "accounts",
    "direct", "api", "about", "legal", "developer", "directory", "nametag",
    "home", "search", "notifications", "messages", "settings", "compose", "i",
    "foryou", "following", "live", "upload",
)
internal const val CHROME_MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.200 Mobile Safari/537.36"
enum class SnifferMediaFilter(val label: String) {
    ALL("All"),
    PHOTO("Photos"),
    VIDEO("Video"),
}

data class DetectedMediaItem(
    val url: String,
    val thumbnailUrl: String? = null,
    val author: String? = null,
    val caption: String? = null,
    val isVideo: Boolean = false,
    val isAvatar: Boolean = false,
    val width: Int? = null,
    val height: Int? = null,
    val sourceHost: String = "",
    val detectedAtMs: Long = System.currentTimeMillis(),
    val fromApi: Boolean = false,
) {
    fun suggestedFileName(photoFormat: PhotoDownloadFormat): String {
        val handle = author?.removePrefix("@")?.takeIf { it.isNotBlank() }
        val hostTag = sourceHost.substringBefore('.').takeIf { it.isNotBlank() } ?: "luna"
        val prefix = if (handle != null) "${hostTag}_$handle" else hostTag
        val ext = if (isVideo) "mp4" else photoExtensionFromUrl(url) ?: photoFormat.extension
        val hash = (url.hashCode() and 0x7FFFFFFF).toString(36)
        return "${prefix}_$hash.$ext"
    }
}

private val SNIFF_PHOTO_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "gif", "avif", "heic", "heif", "bmp")

private fun photoExtensionFromUrl(url: String): String? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val format = uri.rawQuery.orEmpty().split('&')
        .firstOrNull { it.startsWith("format=", ignoreCase = true) }
        ?.substringAfter('=')
        ?.lowercase(Locale.ROOT)
    val pathExtension = uri.path.orEmpty().substringAfterLast('/').substringAfterLast('.', "").lowercase(Locale.ROOT)
    return format?.takeIf { it in SNIFF_PHOTO_EXTENSIONS }
        ?: pathExtension.takeIf { it in SNIFF_PHOTO_EXTENSIONS }
}

private val SNIFF_SIZE_TOKEN_REGEX = Regex("""_[ps](\d+)x(\d+)""")
private val SNIFF_CROPPED_STP_REGEX = Regex(
    """(?:stp=(?:[^&]*_)?c\d|stp%3D(?:[^&%]*_)?c\d|/c\d+\.\d+\.\d+\.\d+[a-z]?/|[&_]c\d+\.\d+\.\d+\.\d+)""",
    RegexOption.IGNORE_CASE,
)
private val SNIFF_LOW_RES_REGEX = Regex("""(?:^|[/_?&])(?:s150x150|s240x240|s320x320|p150x150|p240x240|p320x320)""", RegexOption.IGNORE_CASE)
private val SNIFF_IG_RESIZE_SEG_REGEX = Regex("""/[sp]\d+x\d+/|/c\d+\.\d+\.\d+\.\d+[a-z]?/""", RegexOption.IGNORE_CASE)

internal fun isCroppedThumbnailUrl(url: String): Boolean =
    SNIFF_CROPPED_STP_REGEX.containsMatchIn(url)

internal fun isLowResSniffThumbnail(url: String): Boolean =
    isCroppedThumbnailUrl(url) || SNIFF_LOW_RES_REGEX.containsMatchIn(url)

internal fun stripByteRangeParams(url: String): String? {
    val lower = url.lowercase(Locale.ROOT)
    if (".mp4" !in lower) return null
    if ("audio" in lower || "init" in lower) return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val query = uri.rawQuery ?: return url
    val kept = query.split('&')
        .filter { param ->
            val key = param.substringBefore('=').lowercase(Locale.ROOT)
            key != "bytestart" && key != "byteend" && key != "range"
        }
    val newQuery = if (kept.isEmpty()) null else kept.joinToString("&")
    return URI(uri.scheme, uri.rawAuthority, uri.rawPath, newQuery, null).toString()
}

internal fun canonicalMediaKey(url: String): String {
    val uri = runCatching { URI(url) }.getOrNull() ?: return url.substringBefore('#')
    val host = uri.host.orEmpty().lowercase(Locale.ROOT)
    val path = uri.path.orEmpty()
    if (host.contains("fbcdn.net") || host.contains("cdninstagram.com")) {
        val cleanedPath = SNIFF_IG_RESIZE_SEG_REGEX.replace(path, "/")
        val leaf = cleanedPath.substringAfterLast('/').substringBefore('.')
        if (leaf.isNotBlank()) return "ig:$leaf"
    }
    if (host.contains("pbs.twimg.com") && path.startsWith("/media/")) {
        val stem = path.substringAfter("/media/").substringBefore('.')
        if (stem.isNotBlank()) return "x:$stem"
    }
    return url.substringBefore('#')
}

private val instagramMediaCdnDomains = listOf("cdninstagram.com", "fbcdn.net")

internal fun postMediaQueueKey(url: String): String {
    val uri = runCatching { URI(url) }.getOrNull() ?: return url
    if (uri.scheme != "https" || uri.port != -1 || uri.rawUserInfo != null) return url
    val host = uri.host?.lowercase(Locale.ROOT) ?: return url
    val cdnDomain = instagramMediaCdnDomains.firstOrNull { host == it || host.endsWith(".$it") } ?: return url
    val path = uri.rawPath?.takeIf { it.isNotEmpty() } ?: return url
    val params = uri.rawQuery?.split('&') ?: return url
    // Keep the full path and rendition parameters when the CDN rotates a signature.
    val renditionParams = params.filterNot { it.startsWith("oh=") || it.startsWith("oe=") || it.startsWith("_nc_gid=") }
    if (params.size == renditionParams.size) return url
    return buildString {
        append("https://").append(cdnDomain).append(path)
        if (renditionParams.isNotEmpty()) append('?').append(renditionParams.joinToString("&"))
    }
}

internal fun mediaQualityScore(item: DetectedMediaItem): Long {
    val size = SNIFF_SIZE_TOKEN_REGEX.find(item.url)?.groupValues
    val w = item.width?.takeIf { it > 0 }
        ?: size?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
    val h = item.height?.takeIf { it > 0 }
        ?: size?.get(2)?.toIntOrNull()?.takeIf { it > 0 }
    // One known side (e.g. a srcset "w" descriptor): assume a square for the other.
    val sw = w ?: h
    val sh = h ?: w
    // shortcut: a URL with no size info is assumed to be the un-resized original (4096px), unless it looks
    // like a low-res thumbnail; upgrade when the real size can be probed cheaply.
    var score = when {
        sw != null && sh != null -> 2L * sw * sh
        isLowResSniffThumbnail(item.url) -> 0L
        else -> 2L * 4096 * 4096
    }
    if (item.isVideo) score += 2_000_000_000L
    if (isCroppedThumbnailUrl(item.url)) score -= 10_000_000_000L // crop is known-bad; unknown size still ranks above it
    if (item.fromApi) score += 1L
    return score
}

internal fun mergeDetectedMedia(
    existing: DetectedMediaItem,
    incoming: DetectedMediaItem,
    activeAccount: String?,
): DetectedMediaItem {
    val winner = if (mediaQualityScore(incoming) > mediaQualityScore(existing)) incoming else existing
    val other = if (winner === incoming) existing else incoming
    return winner.copy(
        thumbnailUrl = incoming.thumbnailUrl ?: existing.thumbnailUrl,
        author = incoming.author ?: existing.author ?: activeAccount,
        caption = incoming.caption ?: existing.caption,
        isVideo = winner.isVideo || other.isVideo,
        isAvatar = winner.isAvatar || other.isAvatar,
        fromApi = winner.fromApi || other.fromApi,
    )
}

internal fun isAvatarMediaUrl(url: String, width: Int? = null, height: Int? = null): Boolean {
    val lower = url.lowercase(Locale.ROOT)
    if ("t51.2885-19" in lower ||
        "t51.82787-19" in lower ||
        "s150x150" in lower ||
        "p150x150" in lower ||
        "c0.0.150.150" in lower ||
        "profile_images" in lower
    ) {
        return true
    }
    if (width != null && height != null && width > 0 && height > 0) {
        if (width <= 160 && height <= 160) return true
    }
    return false
}

internal fun normalizeAuthor(raw: String?): String? {
    val cleaned = raw?.trim()?.removePrefix("@")?.trim()?.lowercase(Locale.ROOT) ?: return null
    if (cleaned.isEmpty() || cleaned in SNIFFER_RESERVED_HANDLES) return null
    if (!cleaned.all { it.isLetterOrDigit() || it == '.' || it == '_' }) return null
    return "@$cleaned"
}

internal fun extractAccountFromUrl(url: String): String? {
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val segments = uri.path?.split('/')?.filter { it.isNotBlank() }.orEmpty()
    if (segments.isEmpty()) return null
    val first = segments.first()
    return normalizeAuthor(first)
}
internal fun hostOf(url: String?): String? =
    runCatching { URI(url.orEmpty()).host }.getOrNull()?.removePrefix("www.")?.lowercase(Locale.ROOT)
