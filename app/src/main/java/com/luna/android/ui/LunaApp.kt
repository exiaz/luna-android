package com.luna.android.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luna.android.AppContainer
import com.luna.android.BuildConfig
import com.luna.android.R
import com.luna.android.engine.EngineStatus
import com.luna.android.extractor.ExtractedMedia
import com.luna.android.engine.DownloadSource
import com.luna.android.extractor.SocialPlatform
import com.luna.android.extractor.UrlExtractor
import com.luna.android.storage.FolderSettings
import android.net.Uri
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import com.luna.android.advanced.AdvancedQuality
import com.luna.android.advanced.shouldUseAdvanced
import com.luna.android.appearance.AppIcon
import com.luna.android.appearance.AppIconSwitcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.luna.android.appearance.CustomLogo
import com.luna.android.storage.SocialPlatform as SocialLogin
import com.luna.android.ui.components.SocialLoginDialog
import com.luna.android.ui.components.PhotoIconDialog
import com.luna.android.flavor.FlavorCapabilities
import com.luna.android.service.DownloadForegroundService
import com.luna.android.service.TrackedDownload
import com.luna.android.ui.components.AddUrlDialog
import com.luna.android.ui.components.DynamicIslandBar
import com.luna.android.ui.components.InAppBrowserScreen
import com.luna.android.ui.components.LocalOverlayInsets
import com.luna.android.ui.components.LunaAmbientBackground
import com.luna.android.ui.components.LunaBottomNav
import com.luna.android.ui.components.PostMediaPickerDialog
import java.io.File
import java.io.FileNotFoundException
import com.luna.android.ui.model.DownloadItem
import com.luna.android.ui.model.DownloadStatus
import com.luna.android.ui.model.LunaStateHolder
import com.luna.android.ui.model.LunaTab
import com.luna.android.ui.model.MediaCategory
import com.luna.android.ui.model.QueueFilter
import com.luna.android.mornye.MornyeEngineState
import com.luna.android.mornye.MornyeLinkDevice
import com.luna.android.mornye.MornyeLinkStatus
import com.luna.android.mornye.MornyePairingInfo
import com.luna.android.mornye.MornyeVerificationChallenge
import com.luna.android.mornye.LunaSideloadUpdate
import com.luna.android.mornye.isNewerStableVersion
import com.luna.android.mornye.latestStableRelease
import com.luna.android.mornye.parseLunaSideloadUpdate
import com.luna.android.storage.MediaKind
import com.luna.android.ui.components.MornyeVerificationDialog
import com.luna.android.ui.screens.DownloadsScreen
import com.luna.android.ui.screens.FilesScreen
import com.luna.android.ui.screens.MusicScreen
import com.luna.android.ui.screens.SettingsScreen
import com.luna.android.ui.theme.LunaTheme
import java.net.URI
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

