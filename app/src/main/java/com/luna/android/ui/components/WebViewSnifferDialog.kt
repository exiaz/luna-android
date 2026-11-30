package com.luna.android.ui.components

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.luna.android.extractor.ExtractedMedia
import com.luna.android.extractor.UrlExtractor
import com.luna.android.storage.PhotoDownloadFormat
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.launch

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewSnifferDialog(
    initialUrl: String = "https://www.instagram.com/",
    photoFormat: PhotoDownloadFormat = PhotoDownloadFormat.JPG,
    onSelectPhotoFormat: (PhotoDownloadFormat) -> Unit = {},
    onExtractPublicUrl: ((String) -> Unit)? = null,
    onInspectPostUrl: (suspend (String) -> List<ExtractedMedia>)? = null,
    onDismiss: () -> Unit,
    onDownloadDetected: (url: String, fileName: String) -> Unit,
    onOpenQueue: () -> Unit = onDismiss,
) {
    val colors = LunaTheme.colors
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var urlInput by remember { mutableStateOf(initialUrl) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var activeAccount by remember { mutableStateOf<String?>(extractAccountFromUrl(initialUrl)) }
    var copiedPostUrl by remember { mutableStateOf<String?>(null) }
    var isInspectingPost by remember { mutableStateOf(false) }
    var inspectStatusMessage by remember { mutableStateOf<String?>(null) }
    var inspectedPostMedia by remember { mutableStateOf<List<ExtractedMedia>>(emptyList()) }
    val selectedPostIndices = remember { mutableStateMapOf<Int, Boolean>() }
    var showMediaSheet by remember { mutableStateOf(false) }
    val trustedHost = remember { java.util.concurrent.atomic.AtomicReference<String?>(null) }
    var selectedFilter by remember { mutableStateOf(SnifferMediaFilter.ALL) }
    var showAvatars by remember { mutableStateOf(false) }

    val seenUrls = remember { ConcurrentHashMap.newKeySet<String>() }
    val detectedItems = remember { mutableStateListOf<DetectedMediaItem>() }
    val queuedUrls = remember { mutableStateMapOf<String, Boolean>() }

    fun mergeDetectedItems(incoming: List<DetectedMediaItem>) {
        for (item in incoming) {
            val key = canonicalMediaKey(item.url)
            val idx = detectedItems.indexOfFirst { canonicalMediaKey(it.url) == key }
            if (idx >= 0) {
                val existing = detectedItems[idx]
                val incomingBetter = mediaQualityScore(item) > mediaQualityScore(existing)
                detectedItems[idx] = existing.copy(
                    url = if (incomingBetter) item.url else existing.url,
                    thumbnailUrl = item.thumbnailUrl ?: existing.thumbnailUrl,
                    author = item.author ?: existing.author ?: activeAccount,
                    caption = item.caption ?: existing.caption,
                    isVideo = item.isVideo || existing.isVideo,
                    width = if (incomingBetter) (item.width ?: existing.width) else (existing.width ?: item.width),
                    height = if (incomingBetter) (item.height ?: existing.height) else (existing.height ?: item.height),
                    isAvatar = existing.isAvatar || item.isAvatar,
                    fromApi = existing.fromApi || item.fromApi,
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

    fun triggerPostGrab(targetUrl: String) {
        if (onInspectPostUrl == null) {
            copiedPostUrl = null
            onExtractPublicUrl?.invoke(targetUrl)
            return
        }
        if (isInspectingPost) return
        copiedPostUrl = null
        inspectStatusMessage = null
        isInspectingPost = true
        coroutineScope.launch {
            val mediaList = runCatching { onInspectPostUrl.invoke(targetUrl) }.getOrDefault(emptyList())
            isInspectingPost = false
            when {
                mediaList.isEmpty() -> {
                    inspectStatusMessage = "Gagal mengambil media HD. Buka postingan lalu cek tab Lihat Media."
                }
                else -> {
                    val deduped = mediaList.distinctBy { canonicalMediaKey(it.url) }
                    selectedPostIndices.clear()
                    deduped.indices.forEach { selectedPostIndices[it] = true }
                    inspectedPostMedia = deduped
                }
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

    DisposableEffect(context) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
            val clipText = runCatching {
                clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
            }.getOrNull()
            val candidate = UrlExtractor.extractFirstHttpUrl(clipText)
            if (candidate != null && UrlExtractor.isGrabbableSocialUrl(candidate)) {
                copiedPostUrl = candidate
            }
        }
        clipboard?.addPrimaryClipChangedListener(clipListener)
        onDispose {
            clipboard?.removePrimaryClipChangedListener(clipListener)
            runCatching { CookieManager.getInstance().flush() }
            webViewRef = null
        }
    }

    var confirmClear by remember { mutableStateOf(false) }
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

    BackHandler {
        when {
            inspectedPostMedia.isNotEmpty() -> inspectedPostMedia = emptyList()
            showMediaSheet -> showMediaSheet = false
            webViewRef?.canGoBack() == true -> {
                pageError = null
                webViewRef?.goBack()
            }
            else -> onDismiss()
        }
    }

    if (confirmClear) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = colors.card,
            title = { Text("Bersihkan media terdeteksi?", color = colors.text) },
            text = { Text("Semua media yang terdeteksi akan dihapus dari daftar.", color = colors.muted) },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        detectedItems.clear()
                        seenUrls.clear()
                        queuedUrls.clear()
                        showMediaSheet = false
                        confirmClear = false
                    },
                ) { Text("Bersihkan", color = colors.accent) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmClear = false }) {
                    Text("Batal", color = colors.muted)
                }
            },
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.panel)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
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
                                contentDescription = "Kembali",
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
                                contentDescription = "Muat ulang",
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
                                contentDescription = "Tutup",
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
                            onRelease = { wv ->
                                wv.stopLoading()
                                wv.removeJavascriptInterface("LunaSniffer")
                                wv.destroy()
                            },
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
                                        isTrusted = {
                                            val loaded = trustedHost.get()
                                            loaded != null && loaded == hostOf(currentUrl)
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
                                                trustedHost.set(hostOf(target))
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
                                                trustedHost.set(hostOf(url))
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
                                            val rawUrl = request?.url?.toString().orEmpty()
                                            val rawLower = rawUrl.lowercase(Locale.ROOT)
                                            val hasByteRange = "bytestart=" in rawLower || "byteend=" in rawLower
                                            val cleanUrl = if (hasByteRange) stripByteRangeParams(rawUrl).orEmpty() else rawUrl
                                            val lower = cleanUrl.lowercase(Locale.ROOT)
                                            if (cleanUrl.isNotEmpty() &&
                                                MEDIA_SNIFF_REGEX.containsMatchIn(lower) &&
                                                SNIFF_JUNK_PATTERNS.none { it in lower } &&
                                                !isLowResSniffThumbnail(cleanUrl) &&
                                                seenUrls.add(cleanUrl)
                                            ) {
                                                val isVideo = VIDEO_SNIFF_REGEX.containsMatchIn(lower)
                                                val isAvatar = isAvatarMediaUrl(cleanUrl)
                                                val host = runCatching { URI(cleanUrl).host.orEmpty().removePrefix("www.") }.getOrDefault("")
                                                post {
                                                    val latestPoster = if (isVideo) {
                                                        detectedItems.firstOrNull { !it.isVideo && !it.isAvatar }?.thumbnailUrl
                                                    } else {
                                                        cleanUrl
                                                    }
                                                    mergeDetectedItems(
                                                        listOf(
                                                            DetectedMediaItem(
                                                                url = cleanUrl,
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
                                        Text("Coba Lagi", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    // Clipboard "Download This Post" Pop-up Banner (docked outside WebView so it's never hidden)
                    AnimatedVisibility(visible = copiedPostUrl != null && onExtractPublicUrl != null) {
                        val link = copiedPostUrl.orEmpty()
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            shape = LunaShapes.Tile,
                            color = colors.card,
                            border = BorderStroke(1.dp, colors.accent),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Tautan Postingan Terdeteksi",
                                        style = LunaTypography.CardTitle.copy(fontSize = 13.sp),
                                        color = colors.text,
                                    )
                                    Text(
                                        text = link,
                                        style = LunaTypography.Meta.copy(fontSize = 11.sp),
                                        color = colors.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(LunaShapes.Inner)
                                        .background(colors.accent)
                                        .clickable { triggerPostGrab(link) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = "Unduh Postingan Ini",
                                        style = LunaTypography.Chip.copy(fontWeight = FontWeight.Bold),
                                        color = colors.onAccent,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Tutup",
                                    tint = colors.muted,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(18.dp)
                                        .clickable { copiedPostUrl = null },
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = isInspectingPost || inspectStatusMessage != null) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            shape = LunaShapes.Inner,
                            color = colors.tile,
                            border = BorderStroke(1.dp, colors.line),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (isInspectingPost) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.accent,
                                    )
                                    Text(
                                        text = "Mengambil media HD...",
                                        style = LunaTypography.Meta,
                                        color = colors.text,
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    Text(
                                        text = inspectStatusMessage.orEmpty(),
                                        style = LunaTypography.Meta,
                                        color = if (inspectStatusMessage?.startsWith("✓") == true) colors.ok else colors.warn,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (inspectStatusMessage?.startsWith("✓") == true) {
                                        Text(
                                            text = "Lihat Antrean",
                                            style = LunaTypography.Chip.copy(fontWeight = FontWeight.Bold),
                                            color = colors.accent,
                                            modifier = Modifier.clickable {
                                                inspectStatusMessage = null
                                                onOpenQueue()
                                            },
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Tutup",
                                        tint = colors.muted,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(16.dp)
                                            .clickable { inspectStatusMessage = null },
                                    )
                                }
                            }
                        }
                    }

                    // Always-Visible Docked Bottom Media Tray
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.card,
                        border = BorderStroke(1.dp, colors.rule),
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
                                            "$avatarCount avatar disembunyikan · salin tautan untuk mengunduh"
                                        } else {
                                            "Buka postingan atau salin tautannya"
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
                                            .clickable { triggerPostGrab(currentUrl) }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                    ) {
                                        Text(
                                            text = "Unduh Postingan",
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
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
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
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clickable { confirmClear = true },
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
                                        text = "Belum ada media untuk pilihan ini. Gulir postingan atau aktifkan Avatar.",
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

                // Multi-Media Post Picker Pop-up (shown when a post has > 1 photo/video)
                AnimatedVisibility(
                    visible = inspectedPostMedia.isNotEmpty(),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xB8070609))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { inspectedPostMedia = emptyList() },
                    )
                }

                AnimatedVisibility(
                    visible = inspectedPostMedia.isNotEmpty(),
                    enter = slideInVertically(initialOffsetY = { it }),
                    exit = slideOutVertically(targetOffsetY = { it }),
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    PostMediaPickerSheet(
                        items = inspectedPostMedia,
                        selectedIndices = selectedPostIndices,
                        onDismiss = { inspectedPostMedia = emptyList() },
                        onConfirm = { chosen ->
                            chosen.forEach { media ->
                                queuedUrls[media.url] = true
                                onDownloadDetected(media.url, media.fileName)
                            }
                            inspectedPostMedia = emptyList()
                            inspectStatusMessage = "✓ ${chosen.size} media ditambahkan ke antrean"
                        },
                    )
                }
            }
    }
}
