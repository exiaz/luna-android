package com.luna.android.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luna.android.AppContainer
import com.luna.android.engine.EngineStatus
import com.luna.android.flavor.FlavorCapabilities
import com.luna.android.service.DownloadForegroundService
import com.luna.android.service.TrackedDownload
import com.luna.android.ui.components.AddUrlDialog
import com.luna.android.ui.components.LunaBottomNav
import com.luna.android.ui.components.WebViewSnifferDialog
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
import java.net.URI
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun LunaApp(
    appContainer: AppContainer? = null,
    stateHolder: LunaStateHolder = remember { LunaStateHolder() },
) {
    val colors = LunaTheme.colors
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasNotificationPermission by remember { mutableStateOf(checkNotificationPermission(context)) }
    var askedNotificationOnce by remember { mutableStateOf(false) }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasNotificationPermission = granted || checkNotificationPermission(context)
    }
    var liveFilter by remember { mutableStateOf(QueueFilter.ALL) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationPermission = checkNotificationPermission(context)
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
        stateHolder.uiState.copy(
            items = snapshot.items.map { it.toUiItem() },
            selectedFilter = liveFilter,
            speedLimitEnabled = speedLimitEnabled,
            wifiOnly = wifiOnly,
            dynamicIslandOverlay = dynamicIslandOverlay,
            backgroundClipboardMonitor = backgroundClipboardMonitor,
            photoFormat = photoFormat,
        )
    }

    var selectedTab by remember { mutableStateOf(LunaTab.HOME) }
    var showAddUrlDialog by remember { mutableStateOf(false) }
    var showSnifferDialog by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun showInfo(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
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
            DownloadForegroundService.enqueue(context, url)
            selectedTab = LunaTab.LIVE
        } else if (stateHolder.addUrl(url)) {
            selectedTab = LunaTab.LIVE
            showInfo("Ditambahkan ke antrean (M0 UI preview)")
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

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colors.panel,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            LunaBottomNav(
                selectedTab = selectedTab,
                activeCount = uiState.activeCount,
                onSelectTab = { selectedTab = it },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(innerPadding),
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
                    onOpenCompletedItem = { item ->
                        showInfo("${item.name} tersimpan di ${item.savedFolder}")
                    },
                )

                LunaTab.FILES -> FilesScreen(
                    uiState = uiState,
                    onOpenItem = { item ->
                        showInfo("${item.name} · ${item.savedFolder}")
                    },
                )

                LunaTab.SETTINGS -> SettingsScreen(
                    uiState = uiState,
                    hasNotificationPermission = hasNotificationPermission,
                    onRequestNotificationPermission = ::requestNotificationPermission,
                    onSelectPhotoFormat = { format ->
                        if (appContainer == null) stateHolder.setPhotoFormat(format)
                        else appContainer.setPhotoFormat(format)
                    },
                    onToggleWifiOnly = {
                        if (appContainer == null) stateHolder.toggleWifiOnly()
                        else appContainer.wifiOnly.value = !appContainer.wifiOnly.value
                    },
                    onToggleDynamicIsland = {
                        if (appContainer == null) stateHolder.toggleDynamicIsland()
                        else appContainer.dynamicIslandOverlay.value = !appContainer.dynamicIslandOverlay.value
                    },
                    onToggleBackgroundClipboard = {
                        if (appContainer == null) stateHolder.toggleBackgroundClipboard()
                        else appContainer.backgroundClipboardMonitor.value = !appContainer.backgroundClipboardMonitor.value
                    },
                )
            }
        }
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
}

private fun checkNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
}

private fun TrackedDownload.toUiItem(): DownloadItem {
    val name = fileName.ifBlank {
        runCatching { URI(url).path.trimEnd('/').substringAfterLast('/') }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "Download"
    }
    val lower = name.lowercase(Locale.ROOT)
    val category = when {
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
    val progress = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val eta = when {
        uiStatus == DownloadStatus.PAUSED -> "Paused"
        uiStatus == DownloadStatus.COMPLETED -> "Done"
        uiStatus == DownloadStatus.FAILED -> errorMessage ?: "Failed"
        speedBytesPerSec > 0L && totalBytes > downloadedBytes -> {
            val secs = (totalBytes - downloadedBytes) / speedBytesPerSec
            String.format(Locale.US, "%02d:%02d", secs / 60, secs % 60)
        }
        else -> "--:--"
    }
    val folder = when (category) {
        MediaCategory.VIDEO -> "Movies/Luna"
        MediaCategory.PHOTO -> "Pictures/Luna"
        else -> "Downloads/Luna"
    }
    return DownloadItem(
        id = id,
        name = name,
        sourceLabel = runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("Direct"),
        category = category,
        status = uiStatus,
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes.coerceAtLeast(0L),
        speedBytesPerSec = speedBytesPerSec,
        etaLabel = eta,
        segments = segmentCount.coerceAtLeast(1),
        progress = progress,
        savedFolder = folder,
    )
}