@Composable
fun LunaApp(
    appContainer: AppContainer? = null,
    stateHolder: LunaStateHolder = remember { LunaStateHolder() },
    initialGrabUrl: String? = null,
    onConsumeGrabUrl: () -> Unit = {},
    initialOpenAddLink: Boolean = false,
    onConsumeOpenAddLink: () -> Unit = {},
) {
    val colors = LunaTheme.colors
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasNotificationPermission by remember { mutableStateOf(checkNotificationPermission(context)) }
    var askedNotificationOnce by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasNotificationPermission = granted || checkNotificationPermission(context)
    }
    var liveFilter by rememberSaveable { mutableStateOf(QueueFilter.ALL) }
    var clipboardPromptUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var lastPromptedClipboardUrl by rememberSaveable { mutableStateOf<String?>(null) }

    val liveNotificationEnabled = if (appContainer == null) true else {
        val enabled by appContainer.liveNotificationEnabled.collectAsStateWithLifecycle()
        enabled
    }

    DisposableEffect(lifecycleOwner, context, appContainer, liveNotificationEnabled, hasNotificationPermission) {
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        fun checkClipboard(): Boolean {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
            val clip = runCatching { cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString() }.getOrNull()
            if (clip.isNullOrBlank()) return false
            val candidate = UrlExtractor.extractFirstHttpUrl(clip)
            val isSupported = candidate != null && (
                UrlExtractor.isGrabbableSocialUrl(candidate) ||
                    (appContainer?.mornyeEngine?.isSupported == true && UrlExtractor.isSupportedMusicUrl(candidate))
                )
            if (isSupported && candidate != lastPromptedClipboardUrl) {
                lastPromptedClipboardUrl = candidate
                clipboardPromptUrl = candidate
            }
            return true
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                hasNotificationPermission = checkNotificationPermission(context)
                if (appContainer != null && liveNotificationEnabled && hasNotificationPermission) {
                    DownloadForegroundService.syncLiveNotification(context)
                }
            } else if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationPermission = checkNotificationPermission(context)
                if (FlavorCapabilities.supportsSocialCapture) {
                    handler.removeCallbacksAndMessages(null)
                    handler.postDelayed({
                        if (!checkClipboard()) {
                            handler.postDelayed({ checkClipboard() }, 400L)
                        }
                    }, 250L)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            handler.removeCallbacksAndMessages(null)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(appContainer) {
        if (appContainer != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !hasNotificationPermission
        ) {
            askedNotificationOnce = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(appContainer, liveNotificationEnabled, hasNotificationPermission) {
        if (appContainer != null && liveNotificationEnabled && hasNotificationPermission) {
            DownloadForegroundService.syncLiveNotification(context)
        }
    }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkNotificationPermission(context)) {
            hasNotificationPermission = true
            return
        }
        val activity = context as? Activity
        val shouldOpenSettings = askedNotificationOnce &&
            activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
        if (shouldOpenSettings) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
            context.startActivity(intent)
        } else {
            askedNotificationOnce = true
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val queueSnapshot = appContainer?.controller?.state?.collectAsStateWithLifecycle()?.value
    val uiState = if (appContainer == null) {
        stateHolder.uiState
    } else {
        val speedLimitEnabled by appContainer.speedLimitEnabled.collectAsStateWithLifecycle()
        val speedLimitMbps by appContainer.speedLimitMbps.collectAsStateWithLifecycle()
        val maxParallelDownloads by appContainer.maxParallelDownloads.collectAsStateWithLifecycle()
        val segmentsPerFile by appContainer.segmentsPerFile.collectAsStateWithLifecycle()
        val wifiOnly by appContainer.wifiOnly.collectAsStateWithLifecycle()
        val backgroundClipboardMonitor by appContainer.backgroundClipboardMonitor.collectAsStateWithLifecycle()
        val photoFormat by appContainer.photoFormat.collectAsStateWithLifecycle()
        val folders by appContainer.folderSettings.collectAsStateWithLifecycle()
        stateHolder.uiState.copy(
            items = remember(queueSnapshot?.items, folders) {
                queueSnapshot?.items.orEmpty().map { it.toUiItem(folders) }
            },
            selectedFilter = liveFilter,
            speedLimitEnabled = speedLimitEnabled,
            speedLimitMbps = speedLimitMbps,
            maxParallelDownloads = maxParallelDownloads,
            segmentsPerFile = segmentsPerFile,
            wifiOnly = wifiOnly,
            backgroundClipboardMonitor = backgroundClipboardMonitor,
            photoFormat = photoFormat,
        )
    }

    val folderSettings = if (appContainer == null) FolderSettings() else {
        val current by appContainer.folderSettings.collectAsStateWithLifecycle()
        current
    }

    var selectedTab by rememberSaveable { mutableStateOf(LunaTab.DOWNLOADS) }
    var selectedDetailId by rememberSaveable { mutableStateOf<String?>(null) }
    var browserMounted by rememberSaveable { mutableStateOf(false) }
    val dynamicIslandEnabled = if (appContainer == null) true else {
        val enabled by appContainer.dynamicIslandEnabled.collectAsStateWithLifecycle()
        enabled
    }
    val islandItem = uiState.primaryActiveItem
    var islandExpanded by remember(islandItem?.id, selectedTab) { mutableStateOf(false) }
    LaunchedEffect(selectedTab) {
        if (selectedTab == LunaTab.BROWSER) browserMounted = true
    }
    BackHandler(enabled = selectedTab != LunaTab.DOWNLOADS) { selectedTab = LunaTab.DOWNLOADS }
    var showAddUrlDialog by rememberSaveable { mutableStateOf(false) }
    var loginPlatformId by rememberSaveable { mutableStateOf<String?>(null) }
    var photoUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var currentIcon by remember { mutableStateOf(AppIcon.LILAC) }
    var iconNeedsRestart by rememberSaveable { mutableStateOf(false) }
    var customLogo by remember { mutableStateOf<ImageBitmap?>(null) }
    // Package-manager IPC and PNG decoding stay off the first composition.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val icon = AppIconSwitcher.current(context)
            val logo = CustomLogo.load(context)?.asImageBitmap()
            icon to logo
        }.let { (icon, logo) ->
            currentIcon = icon
            customLogo = logo
        }
    }
    // PickVisualMedia needs no storage permission and falls back to the document picker by itself.
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> photoUri = uri }
    var showPhotoOptions by remember { mutableStateOf(false) }
    var showHideOriginal by remember { mutableStateOf(false) }
    val engineEnabled = if (appContainer == null) false else {
        val enabled by appContainer.advancedEngineEnabled.collectAsStateWithLifecycle()
        enabled
    }
    val advancedQuality = appContainer?.advancedQuality?.collectAsStateWithLifecycle()?.value ?: AdvancedQuality.BEST
    val advancedAllowPlaylist = appContainer?.advancedAllowPlaylist?.collectAsStateWithLifecycle()?.value ?: false
    var engineVersion by remember { mutableStateOf<String?>(null) }
    var engineUpdateStatus by remember { mutableStateOf<String?>(null) }
    var engineUpdating by remember { mutableStateOf(false) }
    LaunchedEffect(engineEnabled) {
        val engine = appContainer?.advancedEngine ?: return@LaunchedEffect
        if (engineEnabled && engine.isSupported) {
            engine.prepare()
            engineVersion = engine.versionLabel()
        }
    }
    val signedInPlatforms: Set<SocialLogin> = if (appContainer == null) emptySet() else {
        val signedIn by appContainer.signedInPlatforms.collectAsStateWithLifecycle()
        signedIn
    }
    var pendingPickerMedia by remember { mutableStateOf<List<ExtractedMedia>>(emptyList()) }
    var openMornyeExtensions by rememberSaveable { mutableStateOf(false) }
    var pendingMusicQuery by rememberSaveable { mutableStateOf<String?>(null) }
    var extensionsRefreshKey by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var queuedMusicKeys by remember { mutableStateOf(emptySet<String>()) }
    var mornyeLinkStatus by remember { mutableStateOf(MornyeLinkStatus()) }
    var mornyeUpdate by remember { mutableStateOf<LunaSideloadUpdate?>(null) }
    var mornyeUpdateStatus by remember { mutableStateOf<String?>(null) }
    var mornyeCheckingUpdate by remember { mutableStateOf(false) }
    var mornyePairingInfo by remember { mutableStateOf<MornyePairingInfo?>(null) }
    var mornyeLinkDevices by remember { mutableStateOf<List<MornyeLinkDevice>>(emptyList()) }
    val mornyeState by (appContainer?.mornyeEngine?.engineState
        ?: remember { kotlinx.coroutines.flow.MutableStateFlow(MornyeEngineState.UNAVAILABLE) })
        .collectAsStateWithLifecycle()
    val pendingMornyeVerification by (appContainer?.mornyeEngine?.pendingVerification
        ?: remember { kotlinx.coroutines.flow.MutableStateFlow<MornyeVerificationChallenge?>(null) })
        .collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val extensionPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || appContainer == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val tempFile = File(context.cacheDir, "ext-${System.currentTimeMillis()}.mornye-ext")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        tempFile.outputStream().use { out -> input.copyTo(out) }
                    } ?: error("Cannot read selected file.")
                    try {
                        appContainer.mornyeEngine.installExtensionFromFile(tempFile).getOrThrow()
                    } finally {
                        runCatching { tempFile.delete() }
                    }
                }
            }
            result.onSuccess { ext ->
                extensionsRefreshKey++
                snackbarHostState.showSnackbar("Installed ${ext.label}. Turn it on to use.")
            }.onFailure { err ->
                snackbarHostState.showSnackbar(err.message ?: "Failed to install extension")
            }
        }
    }

    fun showInfo(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun openDownloadedItem(item: DownloadItem) {
        val contentUri = item.contentUri
        val file = if (contentUri == null) {
            val path = item.localFilePath
            if (path.isNullOrBlank()) {
                showInfo("${item.name} saved to ${item.savedFolder}")
                return
            }
            File(path).also {
                if (!it.exists()) {
                    showInfo("File not found: ${item.name}")
                    return
                }
            }
        } else {
            null
        }
        runCatching {
            val uri = if (contentUri != null) {
                Uri.parse(contentUri).also {
                    context.contentResolver.openFileDescriptor(it, "r")?.close()
                        ?: throw FileNotFoundException(item.name)
                }
            } else {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", checkNotNull(file))
            }
            val ext = (file?.extension ?: item.name.substringAfterLast('.', "")).lowercase(Locale.ROOT)
            val mime = contentUri?.let { context.contentResolver.getType(uri) }
                ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: when (item.category) {
                    MediaCategory.VIDEO -> "video/*"
                    MediaCategory.PHOTO -> "image/*"
                    MediaCategory.AUDIO -> "audio/*"
                    else -> "*/*"
                }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure { failure ->
            showInfo(
                when {
                    contentUri != null && failure is FileNotFoundException -> "File not found: ${item.name}"
                    contentUri != null && failure is SecurityException -> "${item.name} saved to ${item.savedFolder}"
                    else -> "No app can open ${item.name}"
                },
            )
        }
    }

    fun shareDownloadedItem(item: DownloadItem) {
        val contentUri = item.contentUri
        val file = if (contentUri == null) item.localFilePath?.let(::File)?.takeIf { it.exists() } else null
        if (contentUri == null && file == null) {
            showInfo("${item.name} is not available on disk yet")
            return
        }
        runCatching {
            val uri = if (contentUri != null) {
                Uri.parse(contentUri)
            } else {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", checkNotNull(file))
            }
            val mime = contentUri?.let { context.contentResolver.getType(uri) } ?: "*/*"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share ${item.name}"))
        }.onFailure {
            showInfo("Couldn't share ${item.name}")
        }
    }

    fun removeDownloadItem(id: String) {
        if (appContainer == null) {
            stateHolder.removeItem(id)
        } else {
            appContainer.cancelMornyeItem(id)
            DownloadForegroundService.cancel(context, id)
        }
        if (selectedDetailId == id) selectedDetailId = null
    }

    fun shareMultipleItems(items: List<DownloadItem>) {
        if (items.size == 1) {
            shareDownloadedItem(items.first())
            return
        }
        val uris = ArrayList<Uri>()
        items.forEach { item ->
            val u = item.contentUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
                ?: item.localFilePath?.let(::File)?.takeIf { it.exists() }?.let {
                    runCatching { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) }.getOrNull()
                }
            if (u != null) uris.add(u)
        }
        if (uris.isEmpty()) {
            showInfo("Selected files are not available on disk")
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share ${uris.size} files"))
        }.onFailure { showInfo("Couldn't share selected files") }
    }

    fun deleteLibraryItems(items: List<DownloadItem>, deleteFromStorage: Boolean) {
        if (deleteFromStorage) {
            items.forEach { item ->
                item.contentUri?.let { uriStr ->
                    runCatching { context.contentResolver.delete(Uri.parse(uriStr), null, null) }
                }
                item.localFilePath?.let { path ->
                    runCatching { File(path).takeIf { it.exists() }?.delete() }
                }
            }
        }
        items.forEach { removeDownloadItem(it.id) }
        val count = items.size
        showInfo(
            if (deleteFromStorage) {
                if (count == 1) "Deleted 1 file" else "Deleted $count files"
            } else {
                if (count == 1) "Removed 1 item from history" else "Removed $count items from history"
            },
        )
    }

    fun clearLibraryHistory(deleteFromStorage: Boolean) {
        val completed = uiState.completedItems
        if (completed.isEmpty()) return
        deleteLibraryItems(completed, deleteFromStorage)
    }

    fun startUrlDownload(rawInput: String) {
        val url = UrlExtractor.extractFirstHttpUrl(rawInput) ?: rawInput.trim()
        if (url.isBlank()) return
        if (appContainer != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            val useAdvanced = appContainer.advancedEngineEnabled.value &&
                appContainer.advancedEngine.isSupported &&
                shouldUseAdvanced(url)
            if (shouldTrySocialPickerFirst(url, FlavorCapabilities.supportsSocialCapture)) {
                showInfo("Fetching HD media...")
                scope.launch {
                    val extracted = runCatching { appContainer.socialExtractor.extract(url) }
                        .getOrDefault(emptyList())
                    when {
                        extracted.isNotEmpty() -> {
                            pendingPickerMedia = extracted
                        }
                        useAdvanced -> {
                            DownloadForegroundService.enqueue(context, url)
                            selectedTab = LunaTab.DOWNLOADS
                            showInfo("Downloading with yt-dlp...")
                        }
                        else -> {
                            showInfo("Couldn't fetch public media. Try the Browser tab.")
                        }
                    }
                }
            } else if (useAdvanced) {
                DownloadForegroundService.enqueue(context, url)
                selectedTab = LunaTab.DOWNLOADS
            } else if (FlavorCapabilities.supportsSocialCapture &&
                UrlExtractor.classifyPlatform(url) != SocialPlatform.DIRECT
            ) {
                showInfo("Fetching HD media...")
                scope.launch {
                    val extracted = runCatching { appContainer.socialExtractor.extract(url) }
                        .getOrDefault(emptyList())
                    if (extracted.isEmpty()) {
                        showInfo("Couldn't fetch public media. Try the Browser tab.")
                    } else {
                        pendingPickerMedia = extracted
                    }
                }
            } else {
                DownloadForegroundService.enqueue(context, url)
                selectedTab = LunaTab.DOWNLOADS
            }
        } else if (stateHolder.addUrl(url)) {
            selectedTab = LunaTab.DOWNLOADS
            showInfo("Added to queue")
        }
    }

    fun enqueueFromSniffer(url: String, fileName: String, source: DownloadSource?) {
        if (appContainer != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            DownloadForegroundService.enqueue(context, url, fileName, source)
        } else {
            stateHolder.addUrl(url)
        }
    }

    LaunchedEffect(initialGrabUrl) {
        val url = initialGrabUrl?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        onConsumeGrabUrl()
        startUrlDownload(url)
    }

    LaunchedEffect(initialOpenAddLink) {
        if (initialOpenAddLink) {
            onConsumeOpenAddLink()
            showAddUrlDialog = true
        }
    }

    fun toggleItemPause(id: String) {
        if (appContainer == null) {
            stateHolder.toggleItemPause(id)
        } else {
            val item = appContainer.controller.state.value.items.firstOrNull { it.id == id } ?: return
            when (item.status) {
                EngineStatus.DOWNLOADING, EngineStatus.PROBING, EngineStatus.QUEUED ->
                    DownloadForegroundService.pause(context, id)
                EngineStatus.PAUSED, EngineStatus.FAILED, EngineStatus.LINK_EXPIRED ->
                    DownloadForegroundService.resume(context, id)
                else -> Unit
            }
        }
    }

    fun clearCompleted() {
        if (appContainer == null) {
            stateHolder.clearCompleted()
            return
        }
        // Cancel on a COMPLETED entry only drops the queue/history row; the saved file is kept.
        appContainer.controller.state.value.items
            .filter { it.status == EngineStatus.COMPLETED }
            .forEach { DownloadForegroundService.cancel(context, it.id) }
    }

    fun toggleSpeedLimit() {
        if (appContainer == null) {
            stateHolder.toggleSpeedLimit()
        } else {
            appContainer.setSpeedLimit(!appContainer.speedLimitEnabled.value)
        }
    }

    // The dock is a normal layout sibling below the content, so screens need no extra bottom inset.
    CompositionLocalProvider(
        LocalOverlayInsets provides PaddingValues(0.dp),
    ) {
        LunaAmbientBackground {
            Column(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .statusBarsPadding(),
                ) {
                    DynamicIslandBar(
                        item = islandItem,
                        visible = dynamicIslandEnabled && selectedTab != LunaTab.DOWNLOADS,
                        expanded = islandExpanded,
                        onToggleExpand = { islandExpanded = !islandExpanded },
                        onTogglePause = ::toggleItemPause,
                        onOpenDetail = { id ->
                            islandExpanded = false
                            selectedDetailId = id
                            selectedTab = LunaTab.DOWNLOADS
                        },
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        if (browserMounted || selectedTab == LunaTab.BROWSER) {
                            val pendingDownloadUrls = remember(queueSnapshot?.items) {
                                queueSnapshot?.items.orEmpty().asSequence()
                                    .filter { it.status in browserPendingStatuses }
                                    .map { it.url }
                                    .toSet()
                            }
                            InAppBrowserScreen(
                                initialUrl = "",
                                photoFormat = uiState.photoFormat,
                                onSelectPhotoFormat = { format ->
                                    if (appContainer == null) stateHolder.setPhotoFormat(format)
                                    else appContainer.setPhotoFormat(format)
                                },
                                onExtractPublicUrl = { publicUrl ->
                                    startUrlDownload(publicUrl)
                                },
                                onInspectPostUrl = appContainer?.let { container ->
                                    { url -> container.socialExtractor.extract(url) }
                                },
                                onBackOrClose = { selectedTab = LunaTab.DOWNLOADS },
                                onDownloadDetected = ::enqueueFromSniffer,
                                pendingDownloadUrls = pendingDownloadUrls,
                                onOpenQueue = { selectedTab = LunaTab.DOWNLOADS },
                                isActiveTab = selectedTab == LunaTab.BROWSER,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zIndex(if (selectedTab == LunaTab.BROWSER) 1f else -1f)
                                    .alpha(if (selectedTab == LunaTab.BROWSER) 1f else 0f),
                            )
                        }

                        if (selectedTab != LunaTab.BROWSER) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .zIndex(2f),
                            ) {
                                when (selectedTab) {
                                    LunaTab.DOWNLOADS -> DownloadsScreen(
                                        uiState = uiState,
                                        currentIcon = currentIcon,
                                        customLogo = customLogo,
                                        selectedDetailId = selectedDetailId,
                                        onSelectDetail = { selectedDetailId = it },
                                        onSelectFilter = { filter ->
                                            if (appContainer == null) stateHolder.setFilter(filter) else liveFilter = filter
                                        },
                                        onToggleItemPause = ::toggleItemPause,
                                        onPauseAll = {
                                            if (appContainer == null) stateHolder.togglePauseAll()
                                            else DownloadForegroundService.pauseAll(context)
                                        },
                                        onResumeAll = {
                                            if (appContainer == null) stateHolder.togglePauseAll()
                                            else DownloadForegroundService.resumeAll(context)
                                        },
                                        onRetryAllFailed = {
                                            if (appContainer == null) {
                                                uiState.items.filter { it.status == DownloadStatus.FAILED }
                                                    .forEach { stateHolder.toggleItemPause(it.id) }
                                            } else {
                                                appContainer.controller.retryAllFailed(appContainer.downloadDir)
                                            }
                                        },
                                        onRemoveItem = ::removeDownloadItem,
                                        onShareItems = ::shareMultipleItems,
                                        onDeleteItems = ::deleteLibraryItems,
                                        onOpenAddUrl = { showAddUrlDialog = true },
                                        onOpenCompletedItem = ::openDownloadedItem,
                                    )

                                    LunaTab.MUSIC -> if (appContainer != null) {
                                        MusicScreen(
                                            engine = appContainer.mornyeEngine,
                                            engineState = mornyeState,
                                            preferences = appContainer.mornyePreferences,
                                            musicFolderLabel = folderSettings.pathFor(MediaKind.AUDIO),
                                            queuedTrackKeys = queuedMusicKeys,
                                            onQueueTracks = { tracks, opts ->
                                                queuedMusicKeys = queuedMusicKeys + tracks.map { "${it.id}:${it.name}" }
                                                appContainer.enqueueMornyeTracks(tracks, opts)
                                                showInfo(
                                                    if (tracks.size == 1) "Queued ${tracks.first().name}"
                                                    else "Queued ${tracks.size} tracks",
                                                )
                                            },
                                            onPickExtensionFile = {
                                                extensionPicker.launch(arrayOf("*/*"))
                                            },
                                            openExtensionsInitially = openMornyeExtensions,
                                            onConsumeOpenExtensions = { openMornyeExtensions = false },
                                            initialMusicQuery = pendingMusicQuery,
                                            onConsumeInitialMusicQuery = { pendingMusicQuery = null },
                                            extensionsRefreshKey = extensionsRefreshKey,
                                        )
                                    }

                                    LunaTab.LIBRARY -> FilesScreen(
                                        uiState = uiState,
                                        onOpenItem = ::openDownloadedItem,
                                        onShareItem = ::shareDownloadedItem,
                                        onShareItems = ::shareMultipleItems,
                                        onRemoveItem = ::removeDownloadItem,
                                        onDeleteItems = ::deleteLibraryItems,
                                        onClearHistory = ::clearLibraryHistory,
                                        onOpenAddUrl = { showAddUrlDialog = true },
                                        onRedownloadItem = { item -> item.sourceUrl?.let(::startUrlDownload) },
                                    )

                                    LunaTab.SETTINGS -> SettingsScreen(
                                        uiState = uiState,
                                        hasNotificationPermission = hasNotificationPermission,
                                        onRequestNotificationPermission = ::requestNotificationPermission,
                                        onSelectPhotoFormat = { format ->
                                            if (appContainer == null) stateHolder.setPhotoFormat(format)
                                            else appContainer.setPhotoFormat(format)
                                        },
                                        folders = folderSettings,
                                        onChangeFolders = { appContainer?.setFolderSettings(it) },
                                        currentIcon = currentIcon,
                                        customLogo = customLogo,
                                        iconNeedsRestart = iconNeedsRestart,
                                        onSelectIcon = { icon ->
                                            if (AppIconSwitcher.apply(context, icon)) {
                                                currentIcon = icon
                                                iconNeedsRestart = true
                                            } else {
                                                showInfo("Couldn't change the icon")
                                            }
                                        },
                                        onPickPhoto = {
                                            if (customLogo != null) showPhotoOptions = true
                                            else photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                        },
                                        onRestart = {
                                            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
                                            if (launch != null) {
                                                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                                context.startActivity(launch)
                                                (context as? Activity)?.finishAffinity()
                                            } else {
                                                showInfo("Couldn't resolve launch intent")
                                            }
                                        },
                                        signedInPlatforms = signedInPlatforms,
                                        onSignIn = { loginPlatformId = it.id },
                                        onSignOut = {
                                            appContainer?.signOut(it)
                                            showInfo("Signed out of ${it.label}")
                                        },
                                        engineSupported = appContainer?.advancedEngine?.isSupported == true,
                                        engineEnabled = engineEnabled,
                                        engineVersion = engineVersion,
                                        engineUpdateStatus = engineUpdateStatus,
                                        engineUpdating = engineUpdating,
                                        selectedQuality = advancedQuality,
                                        allowPlaylist = advancedAllowPlaylist,
                                        onSelectQuality = { appContainer?.setAdvancedQuality(it) },
                                        onToggleAllowPlaylist = {
                                            appContainer?.let { it.setAdvancedAllowPlaylist(!it.advancedAllowPlaylist.value) }
                                        },
                                        onToggleEngine = {
                                            appContainer?.let { it.advancedEngineEnabled.value = !it.advancedEngineEnabled.value }
                                        },
                                        onUpdateEngine = {
                                            val engine = appContainer?.advancedEngine
                                            if (engine != null && !engineUpdating) {
                                                engineUpdating = true
                                                scope.launch {
                                                    engineUpdateStatus = engine.updateEngine().fold({ it }, { "Update failed" })
                                                    engineVersion = engine.versionLabel()
                                                    engineUpdating = false
                                                }
                                            }
                                        },
                                        mornyeSupported = appContainer?.mornyeEngine?.isSupported == true,
                                        mornyeState = mornyeState,
                                        mornyeVersion = BuildConfig.MORNYE_VERSION,
                                        mornyeUpdateStatus = mornyeUpdateStatus,
                                        mornyeCheckingUpdate = mornyeCheckingUpdate,
                                        hasMornyeUpdate = mornyeUpdate != null,
                                        onCheckMornyeUpdate = {
                                            val client = appContainer?.okHttpClient ?: return@SettingsScreen
                                            if (mornyeCheckingUpdate) return@SettingsScreen
                                            mornyeUpdate = null
                                            mornyeUpdateStatus = null
                                            mornyeCheckingUpdate = true
                                            scope.launch {
                                                try {
                                                    val release = latestStableRelease(client, "exiaz/luna-android")
                                                    val update = parseLunaSideloadUpdate(release, BuildConfig.VERSION_NAME)
                                                    mornyeUpdate = update
                                                    mornyeUpdateStatus = if (update != null) {
                                                        context.getString(R.string.mornye_update_available, update.version)
                                                    } else {
                                                        val upstream = latestStableRelease(client, "mornyeapp/Mornye")
                                                            .optString("tag_name").removePrefix("v")
                                                        if (isNewerStableVersion(upstream, BuildConfig.MORNYE_VERSION)) {
                                                            context.getString(R.string.mornye_update_upstream_only, upstream)
                                                        } else {
                                                            context.getString(R.string.mornye_update_no_luna_release)
                                                        }
                                                    }
                                                } catch (cancelled: CancellationException) {
                                                    throw cancelled
                                                } catch (_: Exception) {
                                                    mornyeUpdateStatus = context.getString(R.string.mornye_update_check_failed)
                                                } finally {
                                                    mornyeCheckingUpdate = false
                                                }
                                            }
                                        },
                                        onDownloadMornyeUpdate = {
                                            val update = mornyeUpdate ?: return@SettingsScreen
                                            try {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.apkUrl)))
                                            } catch (_: android.content.ActivityNotFoundException) {
                                                mornyeUpdateStatus = context.getString(R.string.mornye_update_browser_unavailable)
                                            }
                                        },
                                        mornyeLinkStatus = mornyeLinkStatus,
                                        mornyePairingInfo = mornyePairingInfo,
                                        mornyeLinkDevices = mornyeLinkDevices,
                                        onOpenMornyeExtensions = {
                                            openMornyeExtensions = true
                                            selectedTab = LunaTab.MUSIC
                                        },
                                        onToggleMornyeLink = {
                                            val engine = appContainer?.mornyeEngine ?: return@SettingsScreen
                                            scope.launch {
                                                if (mornyeLinkStatus.running) {
                                                    engine.stopLink()
                                                        .onSuccess {
                                                            mornyeLinkStatus = MornyeLinkStatus(running = false)
                                                            mornyePairingInfo = null
                                                        }
                                                        .onFailure { showInfo(it.message ?: "Failed to stop Mornye Link") }
                                                } else {
                                                    engine.startLink(Build.MODEL ?: "Luna Android")
                                                        .onSuccess { status ->
                                                            mornyeLinkStatus = status
                                                            mornyeLinkDevices = engine.getLinkDevices().getOrDefault(emptyList())
                                                        }
                                                        .onFailure { showInfo(it.message ?: "Failed to start Mornye Link") }
                                                }
                                            }
                                        },
                                        onBeginMornyePairing = {
                                            val engine = appContainer?.mornyeEngine ?: return@SettingsScreen
                                            scope.launch {
                                                engine.beginPairing()
                                                    .onSuccess { mornyePairingInfo = it }
                                                    .onFailure { showInfo(it.message ?: "Failed to start pairing") }
                                            }
                                        },
                                        onRevokeMornyeDevice = { deviceId ->
                                            val engine = appContainer?.mornyeEngine ?: return@SettingsScreen
                                            scope.launch {
                                                engine.revokeLinkDevice(deviceId)
                                                mornyeLinkDevices = engine.getLinkDevices().getOrDefault(emptyList())
                                            }
                                        },
                                        dynamicIslandEnabled = dynamicIslandEnabled,
                                        onToggleDynamicIsland = {
                                            appContainer?.setDynamicIslandEnabled(!dynamicIslandEnabled)
                                            if (dynamicIslandEnabled) islandExpanded = false
                                        },
                                        liveNotificationEnabled = liveNotificationEnabled,
                                        onToggleLiveNotification = {
                                            val next = !liveNotificationEnabled
                                            appContainer?.setLiveNotificationEnabled(next)
                                            if (appContainer != null) {
                                                if (next) {
                                                    if (hasNotificationPermission) {
                                                        DownloadForegroundService.syncLiveNotification(context)
                                                    } else {
                                                        requestNotificationPermission()
                                                    }
                                                } else {
                                                    DownloadForegroundService.stopIdle(context)
                                                }
                                            }
                                        },
                                        onToggleWifiOnly = {
                                            if (appContainer == null) stateHolder.toggleWifiOnly()
                                            else appContainer.setWifiOnly(!appContainer.wifiOnly.value)
                                        },
                                        onToggleBackgroundClipboard = {
                                            if (appContainer == null) {
                                                stateHolder.toggleBackgroundClipboard()
                                            } else {
                                                val next = !appContainer.backgroundClipboardMonitor.value
                                                appContainer.setBackgroundClipboardMonitor(next)
                                                if (next && liveNotificationEnabled && hasNotificationPermission) {
                                                    DownloadForegroundService.syncLiveNotification(context)
                                                }
                                            }
                                        },
                                        onToggleSpeedLimit = ::toggleSpeedLimit,
                                        onSelectSpeedLimitMbps = { mbps -> appContainer?.setSpeedLimit(uiState.speedLimitEnabled, mbps) },
                                        onSelectMaxParallel = { appContainer?.setMaxParallelDownloads(it) },
                                        onSelectSegmentsPerFile = { appContainer?.setSegmentsPerFile(it) },
                                    )

                                    LunaTab.BROWSER -> Unit
                                }
                            }
                        }

                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier.align(Alignment.BottomCenter).zIndex(5f),
                        )

                        clipboardPromptUrl?.let { clipUrl ->
                            val isMusicLink = appContainer?.mornyeEngine?.isSupported == true &&
                                UrlExtractor.isSupportedMusicUrl(clipUrl)
                            androidx.compose.material3.Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                                    .zIndex(6f),
                                shape = com.luna.android.ui.theme.LunaShapes.Tile,
                                color = colors.card,
                                border = androidx.compose.foundation.BorderStroke(1.dp, colors.accent),
                                shadowElevation = 12.dp,
                            ) {
                                androidx.compose.foundation.layout.Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isMusicLink) "Music link copied" else "Supported link copied",
                                            style = com.luna.android.ui.theme.LunaTypography.CardTitle,
                                            color = colors.text,
                                        )
                                        Text(
                                            text = clipUrl,
                                            style = com.luna.android.ui.theme.LunaTypography.Meta,
                                            color = colors.muted,
                                            maxLines = 1,
                                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        )
                                    }
                                    androidx.compose.material3.Button(
                                        onClick = {
                                            clipboardPromptUrl = null
                                            lastPromptedClipboardUrl = null
                                            if (isMusicLink) {
                                                pendingMusicQuery = clipUrl
                                                selectedTab = LunaTab.MUSIC
                                            } else {
                                                startUrlDownload(clipUrl)
                                            }
                                        },
                                        shape = com.luna.android.ui.theme.LunaShapes.Control,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                            containerColor = colors.accent,
                                            contentColor = colors.onAccent,
                                        ),
                                    ) {
                                        Text(if (isMusicLink) "Open in Music" else "Select media", maxLines = 1)
                                    }
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(colors.tile)
                                            .clickable {
                                                clipboardPromptUrl = null
                                                lastPromptedClipboardUrl = null
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Close",
                                            tint = colors.muted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                LunaBottomNav(
                    selectedTab = selectedTab,
                    activeCount = uiState.activeCount,
                    onSelectTab = { selectedTab = it },
                    showMusicTab = appContainer?.mornyeEngine?.isSupported == true,
                )
            }
        }
    }

    SocialLogin.entries.firstOrNull { it.id == loginPlatformId }?.let { platform ->
        SocialLoginDialog(
            platform = platform,
            onSignedIn = { cookies ->
                val stored = appContainer?.onSocialLoginFinished(platform, cookies) == true
                loginPlatformId = null
                showInfo(if (stored) "Signed in to ${platform.label}" else "Couldn't save the ${platform.label} session")
            },
            onDismiss = { loginPlatformId = null },
        )
    }

    if (showHideOriginal) {
        AlertDialog(
            onDismissRequest = { showHideOriginal = false },
            containerColor = colors.card,
            title = { Text("Use only your photo?", color = colors.text) },
            text = {
                Text(
                    "Android can't repaint Luna's own icon, so your photo is a shortcut. Tap Add, then hide the " +
                        "original icon so only the photo remains. Don't delete the shortcut afterwards. " +
                        "If the shortcut shows a small badge (Xiaomi does this), long-press the home screen > Widgets > " +
                        "Luna photo icon and place that instead; it usually has no badge. " +
                        "Remove photo brings the original icon back.",
                    color = colors.muted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    // The dialog stays open until the shortcut really exists, so the user can tap Add first.
                    // Never leave the app without a launcher entry: require the photo shortcut to be pinned first.
                    val pinned = runCatching {
                        context.getSystemService(android.content.pm.ShortcutManager::class.java)
                            ?.pinnedShortcuts?.any { it.id == "luna_photo_shortcut" } == true
                    }.getOrDefault(false)
                    if (pinned) showHideOriginal = false
                    showInfo(
                        when {
                            !pinned -> "Add the photo shortcut to your home screen first, then tap Hide original again."
                            AppIconSwitcher.hideAllLauncherIcons(context) -> "Original icon hidden"
                            else -> "Couldn't hide the original icon"
                        },
                    )
                }) { Text("Hide original", color = colors.accent) }
            },
            dismissButton = { TextButton(onClick = { showHideOriginal = false }) { Text("Keep both", color = colors.muted) } },
        )
    }

    if (showPhotoOptions) {
        AlertDialog(
            onDismissRequest = { showPhotoOptions = false },
            containerColor = colors.card,
            title = { Text("Custom photo", color = colors.text) },
            confirmButton = {
                TextButton(onClick = {
                    showPhotoOptions = false
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("Change photo", color = colors.accent) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPhotoOptions = false
                    CustomLogo.clear(context)
                    customLogo = null
                    // Bring the stock launcher icon back in case it was hidden for the photo shortcut.
                    AppIconSwitcher.apply(context, AppIcon.LILAC)
                    currentIcon = AppIcon.LILAC
                    showInfo("Custom photo removed")
                }) { Text("Remove photo", color = colors.muted) }
            },
        )
    }

    pendingMornyeVerification?.let { challenge ->
        MornyeVerificationDialog(
            challenge = challenge,
            onVerified = { grant -> appContainer?.mornyeEngine?.submitVerificationGrant(challenge.expectedState, grant) },
            onDismiss = { appContainer?.mornyeEngine?.submitVerificationGrant(challenge.expectedState, null) },
        )
    }

    photoUri?.let { uri ->
        PhotoIconDialog(
            uri = uri,
            onDismiss = { photoUri = null },
            onDone = { shortcutRequested ->
                customLogo = CustomLogo.load(context)?.asImageBitmap()
                photoUri = null
                if (shortcutRequested) showHideOriginal = true
                showInfo(
                    if (shortcutRequested) {
                        "Logo saved. Confirm the home-screen shortcut. If none appears, allow Home screen shortcuts in App info > Permissions (Xiaomi)."
                    } else {
                        "Logo saved in the app. Your launcher can't use a photo as the app icon or add a shortcut; pick Lilac, Mono or Glow instead. On Xiaomi, check App info > Permissions > Home screen shortcuts."
                    },
                )
            },
            onError = {
                photoUri = null
                showInfo("Couldn't save the logo")
            },
        )
    }

    if (showAddUrlDialog) {
        AddUrlDialog(
            photoFormat = uiState.photoFormat,
            onSelectPhotoFormat = { format ->
                if (appContainer == null) stateHolder.setPhotoFormat(format)
                else appContainer.setPhotoFormat(format)
            },
            onDismiss = { showAddUrlDialog = false },
            onAddUrl = ::startUrlDownload,
        )
    }

    if (pendingPickerMedia.isNotEmpty()) {
        PostMediaPickerDialog(
            items = pendingPickerMedia,
            onDismiss = { pendingPickerMedia = emptyList() },
            onConfirm = { chosen ->
                chosen.forEach { media ->
                    DownloadForegroundService.enqueue(context, media.url, media.fileName, media.source)
                }
                pendingPickerMedia = emptyList()
                selectedTab = LunaTab.DOWNLOADS
            },
        )
    }
}

