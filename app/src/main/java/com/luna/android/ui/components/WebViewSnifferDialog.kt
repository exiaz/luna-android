package com.luna.android.ui.components

import androidx.compose.ui.res.stringResource
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.luna.android.R
import com.luna.android.extractor.ExtractedMedia
import com.luna.android.engine.DownloadSource
import com.luna.android.extractor.UrlExtractor
import com.luna.android.storage.PhotoDownloadFormat
import com.luna.android.ui.theme.LunaShapes
import com.luna.android.ui.theme.LunaTheme
import com.luna.android.ui.theme.LunaTypography
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.launch
import org.json.JSONObject

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewSnifferDialog(
    initialUrl: String = "",
    photoFormat: PhotoDownloadFormat = PhotoDownloadFormat.ORIGINAL,
    onSelectPhotoFormat: (PhotoDownloadFormat) -> Unit = {},
    onExtractPublicUrl: ((String) -> Unit)? = null,
    onInspectPostUrl: (suspend (String) -> List<ExtractedMedia>)? = null,
    onDismiss: () -> Unit,
    onDownloadDetected: (url: String, fileName: String, source: DownloadSource?) -> Unit,
    onOpenQueue: () -> Unit = onDismiss,
) {
    val colors = LunaTheme.colors
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.panel)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
        color = colors.panel,
    ) {
        InAppBrowserScreen(
            initialUrl = initialUrl,
            photoFormat = photoFormat,
            onSelectPhotoFormat = onSelectPhotoFormat,
            onExtractPublicUrl = onExtractPublicUrl,
            onInspectPostUrl = onInspectPostUrl,
            onBackOrClose = onDismiss,
            onDownloadDetected = onDownloadDetected,
            onOpenQueue = onOpenQueue,
            showCloseButton = true,
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppBrowserScreen(
    initialUrl: String = "",
    photoFormat: PhotoDownloadFormat = PhotoDownloadFormat.ORIGINAL,
    onSelectPhotoFormat: (PhotoDownloadFormat) -> Unit = {},
    onExtractPublicUrl: ((String) -> Unit)? = null,
    onInspectPostUrl: (suspend (String) -> List<ExtractedMedia>)? = null,
    onBackOrClose: () -> Unit = {},
    onDownloadDetected: (url: String, fileName: String, source: DownloadSource?) -> Unit,
    onOpenQueue: () -> Unit = {},
    showCloseButton: Boolean = false,
    findKnownMedia: (media: List<ExtractedMedia>, postUrl: String) -> Set<Int> = { _, _ -> emptySet() },
    isActiveTab: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = LunaTheme.colors
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var urlInput by remember { mutableStateOf(initialUrl) }
    var showHomePage by remember { mutableStateOf(initialUrl.isBlank()) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pendingLoadUrl by remember { mutableStateOf<String?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var canGoForward by remember { mutableStateOf(false) }
    var desktopMode by rememberSaveable { mutableStateOf(false) }
    val browserPrefs = remember(context) {
        context.getSharedPreferences("luna_browser_prefs", Context.MODE_PRIVATE)
    }
    var bookmarks by remember(browserPrefs) { mutableStateOf(browserPrefs.readBrowserBookmarks()) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(initialUrl.isNotBlank()) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var activeAccount by remember { mutableStateOf<String?>(extractAccountFromUrl(initialUrl)) }
    var copiedPostUrl by remember { mutableStateOf<String?>(null) }
    var isInspectingPost by remember { mutableStateOf(false) }
    var inspectStatusMessage by remember { mutableStateOf<String?>(null) }
    var inspectedPostMedia by remember { mutableStateOf<List<ExtractedMedia>>(emptyList()) }
    var knownPostIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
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
                detectedItems[idx] = mergeDetectedMedia(detectedItems[idx], item, activeAccount)
            } else {
                seenUrls.add(item.url)
                detectedItems.add(
                    0,
                    item.copy(author = item.author ?: activeAccount),
                )
            }
        }
    }

    var lastAutoGrabbedClipboard by remember { mutableStateOf<String?>(null) }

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
                    lastAutoGrabbedClipboard = null
                    inspectStatusMessage = context.getString(R.string.sniffer_hd_failed)
                }
                else -> {
                    val deduped = mediaList.distinctBy { it.isVideo to canonicalMediaKey(it.url) }
                    knownPostIndices = findKnownMedia(deduped, targetUrl)
                    inspectedPostMedia = deduped
                }
            }
        }
    }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        focusManager.clearFocus()
        val looksLikeUrl = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            (!trimmed.contains(' ') && trimmed.contains('.') && trimmed.length > 3)
        val target = when {
            trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            looksLikeUrl -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${URLEncoder.encode(trimmed, "UTF-8")}"
        }
        showHomePage = false
        currentUrl = target
        urlInput = target
        activeAccount = extractAccountFromUrl(target)
        pageError = null
        isLoading = true
        val wv = webViewRef
        if (wv != null) {
            pendingLoadUrl = null
            wv.applyBrowserMode(desktopMode, target)
            wv.loadUrl(target)
        } else {
            pendingLoadUrl = target
        }
    }

    val activeTabState by rememberUpdatedState(isActiveTab)

    LaunchedEffect(isActiveTab, webViewRef) {
        if (isActiveTab) {
            webViewRef?.onResume()
            webViewRef?.resumeTimers()
        } else {
            webViewRef?.onPause()
            webViewRef?.pauseTimers()
        }
    }

    DisposableEffect(browserPrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "bookmarks" || key == null) bookmarks = browserPrefs.readBrowserBookmarks()
        }
        browserPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { browserPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun toggleBookmark(url: String) {
        val updated = browserPrefs.readBrowserBookmarks().toMutableMap()
        if (updated.remove(url) == null) {
            updated[url] = webViewRef?.title?.takeIf { it.isNotBlank() } ?: hostOf(url) ?: url
        }
        browserPrefs.edit().putString("bookmarks", JSONObject(updated).toString()).apply()
    }

    DisposableEffect(context) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        fun readCopiedLink(): Boolean {
            val clipText = runCatching {
                clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
            }.getOrNull()
            val candidate = UrlExtractor.extractFirstHttpUrl(clipText)
            if (candidate != null && UrlExtractor.isGrabbableSocialUrl(candidate)) {
                if (activeTabState && onInspectPostUrl != null && candidate != lastAutoGrabbedClipboard) {
                    lastAutoGrabbedClipboard = candidate
                    triggerPostGrab(candidate)
                } else {
                    copiedPostUrl = candidate
                }
                return true
            }
            return false
        }
        val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
            // Android 10+ can return a null/stale clip while the WebView holds focus; retry once.
            if (!readCopiedLink()) handler.postDelayed({ readCopiedLink() }, 300L)
        }
        clipboard?.addPrimaryClipChangedListener(clipListener)
        onDispose {
            handler.removeCallbacksAndMessages(null)
            clipboard?.removePrimaryClipChangedListener(clipListener)
            runCatching { CookieManager.getInstance().flush() }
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

    BackHandler(enabled = isActiveTab && (inspectedPostMedia.isNotEmpty() || showMediaSheet || !showHomePage || showCloseButton)) {
        when {
            inspectedPostMedia.isNotEmpty() -> {
                inspectedPostMedia = emptyList()
                lastAutoGrabbedClipboard = null
            }
            showMediaSheet -> showMediaSheet = false
            !showHomePage && webViewRef?.canGoBack() == true -> {
                pageError = null
                webViewRef?.goBack()
            }
            !showHomePage -> showHomePage = true
            else -> onBackOrClose()
        }
    }

    if (confirmClear) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = colors.card,
            title = { Text(stringResource(R.string.sniffer_clear_title), color = colors.text) },
            text = { Text(stringResource(R.string.sniffer_clear_body), color = colors.muted) },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        detectedItems.clear()
                        seenUrls.clear()
                        queuedUrls.clear()
                        showMediaSheet = false
                        confirmClear = false
                    },
                ) { Text(stringResource(R.string.action_clear), color = colors.accent) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmClear = false }) {
                    Text(stringResource(R.string.action_cancel), color = colors.muted)
                }
            },
        )
    }

    Box(modifier = modifier.fillMaxSize().background(colors.panel)) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Chromium-style single-row browser chrome bar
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
                        when {
                            !showHomePage && webViewRef?.canGoBack() == true -> {
                                pageError = null
                                webViewRef?.goBack()
                            }
                            !showHomePage -> showHomePage = true
                            else -> onBackOrClose()
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = if (!showHomePage) colors.text else colors.muted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                val forwardEnabled = !showHomePage && canGoForward
                SnifferIconButton(
                    onClick = {
                        if (forwardEnabled) {
                            pageError = null
                            webViewRef?.goForward()
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = stringResource(R.string.action_forward),
                        tint = if (forwardEnabled) colors.text else colors.faint,
                        modifier = Modifier.size(18.dp).semantics {
                            if (!forwardEnabled) disabled()
                        },
                    )
                }
                SnifferIconButton(
                    onClick = {
                        showHomePage = true
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Home,
                        contentDescription = stringResource(R.string.browser_home),
                        tint = if (showHomePage) colors.accent else colors.text,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .clip(RoundedCornerShape(21.dp))
                        .background(Color(0x14FFFFFF))
                        .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(21.dp))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (showHomePage) Icons.Rounded.Search else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (showHomePage) colors.muted else colors.ok,
                        modifier = Modifier.size(15.dp),
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (urlInput.isEmpty() || showHomePage) {
                            Text(
                                text = stringResource(R.string.browser_search_hint),
                                style = LunaTypography.Meta.copy(color = colors.faint, fontSize = 13.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = if (showHomePage) "" else urlInput,
                            onValueChange = {
                                if (showHomePage) showHomePage = false
                                urlInput = it
                            },
                            singleLine = true,
                            textStyle = LunaTypography.Meta.copy(color = colors.text, fontSize = 13.sp),
                            cursorBrush = SolidColor(colors.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { navigateTo(urlInput) }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                SnifferIconButton(
                    onClick = {
                        if (showHomePage) return@SnifferIconButton
                        if (isLoading) {
                            webViewRef?.stopLoading()
                            isLoading = false
                        } else {
                            pageError = null
                            webViewRef?.reload()
                        }
                    },
                ) {
                    Icon(
                        imageVector = if (!showHomePage && isLoading) Icons.Rounded.Close else Icons.Rounded.Refresh,
                        contentDescription = if (!showHomePage && isLoading) stringResource(R.string.action_stop) else stringResource(R.string.action_reload),
                        tint = if (showHomePage) colors.faint else colors.text,
                        modifier = Modifier.size(18.dp),
                    )
                }

                if (showCloseButton) {
                    SnifferIconButton(onClick = onBackOrClose) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = colors.text,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            if (!showHomePage) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SnifferIconButton(
                        onClick = {
                            desktopMode = !desktopMode
                            webViewRef?.applyBrowserMode(desktopMode, currentUrl)
                            webViewRef?.reload()
                        },
                    ) {
                        Text(
                            text = "PC",
                            style = LunaTypography.Chip,
                            color = if (desktopMode) colors.accent else colors.muted,
                        )
                    }
                    if (hostOf(currentUrl) != null) {
                        val bookmarked = currentUrl in bookmarks
                        SnifferIconButton(onClick = { toggleBookmark(currentUrl) }) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = if (bookmarked) stringResource(R.string.bookmark_remove) else stringResource(R.string.bookmark_add),
                                tint = if (bookmarked) colors.accent else colors.muted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.rule),
            )

                    if (!showHomePage && isLoading && loadProgress in 1..99) {
                        LinearProgressIndicator(
                            progress = { loadProgress / 100f },
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = colors.accent,
                            trackColor = colors.tile,
                        )
                    }

                    // Clipboard "Download This Post" Banner & Inspect Status (docked at top so floating pills never cover it)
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
                                        text = stringResource(R.string.sniffer_post_link),
                                        style = LunaTypography.CardTitle.copy(fontSize = 13.sp),
                                        color = colors.text,
                                    )
                                    Text(
                                        text = link,
                                        style = LunaTypography.Meta,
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
                                        text = stringResource(R.string.action_select_media),
                                        style = LunaTypography.Chip.copy(fontWeight = FontWeight.Bold),
                                        color = colors.onAccent,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .clickable { copiedPostUrl = null },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_close),
                                        tint = colors.muted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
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
                                        text = stringResource(R.string.sniffer_getting_hd),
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
                                            text = stringResource(R.string.action_view_queue),
                                            style = LunaTypography.Chip.copy(fontWeight = FontWeight.Bold),
                                            color = colors.accent,
                                            modifier = Modifier.clickable {
                                                inspectStatusMessage = null
                                                onOpenQueue()
                                            },
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .clickable { inspectStatusMessage = null },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.action_close),
                                            tint = colors.muted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Full-viewport WebView + Quick Dial Homepage
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            update = { wv ->
                                webViewRef = wv
                                // Keep WebView out of rendering and accessibility tree when hidden or on another tab.
                                val showWebView = isActiveTab && !showHomePage
                                wv.visibility = if (showWebView) View.VISIBLE else View.GONE
                                wv.importantForAccessibility = if (showWebView) {
                                    View.IMPORTANT_FOR_ACCESSIBILITY_YES
                                } else {
                                    View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                                }
                                wv.applyBrowserMode(desktopMode, pendingLoadUrl ?: currentUrl)
                                pendingLoadUrl?.let { url ->
                                    pendingLoadUrl = null
                                    wv.loadUrl(url)
                                }
                            },
                            onRelease = { wv ->
                                if (webViewRef === wv) webViewRef = null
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
                                    settings.textZoom = 100
                                    settings.setSupportZoom(true)
                                    settings.builtInZoomControls = true
                                    settings.displayZoomControls = false
                                    settings.javaScriptCanOpenWindowsAutomatically = true
                                    settings.setSupportMultipleWindows(false)
                                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    settings.mediaPlaybackRequiresUserGesture = false
                                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                        settings.safeBrowsingEnabled = true
                                    }
                                    applyBrowserMode(desktopMode, initialUrl)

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
                                                // A new User-Agent applies only to the next load, so restart a top-level GET with it.
                                                if (request.isForMainFrame && request.method.equals("GET", ignoreCase = true) &&
                                                    view != null && view.applyBrowserMode(desktopMode, target)
                                                ) {
                                                    view.loadUrl(target)
                                                    return true
                                                }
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
                                            canGoBack = view?.canGoBack() == true
                                            canGoForward = view?.canGoForward() == true
                                            if (!url.isNullOrBlank() && url != currentUrl) {
                                                // Discard stale post scan results after navigation.
                                                inspectedPostMedia = emptyList()
                                                inspectStatusMessage = null
                                                trustedHost.set(hostOf(url))
                                                currentUrl = url
                                                urlInput = url
                                                extractAccountFromUrl(url)?.let { activeAccount = it }
                                            }
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            isLoading = false
                                            canGoBack = view?.canGoBack() == true
                                            canGoForward = view?.canGoForward() == true
                                            if (!url.isNullOrBlank()) {
                                                currentUrl = url
                                                urlInput = url
                                                extractAccountFromUrl(url)?.let { activeAccount = it }
                                            }
                                            runCatching { CookieManager.getInstance().flush() }
                                            view?.evaluateJavascript(DOM_SCANNER_JS, null)
                                        }

                                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                            super.doUpdateVisitedHistory(view, url, isReload)
                                            canGoBack = view?.canGoBack() == true
                                            canGoForward = view?.canGoForward() == true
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
                                                    ?: context.getString(R.string.browser_load_failed)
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
                                    if (initialUrl.isNotBlank()) {
                                        loadUrl(initialUrl)
                                    }
                                    webViewRef = this
                                }
                            },
                        )

                        if (showHomePage) {
                            BrowserQuickDialHome(
                                onSelectSite = { url -> navigateTo(url) },
                                bookmarks = bookmarks,
                                onRemoveBookmark = { url ->
                                    val updated = browserPrefs.readBrowserBookmarks() - url
                                    browserPrefs.edit().putString("bookmarks", JSONObject(updated).toString()).apply()
                                },
                            )
                        }

                        if (!showHomePage && pageError != null) {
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
                                        text = stringResource(R.string.browser_load_failed),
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
                                        Text(stringResource(R.string.action_retry), fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }

                    // Floating Cobalt Pill Action (replaces bulky bottom tray)
                }

                if (!showHomePage && (detectedItems.isNotEmpty() || canGrabCurrentUrl)) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (canGrabCurrentUrl) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(LunaShapes.Control)
                                    .background(colors.accent)
                                    .clickable { triggerPostGrab(currentUrl) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.sniffer_grab_post),
                                    style = LunaTypography.Chip.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                                    color = colors.onAccent,
                                )
                            }
                        }
                        if (detectedItems.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(LunaShapes.Control)
                                    .background(Brush.linearGradient(listOf(colors.cobaltStart, colors.cobaltEnd)))
                                    .border(1.dp, Color(0x48FFFFFF), LunaShapes.Control)
                                    .clickable { showMediaSheet = true }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.sniffer_select_count, nonAvatarCount),
                                    style = LunaTypography.Chip.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                    color = colors.text,
                                )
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
                        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
                        color = colors.panel,
                        border = BorderStroke(1.dp, colors.line),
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
                                    text = stringResource(R.string.sniffer_detected_count, filteredItems.size),
                                    style = LunaTypography.CardTitle.copy(fontSize = 15.sp),
                                    color = colors.text,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 36.dp)
                                            .clip(LunaShapes.Chip)
                                            .clickable { confirmClear = true }
                                            .padding(horizontal = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.action_clear),
                                            style = LunaTypography.Meta.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.muted,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 36.dp)
                                            .clip(LunaShapes.Chip)
                                            .clickable { showMediaSheet = false }
                                            .padding(horizontal = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.action_close),
                                            style = LunaTypography.Meta.copy(fontWeight = FontWeight.SemiBold),
                                            color = colors.accent,
                                        )
                                    }
                                }
                            }

                            // Filter pills
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SnifferFilterChip(
                                    label = "${stringResource(R.string.cat_all)} (${photoCount + videoCount})",
                                    selected = selectedFilter == SnifferMediaFilter.ALL,
                                    onClick = { selectedFilter = SnifferMediaFilter.ALL },
                                )
                                SnifferFilterChip(
                                    label = "${stringResource(R.string.cat_photos)} ($photoCount)",
                                    selected = selectedFilter == SnifferMediaFilter.PHOTO,
                                    onClick = { selectedFilter = SnifferMediaFilter.PHOTO },
                                )
                                SnifferFilterChip(
                                    label = "${stringResource(R.string.cat_video)} ($videoCount)",
                                    selected = selectedFilter == SnifferMediaFilter.VIDEO,
                                    onClick = { selectedFilter = SnifferMediaFilter.VIDEO },
                                )
                                if (avatarCount > 0) {
                                    SnifferFilterChip(
                                        label = stringResource(R.string.sniffer_filter_avatar, avatarCount),
                                        selected = showAvatars,
                                        onClick = { showAvatars = !showAvatars },
                                    )
                                }
                            }

                            // Photo format row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.sniffer_photo_format),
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
                                    text = stringResource(R.string.label_video_mp4),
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
                                        text = stringResource(R.string.sniffer_empty),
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
                                                onDownloadDetected(item.url, item.suggestedFileName(photoFormat), null)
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
                                    .navigationBarsPadding()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(LunaShapes.Control)
                                        .background(colors.tile)
                                        .border(1.dp, colors.line, LunaShapes.Control)
                                        .clickable(onClick = onOpenQueue),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_view_queue),
                                        style = LunaTypography.Meta.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.text,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .heightIn(min = 48.dp)
                                        .clip(LunaShapes.Control)
                                        .background(if (filteredItems.isNotEmpty()) colors.accent else colors.tile)
                                        .clickable(enabled = filteredItems.isNotEmpty()) {
                                            filteredItems.forEach { item ->
                                                if (queuedUrls[item.url] != true) {
                                                    queuedUrls[item.url] = true
                                                    onDownloadDetected(item.url, item.suggestedFileName(photoFormat), null)
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_download_all_count, filteredItems.size),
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
                            ) {
                                inspectedPostMedia = emptyList()
                                lastAutoGrabbedClipboard = null
                            },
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
                        selectedIndices = knownPostIndices.associateWith { false },
                        knownIndices = knownPostIndices,
                        onDismiss = {
                            inspectedPostMedia = emptyList()
                            lastAutoGrabbedClipboard = null
                        },
                        onConfirm = { chosen ->
                            chosen.forEach { media ->
                                queuedUrls[media.url] = true
                                onDownloadDetected(media.url, media.fileName, media.source)
                            }
                            inspectedPostMedia = emptyList()
                            inspectStatusMessage = context.getString(R.string.sniffer_added_count, chosen.size)
                        },
                    )
                }
            }
}

