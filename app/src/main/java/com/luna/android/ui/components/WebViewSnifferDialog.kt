package com.luna.android.ui.components

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.util.LruCache
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luna.android.extractor.UrlExtractor
import com.luna.android.storage.PhotoDownloadFormat
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val MEDIA_SNIFF_REGEX = Regex("""\.(mp4|m3u8|webm|jpg|jpeg|png|webp)(\?|$)""", RegexOption.IGNORE_CASE)
private val VIDEO_SNIFF_REGEX = Regex("""\.(mp4|m3u8|webm)(\?|$)""", RegexOption.IGNORE_CASE)
private val SNIFF_JUNK_PATTERNS = listOf(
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
private const val CHROME_MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.200 Mobile Safari/537.36"

private object SnifferThumbnailCache {
    private val cache = object : LruCache<String, ImageBitmap>(48) {}

    fun get(url: String): ImageBitmap? = cache.get(url)
    fun put(url: String, bitmap: ImageBitmap) {
        cache.put(url, bitmap)
    }
}

enum class SnifferMediaFilter(val label: String) {
    ALL("Semua"),
    PHOTO("Foto"),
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
) {
    fun suggestedFileName(photoFormat: PhotoDownloadFormat): String {
        val handle = author?.removePrefix("@")?.takeIf { it.isNotBlank() }
        val hostTag = sourceHost.substringBefore('.').takeIf { it.isNotBlank() } ?: "luna"
        val prefix = if (handle != null) "${hostTag}_$handle" else hostTag
        val ext = if (isVideo) "mp4" else photoFormat.extension
        val hash = (url.hashCode() and 0x7FFFFFFF).toString(36)
        return "${prefix}_$hash.$ext"
    }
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

private class LunaSnifferBridge(
    private val onMediaBatch: (List<DetectedMediaItem>) -> Unit,
    private val onActiveAccount: (String?) -> Unit,
) {
    @JavascriptInterface
    fun postMedia(jsonPayload: String) {
        val array = runCatching { JSONArray(jsonPayload) }.getOrNull() ?: return
        val items = buildList {
            for (i in 0 until array.length()) {
                val obj: JSONObject = array.optJSONObject(i) ?: continue
                val url = obj.optString("url").trim()
                if (!url.startsWith("http", ignoreCase = true)) continue
                val lower = url.lowercase(Locale.ROOT)
                if (SNIFF_JUNK_PATTERNS.any { it in lower }) continue
                val isVideo = obj.optBoolean("isVideo", VIDEO_SNIFF_REGEX.containsMatchIn(lower))
                val thumb = obj.optString("poster").trim().takeIf { it.startsWith("http", ignoreCase = true) }
                    ?: if (!isVideo) url else null
                val width = obj.optInt("width", 0).takeIf { it > 0 }
                val height = obj.optInt("height", 0).takeIf { it > 0 }
                val author = normalizeAuthor(obj.optString("author"))
                val caption = obj.optString("caption").trim().takeIf { it.isNotBlank() }?.take(140)
                val isAvatar = obj.optBoolean("isAvatar", false) || isAvatarMediaUrl(url, width, height)
                val host = runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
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
        onActiveAccount(normalizeAuthor(handle))
    }
}

private const val DOM_SCANNER_JS = """
(function() {
  if (window.__lunaSnifferInstalled) {
    if (window.__lunaScanNow) window.__lunaScanNow();
    return;
  }
  window.__lunaSnifferInstalled = true;

  var reserved = new Set([
    'p','reel','reels','tv','share','stories','explore','accounts',
    'direct','api','about','legal','developer','directory','nametag',
    'home','search','notifications','messages','settings','compose','i'
  ]);

  function cleanHandle(raw) {
    if (!raw) return '';
    var h = String(raw).trim().replace(/^@/, '').toLowerCase();
    if (!h || reserved.has(h) || !/^[a-z0-9._]{1,40}$/.test(h)) return '';
    return h;
  }

  function findAuthorFor(el) {
    var article = el.closest ? el.closest('article') : null;
    var root = article || document.querySelector('main') || document;
    var headerLinks = root.querySelectorAll('header a[href^="/"], a[role="link"][href^="/"]');
    for (var i = 0; i < headerLinks.length; i++) {
      var href = headerLinks[i].getAttribute('href') || '';
      var seg = href.split('/').filter(Boolean)[0] || '';
      var h = cleanHandle(seg);
      if (h) return h;
      var txt = cleanHandle(headerLinks[i].textContent);
      if (txt) return txt;
    }
    var pathSeg = (location.pathname || '').split('/').filter(Boolean)[0] || '';
    return cleanHandle(pathSeg);
  }

  function bestSrc(img) {
    var srcset = img.getAttribute('srcset') || '';
    if (srcset) {
      var bestUrl = '';
      var bestW = 0;
      srcset.split(',').forEach(function(part) {
        var tokens = part.trim().split(/\s+/);
        if (tokens[0] && tokens[0].indexOf('http') === 0) {
          var w = parseInt(tokens[1] || '0', 10) || 0;
          if (w >= bestW) { bestW = w; bestUrl = tokens[0]; }
        }
      });
      if (bestUrl) return bestUrl;
    }
    return img.currentSrc || img.getAttribute('src') || '';
  }

  function scan() {
    if (!window.LunaSniffer) return;
    var pageHandle = cleanHandle((location.pathname || '').split('/').filter(Boolean)[0] || '');
    if (pageHandle) {
      window.LunaSniffer.postAccount(pageHandle);
    }

    var results = [];
    var seen = new Set();

    var imgs = document.querySelectorAll('img');
    for (var i = 0; i < imgs.length; i++) {
      var img = imgs[i];
      var url = bestSrc(img);
      if (!url || url.indexOf('http') !== 0 || seen.has(url)) continue;
      var w = img.naturalWidth || img.width || 0;
      var h = img.naturalHeight || img.height || 0;
      if (w > 0 && w < 80 && h > 0 && h < 80) continue;
      seen.add(url);
      var alt = (img.getAttribute('alt') || '').trim();
      var isAvatar = /profile picture|foto profil/i.test(alt) || (w > 0 && w <= 160 && h > 0 && h <= 160);
      results.push({
        url: url,
        isVideo: false,
        isAvatar: isAvatar,
        width: w,
        height: h,
        author: findAuthorFor(img),
        caption: isAvatar ? '' : alt
      });
    }

    var videos = document.querySelectorAll('video');
    for (var j = 0; j < videos.length; j++) {
      var vid = videos[j];
      var vUrl = vid.currentSrc || vid.getAttribute('src') || '';
      if (!vUrl) {
        var srcEl = vid.querySelector('source');
        if (srcEl) vUrl = srcEl.getAttribute('src') || '';
      }
      var poster = vid.getAttribute('poster') || '';
      if (vUrl && vUrl.indexOf('http') === 0 && !seen.has(vUrl)) {
        seen.add(vUrl);
        results.push({
          url: vUrl,
          poster: poster,
          isVideo: true,
          isAvatar: false,
          width: vid.videoWidth || 0,
          height: vid.videoHeight || 0,
          author: findAuthorFor(vid),
          caption: ''
        });
      }
    }

    if (results.length > 0) {
      window.LunaSniffer.postMedia(JSON.stringify(results));
    }
  }

  window.__lunaScanNow = scan;
  var timer = null;
  function scheduleScan() {
    if (timer) clearTimeout(timer);
    timer = setTimeout(scan, 450);
  }
  window.addEventListener('scroll', scheduleScan, { passive: true });
  var observer = new MutationObserver(scheduleScan);
  if (document.body) {
    observer.observe(document.body, { childList: true, subtree: true });
  }
  setTimeout(scan, 600);
})();
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewSnifferDialog(
    initialUrl: String = "https://www.instagram.com/",
    photoFormat: PhotoDownloadFormat = PhotoDownloadFormat.JPG,
    onSelectPhotoFormat: (PhotoDownloadFormat) -> Unit = {},
    onExtractPublicUrl: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    onDownloadDetected: (url: String, fileName: String) -> Unit,
    onOpenQueue: () -> Unit = onDismiss,
) {
    val colors = LunaTheme.colors
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var urlInput by remember { mutableStateOf(initialUrl) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var activeAccount by remember { mutableStateOf<String?>(extractAccountFromUrl(initialUrl)) }
    var showMediaSheet by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf(SnifferMediaFilter.ALL) }
    var showAvatars by remember { mutableStateOf(false) }

    val seenUrls = remember { ConcurrentHashMap.newKeySet<String>() }
    val detectedItems = remember { mutableStateListOf<DetectedMediaItem>() }
    val queuedUrls = remember { mutableStateMapOf<String, Boolean>() }

    fun mergeDetectedItems(incoming: List<DetectedMediaItem>) {
        for (item in incoming) {
            val idx = detectedItems.indexOfFirst { it.url == item.url }
            if (idx >= 0) {
                val existing = detectedItems[idx]
                detectedItems[idx] = existing.copy(
                    thumbnailUrl = item.thumbnailUrl ?: existing.thumbnailUrl,
                    author = item.author ?: existing.author ?: activeAccount,
                    caption = item.caption ?: existing.caption,
                    width = item.width ?: existing.width,
                    height = item.height ?: existing.height,
                    isAvatar = existing.isAvatar || item.isAvatar,
                )
            } else {
                seenUrls.add(item.url)
                detectedItems.add(
                    0,
                    item.copy(author = item.author ?: activeAccount),
                )
            }
        }
    }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val target = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        currentUrl = target
        urlInput = target
        activeAccount = extractAccountFromUrl(target)
        pageError = null
        webViewRef?.loadUrl(target)
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { CookieManager.getInstance().flush() }
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    val nonAvatarCount = detectedItems.count { !it.isAvatar }
    val avatarCount = detectedItems.count { it.isAvatar }
    val photoCount = detectedItems.count { !it.isVideo && (!it.isAvatar || showAvatars) }
    val videoCount = detectedItems.count { it.isVideo && (!it.isAvatar || showAvatars) }
    val filteredItems = detectedItems.filter { item ->
        val passAvatar = showAvatars || !item.isAvatar
        val passType = when (selectedFilter) {
            SnifferMediaFilter.ALL -> true
            SnifferMediaFilter.PHOTO -> !item.isVideo
            SnifferMediaFilter.VIDEO -> item.isVideo
        }
        passAvatar && passType
    }
    val canGrabCurrentUrl = onExtractPublicUrl != null && UrlExtractor.isGrabbableSocialUrl(currentUrl)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            color = colors.panel,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Compact single-row browser bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.panel)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SnifferIconButton(
                            onClick = {
                                if (webViewRef?.canGoBack() == true) {
                                    pageError = null
                                    webViewRef?.goBack()
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = colors.text,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        SnifferIconButton(
                            onClick = {
                                pageError = null
                                webViewRef?.reload()
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reload",
                                tint = colors.text,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                                .clip(LunaShapes.Inner)
                                .background(colors.tile)
                                .border(1.dp, colors.line, LunaShapes.Inner)
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            BasicTextField(
                                value = urlInput,
                                onValueChange = { urlInput = it },
                                singleLine = true,
                                textStyle = LunaTypography.Meta.copy(color = colors.text, fontSize = 12.sp),
                                cursorBrush = SolidColor(colors.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = { navigateTo(urlInput) }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        SnifferIconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close",
                                tint = colors.text,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    if (isLoading && loadProgress in 1..99) {
                        LinearProgressIndicator(
                            progress = { loadProgress / 100f },
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = colors.accent,
                            trackColor = colors.tile,
                        )
                    }

                    // Full-viewport WebView
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    )
                                    setBackgroundColor(AndroidColor.BLACK)

                                    val cookieManager = CookieManager.getInstance()
                                    cookieManager.setAcceptCookie(true)
                                    cookieManager.setAcceptThirdPartyCookies(this, true)

                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.databaseEnabled = true
                                    settings.useWideViewPort = true
                                    settings.loadWithOverviewMode = true
                                    settings.javaScriptCanOpenWindowsAutomatically = true
                                    settings.setSupportMultipleWindows(false)
                                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    settings.mediaPlaybackRequiresUserGesture = false
                                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                                    settings.userAgentString = CHROME_MOBILE_UA

                                    val bridge = LunaSnifferBridge(
                                        onMediaBatch = { batch -> post { mergeDetectedItems(batch) } },
                                        onActiveAccount = { handle ->
                                            if (handle != null) post { activeAccount = handle }
                                        },
                                    )
                                    addJavascriptInterface(bridge, "LunaSniffer")

                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            loadProgress = newProgress
                                            isLoading = newProgress < 100
                                        }
                                    }

                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                        ): Boolean {
                                            val uri = request?.url ?: return false
                                            val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
                                            if (scheme == "http" || scheme == "https") {
                                                val target = uri.toString()
                                                currentUrl = target
                                                urlInput = target
                                                extractAccountFromUrl(target)?.let { activeAccount = it }
                                                return false
                                            }
                                            return true
                                        }

                                        override fun onPageStarted(
                                            view: WebView?,
                                            url: String?,
                                            favicon: android.graphics.Bitmap?,
                                        ) {
                                            pageError = null
                                            isLoading = true
                                            if (!url.isNullOrBlank()) {
                                                currentUrl = url
                                                urlInput = url
                                                extractAccountFromUrl(url)?.let { activeAccount = it }
                                            }
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            isLoading = false
                                            if (!url.isNullOrBlank()) {
                                                currentUrl = url
                                                urlInput = url
                                                extractAccountFromUrl(url)?.let { activeAccount = it }
                                            }
                                            runCatching { CookieManager.getInstance().flush() }
                                            view?.evaluateJavascript(DOM_SCANNER_JS, null)
                                        }

                                        override fun onReceivedError(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                            error: WebResourceError?,
                                        ) {
                                            if (request?.isForMainFrame == true) {
                                                isLoading = false
                                                pageError = error?.description?.toString()
                                                    ?.takeIf { it.isNotBlank() }
                                                    ?: "Gagal memuat halaman"
                                            }
                                        }

                                        override fun shouldInterceptRequest(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                        ): WebResourceResponse? {
                                            val url = request?.url?.toString().orEmpty()
                                            val lower = url.lowercase(Locale.ROOT)
                                            if (url.isNotEmpty() &&
                                                MEDIA_SNIFF_REGEX.containsMatchIn(lower) &&
                                                SNIFF_JUNK_PATTERNS.none { it in lower } &&
                                                seenUrls.add(url)
                                            ) {
                                                val isVideo = VIDEO_SNIFF_REGEX.containsMatchIn(lower)
                                                val isAvatar = isAvatarMediaUrl(url)
                                                val host = runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
                                                post {
                                                    val latestPoster = if (isVideo) {
                                                        detectedItems.firstOrNull { !it.isVideo && !it.isAvatar }?.thumbnailUrl
                                                    } else {
                                                        url
                                                    }
                                                    mergeDetectedItems(
                                                        listOf(
                                                            DetectedMediaItem(
                                                                url = url,
                                                                thumbnailUrl = latestPoster,
                                                                author = activeAccount,
                                                                isVideo = isVideo,
                                                                isAvatar = isAvatar,
                                                                sourceHost = host,
                                                            ),
                                                        ),
                                                    )
                                                }
                                            }
                                            return super.shouldInterceptRequest(view, request)
                                        }
                                    }
                                    loadUrl(initialUrl)
                                    webViewRef = this
                                }
                            },
                        )

                        if (pageError != null) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(16.dp),
                                shape = LunaShapes.Card,
                                color = colors.card,
                                border = BorderStroke(1.dp, colors.line),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "Halaman gagal dimuat",
                                        style = LunaTypography.CardTitle,
                                        color = colors.text,
                                    )
                                    Text(
                                        text = pageError.orEmpty(),
                                        style = LunaTypography.Meta,
                                        color = colors.muted,
                                    )
                                    Button(
                                        onClick = {
                                            pageError = null
                                            webViewRef?.reload()
                                        },
                                        shape = LunaShapes.Control,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.accent,
                                            contentColor = colors.onAccent,
                                        ),
                                    ) {
                                        Text("Retry", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }

                        // Floating Bottom Media Tray Pill
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xF0110E13),
                            border = BorderStroke(1.dp, Color(0x59D8B4E8)),
                            shadowElevation = 10.dp,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (nonAvatarCount > 0) colors.ok else colors.muted),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        val headline = buildString {
                                            append(if (nonAvatarCount > 0) "$nonAvatarCount media" else "Belum ada media")
                                            if (!activeAccount.isNullOrBlank()) append(" · $activeAccount")
                                        }
                                        Text(
                                            text = headline,
                                            style = LunaTypography.Meta.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.text,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (avatarCount > 0 && !showAvatars) {
                                                "$avatarCount avatar disembunyikan"
                                            } else {
                                                "Scroll atau buka postingan untuk deteksi"
                                            },
                                            style = LunaTypography.Meta.copy(fontSize = 11.sp),
                                            color = colors.muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (canGrabCurrentUrl) {
                                        Box(
                                            modifier = Modifier
                                                .clip(LunaShapes.Inner)
                                                .background(colors.accentSoft)
                                                .border(1.dp, Color(0x73D8B4E8), LunaShapes.Inner)
                                                .clickable { onExtractPublicUrl?.invoke(currentUrl) }
                                                .padding(horizontal = 10.dp, vertical = 7.dp),
                                        ) {
                                            Text(
                                                text = "Grab Post",
                                                style = LunaTypography.Chip,
                                                color = colors.accent,
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .clip(LunaShapes.Inner)
                                            .background(if (detectedItems.isNotEmpty()) colors.accent else colors.tile)
                                            .clickable(enabled = detectedItems.isNotEmpty()) {
                                                showMediaSheet = true
                                            }
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                    ) {
                                        Text(
                                            text = "Lihat ($nonAvatarCount)",
                                            style = LunaTypography.Chip.copy(fontWeight = FontWeight.Bold),
                                            color = if (detectedItems.isNotEmpty()) colors.onAccent else colors.muted,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Dimmed scrim + Expandable Detected Media Sheet
                AnimatedVisibility(
                    visible = showMediaSheet,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xAD070609))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { showMediaSheet = false },
                    )
                }

                AnimatedVisibility(
                    visible = showMediaSheet,
                    enter = slideInVertically(initialOffsetY = { it }),
                    exit = slideOutVertically(targetOffsetY = { it }),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.75f),
                        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                        color = colors.panel,
                        border = BorderStroke(1.dp, Color(0x40D8B4E8)),
                    ) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 10.dp, bottom = 6.dp)
                                    .width(36.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x33FFFFFF))
                                    .align(Alignment.CenterHorizontally),
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Media Terdeteksi (${filteredItems.size})",
                                    style = LunaTypography.CardTitle.copy(fontSize = 15.sp),
                                    color = colors.text,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = "Bersihkan",
                                        style = LunaTypography.Meta.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.muted,
                                        modifier = Modifier.clickable {
                                            detectedItems.clear()
                                            seenUrls.clear()
                                            queuedUrls.clear()
                                            showMediaSheet = false
                                        },
                                    )
                                    Text(
                                        text = "Tutup",
                                        style = LunaTypography.Meta.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.accent,
                                        modifier = Modifier.clickable { showMediaSheet = false },
                                    )
                                }
                            }

                            // Filter pills
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SnifferFilterChip(
                                    label = "Semua (${photoCount + videoCount})",
                                    selected = selectedFilter == SnifferMediaFilter.ALL,
                                    onClick = { selectedFilter = SnifferMediaFilter.ALL },
                                )
                                SnifferFilterChip(
                                    label = "Foto ($photoCount)",
                                    selected = selectedFilter == SnifferMediaFilter.PHOTO,
                                    onClick = { selectedFilter = SnifferMediaFilter.PHOTO },
                                )
                                SnifferFilterChip(
                                    label = "Video ($videoCount)",
                                    selected = selectedFilter == SnifferMediaFilter.VIDEO,
                                    onClick = { selectedFilter = SnifferMediaFilter.VIDEO },
                                )
                                if (avatarCount > 0) {
                                    SnifferFilterChip(
                                        label = "Avatar ($avatarCount)",
                                        selected = showAvatars,
                                        onClick = { showAvatars = !showAvatars },
                                    )
                                }
                            }

                            // Photo format row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "Format Foto:",
                                    style = LunaTypography.Meta,
                                    color = colors.muted,
                                )
                                PhotoDownloadFormat.entries.forEach { fmt ->
                                    val selected = photoFormat == fmt
                                    Box(
                                        modifier = Modifier
                                            .clip(LunaShapes.Chip)
                                            .background(if (selected) colors.accentSoft else colors.tile)
                                            .border(
                                                1.dp,
                                                if (selected) colors.accent else colors.line,
                                                LunaShapes.Chip,
                                            )
                                            .clickable { onSelectPhotoFormat(fmt) }
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    ) {
                                        Text(
                                            text = fmt.label,
                                            style = LunaTypography.Chip,
                                            color = if (selected) colors.accent else colors.text,
                                        )
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = "Video: MP4",
                                    style = LunaTypography.Meta,
                                    color = colors.muted,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(colors.rule),
                            )

                            if (filteredItems.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Belum ada media di filter ini. Scroll postingan atau aktifkan Avatar.",
                                        style = LunaTypography.Meta,
                                        color = colors.muted,
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(filteredItems, key = { it.url }) { item ->
                                        val isQueued = queuedUrls[item.url] == true
                                        DetectedMediaCard(
                                            item = item,
                                            isQueued = isQueued,
                                            onQueue = {
                                                queuedUrls[item.url] = true
                                                onDownloadDetected(item.url, item.suggestedFileName(photoFormat))
                                            },
                                        )
                                    }
                                }
                            }

                            // Sheet Footer
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.panel)
                                    .border(1.dp, colors.rule)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clip(LunaShapes.Control)
                                        .background(colors.tile)
                                        .border(1.dp, colors.line, LunaShapes.Control)
                                        .clickable(onClick = onOpenQueue),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Lihat Antrean",
                                        style = LunaTypography.Meta.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.text,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .height(42.dp)
                                        .clip(LunaShapes.Control)
                                        .background(if (filteredItems.isNotEmpty()) colors.accent else colors.tile)
                                        .clickable(enabled = filteredItems.isNotEmpty()) {
                                            filteredItems.forEach { item ->
                                                if (queuedUrls[item.url] != true) {
                                                    queuedUrls[item.url] = true
                                                    onDownloadDetected(item.url, item.suggestedFileName(photoFormat))
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Unduh Semua (${filteredItems.size})",
                                        style = LunaTypography.Meta.copy(fontWeight = FontWeight.Bold),
                                        color = if (filteredItems.isNotEmpty()) colors.onAccent else colors.muted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SnifferIconButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(LunaShapes.Inner)
            .background(colors.tile)
            .border(1.dp, colors.line, LunaShapes.Inner)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
        content = { content() },
    )
}

@Composable
private fun SnifferFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LunaTheme.colors
    Box(
        modifier = Modifier
            .clip(LunaShapes.Chip)
            .background(if (selected) colors.accent else colors.tile)
            .then(
                if (!selected) Modifier.border(1.dp, colors.line, LunaShapes.Chip) else Modifier,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            style = LunaTypography.Chip,
            color = if (selected) colors.onAccent else colors.muted,
        )
    }
}

@Composable
private fun DetectedMediaCard(
    item: DetectedMediaItem,
    isQueued: Boolean,
    onQueue: () -> Unit,
) {
    val colors = LunaTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(LunaShapes.Tile)
            .background(colors.card)
            .border(1.dp, colors.line, LunaShapes.Tile)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(LunaShapes.Inner)
                .background(colors.tile)
                .border(1.dp, colors.line, LunaShapes.Inner),
            contentAlignment = Alignment.Center,
        ) {
            NetworkThumbnail(
                url = item.thumbnailUrl,
                isVideo = item.isVideo,
                modifier = Modifier.fillMaxSize(),
            )
            if (item.isVideo) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(0x99070609)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = colors.text,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xD1070609))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = if (item.isVideo) "VIDEO" else if (item.isAvatar) "AVATAR" else "FOTO",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (item.isVideo) colors.accent else colors.photo,
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = item.author ?: item.sourceHost.ifBlank { "Media Web" },
                style = LunaTypography.CardTitle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.caption ?: if (item.isVideo) "Video stream siap diunduh" else "Gambar terdeteksi dari halaman",
                style = LunaTypography.Meta,
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val metaText = buildString {
                if (item.width != null && item.height != null) {
                    append("${item.width} × ${item.height}")
                } else {
                    append(if (item.isVideo) "MP4 Stream" else "Foto")
                }
                if (item.sourceHost.isNotBlank()) {
                    append(" · ${item.sourceHost}")
                }
            }
            Text(
                text = metaText,
                style = LunaTypography.Meta.copy(fontSize = 11.sp, fontFeatureSettings = "tnum"),
                color = colors.faint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .clip(LunaShapes.Inner)
                .background(if (isQueued) colors.okBg else colors.accent)
                .then(
                    if (isQueued) Modifier.border(1.dp, Color(0x596FE0A0), LunaShapes.Inner) else Modifier,
                )
                .clickable(enabled = !isQueued, onClick = onQueue)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = if (isQueued) Icons.Rounded.Check else Icons.Rounded.Download,
                    contentDescription = null,
                    tint = if (isQueued) colors.ok else colors.onAccent,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = if (isQueued) "Antrean" else "Unduh",
                    style = LunaTypography.Chip.copy(fontWeight = FontWeight.Bold),
                    color = if (isQueued) colors.ok else colors.onAccent,
                )
            }
        }
    }
}

@Composable
private fun NetworkThumbnail(
    url: String?,
    isVideo: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    var bitmap by remember(url) { mutableStateOf(url?.let(SnifferThumbnailCache::get)) }

    LaunchedEffect(url) {
        if (url.isNullOrBlank() || bitmap != null) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 6_000
                    readTimeout = 6_000
                    setRequestProperty("User-Agent", CHROME_MOBILE_UA)
                    runCatching { CookieManager.getInstance().getCookie(url) }
                        .getOrNull()
                        ?.takeIf { it.isNotBlank() }
                        ?.let { setRequestProperty("Cookie", it) }
                }
                try {
                    if (conn.responseCode !in 200..299) return@runCatching null
                    val bytes = conn.inputStream.use { it.readBytes() }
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
            SnifferThumbnailCache.put(url, loaded)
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
            imageVector = if (isVideo) Icons.Rounded.Videocam else Icons.Rounded.Image,
            contentDescription = null,
            tint = colors.muted,
            modifier = Modifier.size(24.dp),
        )
    }
}