private fun checkNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
}

private fun TrackedDownload.toUiItem(folders: FolderSettings): DownloadItem {
    val name = fileName.ifBlank {
        runCatching { URI(url).path.trimEnd('/').substringAfterLast('/') }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "Download"
    }
    val lower = name.lowercase(Locale.ROOT)
    val category = when {
        url.startsWith("mornye://") -> MediaCategory.AUDIO
        externalProgress != null -> MediaCategory.VIDEO
        lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".webm") || lower.endsWith(".mov") ->
            MediaCategory.VIDEO
        lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") ->
            MediaCategory.PHOTO
        lower.endsWith(".flac") || lower.endsWith(".mp3") || lower.endsWith(".m4a") ||
            lower.endsWith(".wav") || lower.endsWith(".opus") || lower.endsWith(".ogg") ->
            MediaCategory.AUDIO
        lower.endsWith(".zip") || lower.endsWith(".7z") || lower.endsWith(".rar") || lower.endsWith(".tar.gz") ->
            MediaCategory.ARCHIVE
        else -> MediaCategory.FILE
    }
    val uiStatus = when (status) {
        EngineStatus.QUEUED -> DownloadStatus.QUEUED
        EngineStatus.PROBING, EngineStatus.DOWNLOADING -> DownloadStatus.DOWNLOADING
        EngineStatus.PAUSED -> DownloadStatus.PAUSED
        EngineStatus.COMPLETED -> DownloadStatus.COMPLETED
        EngineStatus.LINK_EXPIRED, EngineStatus.FAILED -> DownloadStatus.FAILED
    }
    val isExternal = externalProgress != null
    val progress = externalProgress
        ?: if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val eta = when {
        uiStatus == DownloadStatus.QUEUED -> "Queued"
        uiStatus == DownloadStatus.PAUSED -> "Paused"
        uiStatus == DownloadStatus.COMPLETED -> "Done"
        uiStatus == DownloadStatus.FAILED -> errorMessage ?: "Failed"
        isExternal -> if (externalEtaSeconds > 0L) {
            String.format(Locale.US, "%d:%02d", externalEtaSeconds / 60L, externalEtaSeconds % 60L)
        } else {
            "--:--"
        }
        speedBytesPerSec > 0L && totalBytes > downloadedBytes -> {
            val secs = (totalBytes - downloadedBytes) / speedBytesPerSec
            String.format(Locale.US, "%02d:%02d", secs / 60, secs % 60)
        }
        else -> "--:--"
    }
    val folder = if (status == EngineStatus.COMPLETED) {
        publishedFolder ?: if (category == MediaCategory.AUDIO) folders.pathFor(MediaKind.AUDIO) else folders.resolve(name, url)
    } else {
        if (category == MediaCategory.AUDIO) folders.pathFor(MediaKind.AUDIO) else folders.resolve(name, url)
    }
    return DownloadItem(
        id = id,
        name = name,
        sourceLabel = if (url.startsWith("mornye://")) "Mornye" else runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("Direct"),
        category = category,
        status = uiStatus,
        downloadedBytes = downloadedBytes,
        totalBytes = if (isExternal) totalBytes else totalBytes.coerceAtLeast(0L),
        speedBytesPerSec = speedBytesPerSec,
        etaLabel = eta,
        segments = segmentCount.coerceAtLeast(1),
        progress = progress,
        savedFolder = folder,
        localFilePath = finalFilePath.takeIf { it.isNotBlank() },
        isExternal = isExternal,
        contentUri = contentUri,
        sourceUrl = source?.postUrl ?: url,
    )
}

private val browserPendingStatuses = setOf(
    EngineStatus.QUEUED, EngineStatus.PROBING, EngineStatus.DOWNLOADING, EngineStatus.PAUSED,
)

internal fun shouldTrySocialPickerFirst(url: String, supportsSocialCapture: Boolean): Boolean {
    if (!supportsSocialCapture) return false
    val platform = UrlExtractor.classifyPlatform(url)
    return platform != SocialPlatform.DIRECT && platform != SocialPlatform.YOUTUBE
}