private const val DESKTOP_UA =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private fun WebView.applyBrowserMode(desktopMode: Boolean, url: String?): Boolean {
    // Cloudflare rejects a User-Agent that disagrees with the WebView's Sec-CH-UA client hints,
    // so the WebView's own UA is the default. Google sign-in blocks embedded WebViews ("; wv"),
    // so only its pages get the UA without that token. Returns true when the UA changed.
    val target = when {
        desktopMode -> DESKTOP_UA
        isGoogleSignInHost(url) -> WebSettings.getDefaultUserAgent(context).replace("; wv", "")
        else -> null
    }
    val changed = settings.userAgentString != (target ?: WebSettings.getDefaultUserAgent(context))
    if (changed) settings.userAgentString = target // null restores the WebView default
    settings.useWideViewPort = desktopMode
    settings.loadWithOverviewMode = desktopMode
    return changed
}

internal fun isGoogleSignInHost(url: String?): Boolean =
    runCatching { java.net.URI(url).host }.getOrNull()?.lowercase(Locale.ROOT) == "accounts.google.com"

private fun SharedPreferences.readBrowserBookmarks(): Map<String, String> {
    val entries = runCatching { JSONObject(getString("bookmarks", "{}").orEmpty()) }.getOrNull()
        ?: return emptyMap()
    return entries.keys().asSequence().associateWith { entries.optString(it, it) }
}

