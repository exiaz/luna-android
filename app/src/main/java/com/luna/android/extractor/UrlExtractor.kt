package com.luna.android.extractor

import java.net.URI
import java.util.Locale

enum class SocialPlatform {
    INSTAGRAM,
    TIKTOK,
    YOUTUBE,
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
            host == "tiktok.com" || host.endsWith(".tiktok.com") ||
                host == "vt.tiktok.com" || host == "vm.tiktok.com" ->
                SocialPlatform.TIKTOK
            host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be" ->
                SocialPlatform.YOUTUBE
            host == "x.com" || host == "mobile.x.com" || host == "twitter.com" || host.endsWith(".twitter.com") || host == "t.co" ->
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

    fun isGrabbableSocialUrl(url: String): Boolean {
        val platform = classifyPlatform(url)
        if (platform == SocialPlatform.DIRECT) return isDirectDownloadFileUrl(url)
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val segments = uri.path
            ?.split('/')
            ?.filter { it.isNotBlank() }
            .orEmpty()
        if (segments.isEmpty()) return false
        val first = segments.first().lowercase(Locale.ROOT)
        return when (platform) {
            // /reels/ alone is the feed; /reels/<code>/ is a post.
            SocialPlatform.INSTAGRAM -> if (first == "reels") segments.size >= 2 else first !in NON_GRABBABLE_IG_ROOTS
            SocialPlatform.X -> first !in NON_GRABBABLE_X_ROOTS
            SocialPlatform.TIKTOK -> first !in NON_GRABBABLE_TIKTOK_ROOTS
            SocialPlatform.YOUTUBE -> isGrabbableYouTubeUri(uri, segments)
            else -> true
        }
    }

    fun isDirectDownloadFileUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false
        val lastSegment = uri.path
            ?.trimEnd('/')
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
            ?: return false
        val ext = lastSegment.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext.isNotEmpty() && ext in DIRECT_DOWNLOAD_EXTS
    }

    fun isSupportedMusicUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host.orEmpty().lowercase(Locale.ROOT).removePrefix("www.").removePrefix("m.")
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        return when (host) {
            "open.spotify.com" -> path.startsWith("/track/") || path.startsWith("/album/") || path.startsWith("/playlist/")
            "tidal.com", "listen.tidal.com" ->
                path.startsWith("/track/") || path.startsWith("/album/") || path.startsWith("/playlist/") || path.startsWith("/browse/")
            "open.qobuz.com", "play.qobuz.com", "qobuz.com" ->
                path.startsWith("/track/") || path.startsWith("/album/") || path.startsWith("/playlist/")
            "deezer.com" -> path.startsWith("/track/") || path.startsWith("/album/") || path.startsWith("/playlist/")
            "dzr.page.link" -> path.length > 1
            "music.apple.com" -> path.contains("/album/") || path.contains("/song/") || path.contains("/playlist/")
            "music.youtube.com" -> (path == "/watch" && uri.rawQuery?.split('&')?.any { it.startsWith("v=") && it.length > 2 } == true) ||
                (path == "/playlist" && uri.rawQuery?.split('&')?.any { it.startsWith("list=") && it.length > 5 } == true)
            "soundcloud.com", "on.soundcloud.com" -> path.length > 1
            else -> false
        }
    }

    private fun isGrabbableYouTubeUri(uri: URI, segments: List<String>): Boolean {
        val host = uri.host.orEmpty().lowercase(Locale.ROOT).removePrefix("www.").removePrefix("m.")
        if (host == "youtu.be") return segments.firstOrNull()?.isNotBlank() == true
        val first = segments.firstOrNull()?.lowercase(Locale.ROOT) ?: return false
        return when (first) {
            "watch" -> uri.rawQuery?.split('&')?.any { it.startsWith("v=") && it.length > 2 } == true
            "shorts", "live", "embed" -> segments.getOrNull(1)?.isNotBlank() == true
            else -> false
        }
    }

    private val DIRECT_DOWNLOAD_EXTS = setOf(
        "mp4", "mkv", "webm", "mov", "m4v", "avi", "3gp",
        "mp3", "flac", "m4a", "wav", "opus", "ogg", "aac",
        "jpg", "jpeg", "png", "webp", "gif", "heic", "avif",
        "pdf", "zip", "rar", "7z", "gz", "tar", "xz",
        "apk", "iso", "dmg", "exe", "msi", "epub", "cbz",
    )

    private val NON_GRABBABLE_IG_ROOTS = setOf(
        "explore", "direct", "accounts", "reels", "about", "legal", "developer", "directory", "nametag",
    )
    private val NON_GRABBABLE_X_ROOTS = setOf(
        "home", "explore", "notifications", "messages", "search", "settings", "compose", "i",
    )
    private val NON_GRABBABLE_TIKTOK_ROOTS = setOf(
        "foryou", "following", "explore", "live", "messages", "upload", "search",
    )
}
