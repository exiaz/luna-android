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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.luna.android.engine.EngineStatus
import com.luna.android.extractor.ExtractedMedia
import com.luna.android.extractor.SocialPlatform
import com.luna.android.extractor.UrlExtractor
import com.luna.android.storage.FolderSettings
import android.net.Uri
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import com.luna.android.advanced.shouldUseAdvanced
import com.luna.android.appearance.AppIcon
import com.luna.android.appearance.AppIconSwitcher
import com.luna.android.island.IslandOverlayProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.luna.android.appearance.CustomLogo
import com.luna.android.ui.components.InstagramLoginDialog
import com.luna.android.ui.components.PhotoIconDialog
import com.luna.android.flavor.FlavorCapabilities
import com.luna.android.service.DownloadForegroundService
import com.luna.android.service.TrackedDownload
import com.luna.android.ui.components.AddUrlDialog
import com.luna.android.ui.components.LocalHazeState
import com.luna.android.ui.components.LocalOverlayInsets
import com.luna.android.ui.components.LunaBottomNav
import com.luna.android.ui.components.PostMediaPickerDialog
import com.luna.android.ui.components.WebViewSnifferDialog
import com.luna.android.ui.components.rememberLunaHazeState
import java.io.File
import java.io.FileNotFoundException
import com.luna.android.ui.model.DownloadItem
import com.luna.android.ui.model.DownloadStatus
import com.luna.android.ui.model.LunaStateHolder
import com.luna.android.ui.model.LunaTab
import com.luna.android.ui.model.MediaCategory
import com.luna.android.ui.model.QueueFilter
import com.luna.android.ui.screens.FilesScreen
import com.luna.android.ui.screens.HomeScreen
import com.luna.android.ui.screens.LiveQueueScreen
import com.luna.android.ui.screens.SettingsScreen
import com.luna.android.ui.theme.LunaTheme
import dev.chrisbanes.haze.haze
import java.net.URI
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun LunaApp(
    appContainer: AppContainer? = null,
    stateHolder: LunaStateHolder = remember { LunaStateHolder() },
    initialGrabUrl: String? = null,
    onConsumeGrabUrl: () -> Unit = {},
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
    var pendingIsland by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationPermission = checkNotificationPermission(context)
                if (pendingIsland) {
                    pendingIsland = false
                    if (IslandOverlayProvider.isAvailable(context)) appContainer?.dynamicIslandOverlay?.value = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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

    val uiState = if (appContainer == null) {
        stateHolder.uiState
    } else {
        val snapshot by appContainer.controller.state.collectAsStateWithLifecycle()
        val speedLimitEnabled by appContainer.speedLimitEnabled.collectAsStateWithLifecycle()
        val wifiOnly by appContainer.wifiOnly.collectAsStateWithLifecycle()
        val dynamicIslandOverlay by appContainer.dynamicIslandOverlay.collectAsStateWithLifecycle()
        val backgroundClipboardMonitor by appContainer.backgroundClipboardMonitor.collectAsStateWithLifecycle()
        val photoFormat by appContainer.photoFormat.collectAsStateWithLifecycle()
        val folders by appContainer.folderSettings.collectAsStateWithLifecycle()
        stateHolder.uiState.copy(
            items = remember(snapshot.items, folders) { snapshot.items.map { it.toUiItem(folders) } },
            selectedFilter = liveFilter,
            speedLimitEnabled = speedLimitEnabled,
            wifiOnly = wifiOnly,
            dynamicIslandOverlay = dynamicIslandOverlay,
            backgroundClipboardMonitor = backgroundClipboardMonitor,
            photoFormat = photoFormat,
        )
    }

    val folderSettings = if (appContainer == null) FolderSettings() else {
        val current by appContainer.folderSettings.collectAsStateWithLifecycle()
        current
    }

    var selectedTab by rememberSaveable { mutableStateOf(LunaTab.HOME) }
    BackHandler(enabled = selectedTab != LunaTab.HOME) { selectedTab = LunaTab.HOME }
    var showAddUrlDialog by rememberSaveable { mutableStateOf(false) }
    var showInstagramLogin by rememberSaveable { mutableStateOf(false) }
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
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> photoUri = uri }
    val engineEnabled = if (appContainer == null) false else {
        val enabled by appContainer.advancedEngineEnabled.collectAsStateWithLifecycle()
        enabled
    }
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
    val instagramSignedIn = if (appContainer == null) false else {
        val signedIn by appContainer.instagramSignedIn.collectAsStateWithLifecycle()
        signedIn
    }
    var showSnifferDialog by rememberSaveable { mutableStateOf(false) }
    var pendingPickerMedia by remember { mutableStateOf<List<ExtractedMedia>>(emptyList()) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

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

    fun startUrlDownload(url: String) {
        if (appContainer != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            if (appContainer.advancedEngineEnabled.value && appContainer.advancedEngine.isSupported &&
                shouldUseAdvanced(url)
            ) {
                DownloadForegroundService.enqueue(context, url)
                selectedTab = LunaTab.LIVE
            } else if (FlavorCapabilities.supportsSocialCapture &&
                UrlExtractor.classifyPlatform(url) != SocialPlatform.DIRECT
            ) {
                showInfo("Fetching HD media...")
                scope.launch {
                    val extracted = runCatching { appContainer.socialExtractor.extract(url) }
                        .getOrDefault(emptyList())
                    when {
                        extracted.isEmpty() -> {
                            showInfo("Couldn't fetch public media. Try the Media Browser.")
                        }
                        else -> {
                            pendingPickerMedia = extracted
                        }
                    }
                }
            } else {
                DownloadForegroundService.enqueue(context, url)
                selectedTab = LunaTab.LIVE
            }
        } else if (stateHolder.addUrl(url)) {
            selectedTab = LunaTab.LIVE
            showInfo("Added to queue")
        }
    }

    fun enqueueFromSniffer(url: String, fileName: String) {
        if (appContainer != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            DownloadForegroundService.enqueue(context, url, fileName)
        } else {
            stateHolder.addUrl(url)
        }
    }

    LaunchedEffect(initialGrabUrl) {
        val url = initialGrabUrl?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        onConsumeGrabUrl()
        startUrlDownload(url)
    }

    fun togglePauseAll() {
        if (appContainer == null) {
            stateHolder.togglePauseAll()
        } else {
            val snapshot = appContainer.controller.state.value
            if (snapshot.activeCount > 0 || snapshot.queuedCount > 0) {
                DownloadForegroundService.pauseAll(context)
            } else if (snapshot.pausedCount > 0) {
                DownloadForegroundService.resumeAll(context)
            }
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
                EngineStatus.PAUSED, EngineStatus.FAILED ->
                    DownloadForegroundService.resume(context, id)
                else -> Unit
            }
        }
    }

    fun toggleSpeedLimit() {
        if (appContainer == null) {
            stateHolder.toggleSpeedLimit()
        } else {
            val next = !appContainer.speedLimitEnabled.value
            appContainer.speedLimitEnabled.value = next
            appContainer.controller.setSpeedLimitBytesPerSec(if (next) 5L * 1024L * 1024L else 0L)
        }
    }

    val hazeState = rememberLunaHazeState()
    val navOverlayBottom = 68.dp + 14.dp + 8.dp +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    CompositionLocalProvider(
        LocalHazeState provides hazeState,
        LocalOverlayInsets provides PaddingValues(bottom = navOverlayBottom),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(colors.panel)) {
            // LiveQueueScreen marks its scrolling content so its control bar can sample it.
            val screenBackdrop = if (selectedTab == LunaTab.LIVE) Modifier else Modifier.haze(hazeState)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(screenBackdrop)
                    .statusBarsPadding(),
            ) {
                when (selectedTab) {
                    LunaTab.HOME -> HomeScreen(
                        uiState = uiState,
                        onOpenAddUrl = { showAddUrlDialog = true },
                        onOpenSniffer = {
                            if (FlavorCapabilities.supportsSocialCapture) {
                                showSnifferDialog = true
                            } else {
                                showAddUrlDialog = true
                            }
                        },
                        onOpenSettings = { selectedTab = LunaTab.SETTINGS },
                        onOpenLiveQueue = { selectedTab = LunaTab.LIVE },
                        onOpenFiles = { selectedTab = LunaTab.FILES },
                        onTogglePauseAll = ::togglePauseAll,
                        onTogglePrimaryPause = ::toggleItemPause,
                    )

                    LunaTab.LIVE -> LiveQueueScreen(
                        uiState = uiState,
                        onSelectFilter = { filter ->
                            if (appContainer == null) stateHolder.setFilter(filter) else liveFilter = filter
                        },
                        onToggleItemPause = ::toggleItemPause,
                        onToggleSpeedLimit = ::toggleSpeedLimit,
                        onTogglePauseAll = ::togglePauseAll,
                        onOpenAddUrl = { showAddUrlDialog = true },
                        onOpenCompletedItem = ::openDownloadedItem,
                    )

                    LunaTab.FILES -> FilesScreen(
                        uiState = uiState,
                        onOpenItem = ::openDownloadedItem,
                        onOpenAddUrl = { showAddUrlDialog = true },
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
                        onPickPhoto = { photoPicker.launch("image/*") },
                        onRestart = {
                            context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
                                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                context.startActivity(launch)
                            }
                            (context as? Activity)?.finishAffinity()
                        },
                        instagramSignedIn = instagramSignedIn,
                        onSignInInstagram = { showInstagramLogin = true },
                        onSignOutInstagram = {
                            appContainer?.signOutInstagram()
                            showInfo("Signed out of Instagram")
                        },
                        engineSupported = appContainer?.advancedEngine?.isSupported == true,
                        engineEnabled = engineEnabled,
                        engineVersion = engineVersion,
                        engineUpdateStatus = engineUpdateStatus,
                        engineUpdating = engineUpdating,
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
                        onToggleWifiOnly = {
                            if (appContainer == null) stateHolder.toggleWifiOnly()
                            else appContainer.wifiOnly.value = !appContainer.wifiOnly.value
                        },
                        onToggleDynamicIsland = {
                            when {
                                appContainer == null -> stateHolder.toggleDynamicIsland()
                                appContainer.dynamicIslandOverlay.value -> appContainer.dynamicIslandOverlay.value = false
                                IslandOverlayProvider.isAvailable(context) -> appContainer.dynamicIslandOverlay.value = true
                                else -> {
                                    // The system screen grants "Display over other apps"; ON_RESUME finishes the switch.
                                    pendingIsland = true
                                    context.startActivity(
                                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            }
                        },
                        onToggleBackgroundClipboard = {
                            if (appContainer == null) stateHolder.toggleBackgroundClipboard()
                            else appContainer.backgroundClipboardMonitor.value = !appContainer.backgroundClipboardMonitor.value
                        },
                    )
                }
            }
            // Soft fade under the nav so list rows do not show raw in the gap below the glass pill.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(navOverlayBottom + 24.dp)
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, colors.panel.copy(alpha = 0.9f))),
                    ),
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = navOverlayBottom),
            )
            LunaBottomNav(
                selectedTab = selectedTab,
                activeCount = uiState.activeCount,
                onSelectTab = { selectedTab = it },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    if (showInstagramLogin) {
        InstagramLoginDialog(
            onSignedIn = {
                val stored = appContainer?.onInstagramLoginFinished() == true
                showInstagramLogin = false
                showInfo(if (stored) "Signed in to Instagram" else "Couldn't save the Instagram session")
            },
            onDismiss = { showInstagramLogin = false },
        )
    }

    photoUri?.let { uri ->
        PhotoIconDialog(
            uri = uri,
            onDismiss = { photoUri = null },
            onDone = { shortcutRequested ->
                customLogo = CustomLogo.load(context)?.asImageBitmap()
                photoUri = null
                showInfo(if (shortcutRequested) "Logo saved. Confirm the shortcut." else "Logo saved")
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

    if (showSnifferDialog) {
        WebViewSnifferDialog(
            photoFormat = uiState.photoFormat,
            onSelectPhotoFormat = { format ->
                if (appContainer == null) stateHolder.setPhotoFormat(format)
                else appContainer.setPhotoFormat(format)
            },
            onExtractPublicUrl = { publicUrl ->
                showSnifferDialog = false
                startUrlDownload(publicUrl)
            },
            onInspectPostUrl = appContainer?.let { container ->
                { url -> container.socialExtractor.extract(url) }
            },
            onDismiss = { showSnifferDialog = false },
            onDownloadDetected = { mediaUrl, fileName ->
                enqueueFromSniffer(mediaUrl, fileName)
            },
            onOpenQueue = {
                showSnifferDialog = false
                selectedTab = LunaTab.LIVE
            },
        )
    }

    if (pendingPickerMedia.isNotEmpty()) {
        PostMediaPickerDialog(
            items = pendingPickerMedia,
            onDismiss = { pendingPickerMedia = emptyList() },
            onConfirm = { chosen ->
                chosen.forEach { media ->
                    DownloadForegroundService.enqueue(context, media.url, media.fileName)
                }
                pendingPickerMedia = emptyList()
                selectedTab = LunaTab.LIVE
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
        externalProgress != null -> MediaCategory.VIDEO
        lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".webm") || lower.endsWith(".mov") ->
            MediaCategory.VIDEO
        lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") ->
            MediaCategory.PHOTO
        lower.endsWith(".zip") || lower.endsWith(".7z") || lower.endsWith(".rar") || lower.endsWith(".tar.gz") ->
            MediaCategory.ARCHIVE
        else -> MediaCategory.FILE
    }
    val uiStatus = when (status) {
        EngineStatus.QUEUED, EngineStatus.PROBING, EngineStatus.DOWNLOADING -> DownloadStatus.DOWNLOADING
        EngineStatus.PAUSED -> DownloadStatus.PAUSED
        EngineStatus.COMPLETED -> DownloadStatus.COMPLETED
        EngineStatus.LINK_EXPIRED, EngineStatus.FAILED -> DownloadStatus.FAILED
    }
    val isExternal = externalProgress != null
    val progress = externalProgress
        ?: if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val eta = when {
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
        publishedFolder ?: folders.resolve(name, url)
    } else {
        folders.resolve(name, url)
    }
    return DownloadItem(
        id = id,
        name = name,
        sourceLabel = runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("Direct"),
        category = category,
        status = uiStatus,
        downloadedBytes = downloadedBytes,
        totalBytes = if (isExternal) totalBytes else totalBytes.coerceAtLeast(0L),
        speedBytesPerSec = if (isExternal) 0L else speedBytesPerSec,
        etaLabel = eta,
        segments = segmentCount.coerceAtLeast(1),
        progress = progress,
        savedFolder = folder,
        localFilePath = finalFilePath.takeIf { it.isNotBlank() },
        isExternal = isExternal,
        contentUri = contentUri,
    )
}