private data class QuickDialSite(
    val name: String,
    val subtitle: String,
    val url: String,
    @DrawableRes val iconRes: Int? = null,
    val isBookmark: Boolean = false,
    @StringRes val subtitleRes: Int? = null,
)

private val QUICK_DIAL_SITES = listOf(
    QuickDialSite("Instagram", "", "https://www.instagram.com/", R.drawable.ic_brand_instagram, subtitleRes = R.string.quick_instagram),
    QuickDialSite("Threads", "", "https://www.threads.net/", R.drawable.ic_brand_threads, subtitleRes = R.string.quick_threads),
    QuickDialSite("TikTok", "", "https://www.tiktok.com/", R.drawable.ic_brand_tiktok, subtitleRes = R.string.quick_tiktok),
    QuickDialSite("X", "", "https://x.com/", R.drawable.ic_brand_x, subtitleRes = R.string.quick_x),
    QuickDialSite("YouTube", "", "https://m.youtube.com/", R.drawable.ic_brand_youtube, subtitleRes = R.string.quick_youtube),
    QuickDialSite("Pinterest", "", "https://www.pinterest.com/", R.drawable.ic_brand_pinterest, subtitleRes = R.string.quick_pinterest),
    QuickDialSite("Facebook", "", "https://m.facebook.com/", R.drawable.ic_brand_facebook, subtitleRes = R.string.quick_facebook),
    QuickDialSite("Google", "", "https://www.google.com/", R.drawable.ic_brand_google, subtitleRes = R.string.quick_google),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BrowserQuickDialHome(
    onSelectSite: (String) -> Unit,
    bookmarks: Map<String, String>,
    onRemoveBookmark: (String) -> Unit,
) {
    val colors = LunaTheme.colors
    val savedSites = bookmarks.map { (url, title) ->
        QuickDialSite(title, hostOf(url) ?: url, url, iconRes = null, isBookmark = true)
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier
            .fillMaxSize()
            .background(colors.panel),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.browser_explore),
                    style = LunaTypography.PageTitle.copy(fontSize = 28.sp),
                    color = colors.text,
                )
                Text(
                    text = stringResource(R.string.browser_explore_body),
                    style = LunaTypography.Meta,
                    color = colors.muted,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.browser_quick_dial),
                    style = LunaTypography.CardTitle.copy(fontSize = 14.sp),
                    color = colors.muted,
                )
            }
        }

        items(savedSites + QUICK_DIAL_SITES, key = { "${it.isBookmark}:${it.url}" }) { site ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(LunaShapes.Card)
                    .background(colors.card)
                    .border(1.dp, colors.line, LunaShapes.Card)
                    .combinedClickable(
                        onClick = { onSelectSite(site.url) },
                        onLongClickLabel = if (site.isBookmark) stringResource(R.string.bookmark_remove) else null,
                        onLongClick = if (site.isBookmark) ({ onRemoveBookmark(site.url) }) else null,
                    )
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.tile)
                        .border(1.dp, colors.line, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (site.iconRes != null) {
                        Image(
                            painter = painterResource(site.iconRes),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(22.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = site.name,
                        style = LunaTypography.CardTitle.copy(fontSize = 14.sp),
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = site.subtitleRes?.let { stringResource(it) } ?: site.subtitle,
                        style = LunaTypography.Meta,
                        color = colors.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
