package com.luna.android.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import android.webkit.CookieManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import com.luna.android.ui.theme.LunaIcons
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.luna.android.ui.theme.LunaTheme
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object SnifferThumbnailCache {
    private val cache = object : LruCache<String, ImageBitmap>(48) {}

    fun get(url: String): ImageBitmap? = cache.get(url)
    fun put(url: String, bitmap: ImageBitmap) {
        cache.put(url, bitmap)
    }
}

@Composable
internal fun NetworkThumbnail(
    url: String?,
    isVideo: Boolean,
    modifier: Modifier = Modifier,
    fallbackIcon: ImageVector? = null,
) {
    val colors = LunaTheme.colors
    val normalizedUrl = remember(url) {
        url?.trim()
            ?.replace("{w}", "300")
            ?.replace("{h}", "300")
            ?.replace("{f}", "jpg")
    }
    var bitmap by remember(normalizedUrl) { mutableStateOf(normalizedUrl?.let(SnifferThumbnailCache::get)) }

    LaunchedEffect(normalizedUrl) {
        if (normalizedUrl.isNullOrBlank() || bitmap != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(normalizedUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 6_000
                    readTimeout = 6_000
                    setRequestProperty("User-Agent", CHROME_MOBILE_UA)
                    runCatching { CookieManager.getInstance().getCookie(normalizedUrl) }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?.let { setRequestProperty("Cookie", it) }
                }
                try {
                    if (conn.responseCode !in 200..299) return@runCatching null
                    val contentLength = conn.contentLengthLong
                    if (contentLength > MAX_THUMBNAIL_BYTES) return@runCatching null
                    val bytes = conn.inputStream.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val read = input.read(buf)
                            if (read == -1) break
                            total += read
                            if (total > MAX_THUMBNAIL_BYTES) return@runCatching null
                            out.write(buf, 0, read)
                        }
                        out.toByteArray()
                    }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / sample > 240 || bounds.outHeight / sample > 240) {
                        sample *= 2
                    }
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
        if (loaded != null) {
            SnifferThumbnailCache.put(normalizedUrl, loaded)
            bitmap = loaded
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Icon(
            imageVector = fallbackIcon ?: if (isVideo) LunaIcons.Videocam else LunaIcons.Image,
            contentDescription = null,
            tint = colors.muted,
            modifier = Modifier.size(22.dp),
        )
    }
}

private const val MAX_THUMBNAIL_BYTES = 6L * 1024L * 1024L
