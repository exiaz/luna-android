package com.luna.android.ui.components

import android.webkit.JavascriptInterface
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import java.net.URI
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal class LunaSnifferBridge(
    private val onMediaBatch: (List<DetectedMediaItem>) -> Unit,
    private val onActiveAccount: (String?) -> Unit,
    // Top-frame script guard + trusted-host check + strict http(s) scheme/host validation below.
    private val isTrusted: () -> Boolean = { true },
) {
    @JavascriptInterface
    fun postMedia(jsonPayload: String) {
        if (!isTrusted()) return
        val array = runCatching { JSONArray(jsonPayload) }.getOrNull() ?: return
        val items = buildList {
            for (i in 0 until array.length()) {
                val obj: JSONObject = array.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (!url.startsWith("https://", ignoreCase = true) && !url.startsWith("http://", ignoreCase = true)) continue
                val host = runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
                if (host.isBlank()) continue
                val lower = url.lowercase(Locale.ROOT)
                if (SNIFF_JUNK_PATTERNS.any { it in lower }) continue
                val isVideo = obj.optBoolean("isVideo", VIDEO_SNIFF_REGEX.containsMatchIn(lower))
                val thumb = obj.optString("poster").trim().takeIf {
                    it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
                } ?: if (!isVideo) url else null
                val width = obj.optInt("width", 0).takeIf { it > 0 }
                val height = obj.optInt("height", 0).takeIf { it > 0 }
                val author = normalizeAuthor(obj.optString("author"))
                val caption = obj.optString("caption").trim().takeIf { it.isNotBlank() }?.take(140)
                val isAvatar = obj.optBoolean("isAvatar", false) || isAvatarMediaUrl(url, width, height)
                val fromApi = obj.optBoolean("fromApi", false)
                add(
                    DetectedMediaItem(
                        url = url,
                        thumbnailUrl = thumb,
                        author = author,
                        caption = caption,
                        isVideo = isVideo,
                        isAvatar = isAvatar,
                        width = width,
                        height = height,
                        sourceHost = host,
                        fromApi = fromApi,
                    ),
                )
            }
        }
        if (items.isNotEmpty()) {
            onMediaBatch(items)
        }
    }

    @JavascriptInterface
    fun postAccount(handle: String?) {
        if (!isTrusted()) return
        onActiveAccount(normalizeAuthor(handle))
    }
}
