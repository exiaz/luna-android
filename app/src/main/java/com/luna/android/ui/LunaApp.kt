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
import androidx.compose.material3.SnackbarDuration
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
import com.luna.android.extractor.ExtractResult
import com.luna.android.extractor.ExtractedMedia
import com.luna.android.engine.DownloadSource
import com.luna.android.extractor.SocialPlatform
import com.luna.android.R
import com.luna.android.ui.components.MediaPreviewDialog
import com.luna.android.ui.components.canPreview
import androidx.compose.ui.res.stringResource
import com.luna.android.extractor.UrlExtractor
import com.luna.android.extractor.findDuplicate
import com.luna.android.extractor.messageRes
import com.luna.android.storage.FolderSettings
import android.net.Uri
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import com.luna.android.advanced.AdvancedQuality
import com.luna.android.advanced.shouldUseAdvanced
import com.luna.android.appearance.AppIcon
import com.luna.android.appearance.AppIconSwitcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.luna.android.appearance.CustomLogo
import com.luna.android.storage.SocialPlatform as SocialLogin
import com.luna.android.ui.components.SocialLoginDialog
import com.luna.android.ui.components.PhotoIconDialog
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
import com.luna.android.storage.MediaKind
import com.luna.android.ui.components.MornyeVerificationDialog
import com.luna.android.ui.screens.DownloadsScreen
import com.luna.android.ui.screens.FilesScreen
import com.luna.android.ui.screens.MusicScreen
import com.luna.android.ui.screens.MusicSearchState
import com.luna.android.ui.screens.SettingsScreen
import com.luna.android.ui.theme.LunaTheme
import java.net.URI
import java.util.Locale
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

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
    val musicSearchState = remember { MusicSearchState() }
    var clipboardPromptUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var lastPromptedClipboardUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var stickerStudioActive by rememberSaveable { mutableStateOf(false) }
    var selectionModeActive by rememberSaveable { mutableStateOf(false) }
    var pendingStickerImport by rememberSaveable { mutableStateOf(false) }
    var stickerImportBaselineIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingStickerImportedItem by remember { mutableStateOf<DownloadItem?>(null) }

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
                handler.removeCallbacksAndMessages(null)
                handler.postDelayed({
                    if (!checkClipboard()) {
                        handler.postDelayed({ checkClipboard() }, 400L)
                    }
                }, 250L)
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

    val uiState = if (appContainer == null) {
        stateHolder.uiState
    } else {
        val snapshot by appContainer.controller.state.collectAsStateWithLifecycle()
        val speedLimitEnabled by appContainer.speedLimitEnabled.collectAsStateWithLifecycle()
        val speedLimitMbps by appContainer.speedLimitMbps.collectAsStateWithLifecycle()
        val maxParallelDownloads by appContainer.maxParallelDownloads.collectAsStateWithLifecycle()
        val segmentsPerFile by appContainer.segmentsPerFile.collectAsStateWithLifecycle()
        val wifiOnly by appContainer.wifiOnly.collectAsStateWithLifecycle()
        val backgroundClipboardMonitor by appContainer.backgroundClipboardMonitor.collectAsStateWithLifecycle()
        val photoFormat by appContainer.photoFormat.collectAsStateWithLifecycle()
        val folders by appContainer.folderSettings.collectAsStateWithLifecycle()
        stateHolder.uiState.copy(
            items = remember(snapshot.items, folders) { snapshot.items.asReversed().map { it.toUiItem(folders) } },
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

    val batteryHintDismissed = appContainer == null ||
        appContainer.batteryHintDismissed.collectAsStateWithLifecycle().value

    val folderSettings = if (appContainer == null) FolderSettings() else {
        val current by appContainer.folderSettings.collectAsStateWithLifecycle()
        current
    }

    var selectedTab by rememberSaveable { mutableStateOf(LunaTab.DOWNLOADS) }
    var previewStartId by rememberSaveable { mutableStateOf<String?>(null) }
    var previewIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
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
    var pickerKnownIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var pendingDuplicates by remember { mutableStateOf<List<DuplicateRequest>>(emptyList()) }
    var openMornyeExtensions by rememberSaveable { mutableStateOf(false) }
    var pendingMusicQuery by rememberSaveable { mutableStateOf<String?>(null) }
    var extensionsRefreshKey by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var queuedMusicKeys by remember { mutableStateOf(emptySet<String>()) }
    var mornyeLinkStatus by remember { mutableStateOf(MornyeLinkStatus()) }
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
                snackbarHostState.showSnackbar(context.getString(R.string.ext_installed, ext.label))
            }.onFailure { err ->
                snackbarHostState.showSnackbar(err.message ?: context.getString(R.string.ext_install_failed))
            }
        }
    }

    // Stays visible for the whole extraction, which can take 20 s; a short snackbar looked like a hang.
    suspend fun <T> withFetchingNote(block: suspend () -> T): T = coroutineScope {
        snackbarHostState.currentSnackbarData?.dismiss()
        val note = launch { snackbarHostState.showSnackbar(context.getString(R.string.sniffer_getting_hd), duration = SnackbarDuration.Indefinite) }
        try {
            block()
        } finally {
            note.cancel()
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
                showInfo(context.getString(R.string.info_saved_to, item.name, item.savedFolder))
                return
            }
            File(path).also {
                if (!it.exists()) {
                    showInfo(context.getString(R.string.info_not_found, item.name))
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
                    contentUri != null && failure is FileNotFoundException -> context.getString(R.string.info_not_found, item.name)
                    contentUri != null && failure is SecurityException -> context.getString(R.string.info_saved_to, item.name, item.savedFolder)
                    else -> context.getString(R.string.info_no_app, item.name)
                },
            )
        }
    }

    fun previewItem(item: DownloadItem, shown: List<DownloadItem>) {
        val readable = item.canPreview && if (item.contentUri != null) {
            runCatching { context.contentResolver.openFileDescriptor(Uri.parse(item.contentUri), "r")?.use { true } }
                .getOrNull() == true
        } else {
            File(item.localFilePath.orEmpty()).exists()
        }
        // Missing files and other file types keep the old path, which also explains what went wrong.
        if (!readable) {
            openDownloadedItem(item)
            return
        }
        previewIds = ArrayList(shown.filter { it.canPreview }.map { it.id })
        previewStartId = item.id
    }

    fun shareDownloadedItem(item: DownloadItem) {
        val contentUri = item.contentUri
        val file = if (contentUri == null) item.localFilePath?.let(::File)?.takeIf { it.exists() } else null
        if (contentUri == null && file == null) {
            showInfo(context.getString(R.string.info_not_on_disk, item.name))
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
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_one, item.name)))
        }.onFailure {
            showInfo(context.getString(R.string.share_failed_one, item.name))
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
            showInfo(context.getString(R.string.share_none))
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_many, uris.size)))
        }.onFailure { showInfo(context.getString(R.string.share_failed_many)) }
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
                if (count == 1) context.getString(R.string.deleted_one) else context.getString(R.string.deleted_many, count)
            } else {
                if (count == 1) context.getString(R.string.removed_one) else context.getString(R.string.removed_many, count)
            },
        )
    }

    fun clearLibraryHistory(deleteFromStorage: Boolean) {
        val completed = uiState.completedItems
        if (completed.isEmpty()) return
        deleteLibraryItems(completed, deleteFromStorage)
    }

    LaunchedEffect(selectedTab) {
        selectionModeActive = false
    }

    LaunchedEffect(uiState.completedItems, pendingStickerImport) {
        if (!pendingStickerImport) return@LaunchedEffect
        val newlyCompleted = uiState.completedItems.firstOrNull { item ->
            item.id !in stickerImportBaselineIds &&
                (item.category == MediaCategory.VIDEO || item.category == MediaCategory.PHOTO || item.category == MediaCategory.AUDIO)
        }
        if (newlyCompleted != null) {
            pendingStickerImportedItem = newlyCompleted
            pendingStickerImport = false
        }
    }

    /** Queues the download, or asks first when Luna already has it. Returns true when it was queued. */
    fun enqueueOrAsk(
        url: String,
        fileName: String? = null,
        source: DownloadSource? = null,
        allowDuplicate: Boolean = false,
    ): Boolean {
        val existing = if (allowDuplicate) null else appContainer?.controller?.state?.value?.items?.findDuplicate(url)
        if (existing != null) {
            pendingDuplicates = pendingDuplicates + DuplicateRequest(url, fileName, source, existing.fileName)
            return false
        }
        DownloadForegroundService.enqueue(context, url, fileName, source)
        return true
    }

    fun findKnownMedia(media: List<ExtractedMedia>, postUrl: String): Set<Int> {
        val known = appContainer?.controller?.state?.value?.items.orEmpty()
        return media.indices.filter { index ->
            known.findDuplicate(media[index].url, postUrl.takeIf { media.size == 1 }) != null
        }.toSet()
    }

    fun showMediaPicker(media: List<ExtractedMedia>, postUrl: String, allowDuplicate: Boolean) {
        pickerKnownIndices = if (allowDuplicate) emptySet() else findKnownMedia(media, postUrl)
        pendingPickerMedia = media
    }

    fun startUrlDownload(rawInput: String, forSticker: Boolean = false, redownload: Boolean = false) {
        // A sticker import waits for a new file, and a re-download is an explicit choice.
        val allowDuplicate = forSticker || redownload
        val url = UrlExtractor.extractFirstHttpUrl(rawInput) ?: rawInput.trim()
        if (url.isBlank()) return
        if (forSticker) {
            stickerImportBaselineIds = uiState.completedItems.map { it.id }.toSet()
            pendingStickerImport = true
        }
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
            if (shouldTrySocialPickerFirst(url)) {
                scope.launch {
                    val result = withFetchingNote {
                        runCatching { appContainer.socialExtractor.extractResult(url) }.getOrElse {
                            if (it is CancellationException) throw it
                            ExtractResult(emptyList())
                        }
                    }
                    val extracted = result.media
                    when {
                        extracted.size == 1 && forSticker -> {
                            val media = extracted.first()
                            DownloadForegroundService.enqueue(context, media.url, media.fileName, media.source)
                        }
                        extracted.isNotEmpty() -> {
                            showMediaPicker(extracted, url, allowDuplicate)
                        }
                        useAdvanced -> {
                            if (enqueueOrAsk(url, allowDuplicate = allowDuplicate)) showInfo(context.getString(R.string.info_ytdlp))
                            if (!forSticker) selectedTab = LunaTab.DOWNLOADS
                        }
                        else -> {
                            if (forSticker) pendingStickerImport = false
                            showInfo(context.getString(result.failure.messageRes()))
                        }
                    }
                }
            } else if (useAdvanced) {
                enqueueOrAsk(url, allowDuplicate = allowDuplicate)
                if (!forSticker) selectedTab = LunaTab.DOWNLOADS
            } else if (UrlExtractor.classifyPlatform(url) != SocialPlatform.DIRECT) {
                scope.launch {
                    val result = withFetchingNote {
                        runCatching { appContainer.socialExtractor.extractResult(url) }.getOrElse {
                            if (it is CancellationException) throw it
                            ExtractResult(emptyList())
                        }
                    }
                    val extracted = result.media
                    when {
                        extracted.size == 1 && forSticker -> {
                            val media = extracted.first()
                            DownloadForegroundService.enqueue(context, media.url, media.fileName, media.source)
                        }
                        extracted.isNotEmpty() -> {
                            showMediaPicker(extracted, url, allowDuplicate)
                        }
                        else -> {
                            if (forSticker) pendingStickerImport = false
                            showInfo(context.getString(result.failure.messageRes()))
                        }
                    }
                }
            } else {
                enqueueOrAsk(url, allowDuplicate = allowDuplicate)
                if (!forSticker) selectedTab = LunaTab.DOWNLOADS
            }
        } else if (stateHolder.addUrl(url)) {
            if (!forSticker) selectedTab = LunaTab.DOWNLOADS
            showInfo(context.getString(R.string.info_added))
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
            enqueueOrAsk(url, fileName, source)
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
                                findKnownMedia = ::findKnownMedia,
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
                                        showBatteryHint = appContainer != null && !batteryHintDismissed,
                                        onDismissBatteryHint = { appContainer?.dismissBatteryHint() },
                                        onOpenCompletedItem = { previewItem(it, listOf(it)) },
                                        onSelectionModeChanged = { active -> selectionModeActive = active },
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
                                                    if (tracks.size == 1) context.getString(R.string.queued_one, tracks.first().name)
                                                    else context.getString(R.string.queued_many, tracks.size),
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
                                            searchState = musicSearchState,
                                        )
                                    }

                                    LunaTab.LIBRARY -> FilesScreen(
                                        uiState = uiState,
                                        onOpenItem = ::previewItem,
                                        onShareItem = ::shareDownloadedItem,
                                        onShareItems = ::shareMultipleItems,
                                        onRemoveItem = ::removeDownloadItem,
                                        onDeleteItems = ::deleteLibraryItems,
                                        onClearHistory = ::clearLibraryHistory,
                                        onOpenAddUrl = { showAddUrlDialog = true },
                                        onRedownloadItem = { item -> item.sourceUrl?.let { startUrlDownload(it, redownload = true) } },
                                        onImportUrlForSticker = { url ->
                                            clipboardPromptUrl = null
                                            lastPromptedClipboardUrl = url
                                            startUrlDownload(url, forSticker = true)
                                        },
                                        isImportingStickerLink = pendingStickerImport,
                                        importedStickerItem = pendingStickerImportedItem,
                                        onConsumeImportedStickerItem = { pendingStickerImportedItem = null },
                                        onStickerStudioActiveChanged = { active -> stickerStudioActive = active },
                                        onSelectionModeChanged = { active -> selectionModeActive = active },
                                    )

                                    LunaTab.SETTINGS -> SettingsScreen(
                                        uiState = uiState,
                                        updateClient = appContainer?.okHttpClient,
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
                                                showInfo(context.getString(R.string.icon_change_failed))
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
                                                showInfo(context.getString(R.string.restart_failed))
                                            }
                                        },
                                        signedInPlatforms = signedInPlatforms,
                                        onSignIn = { loginPlatformId = it.id },
                                        onSignOut = {
                                            appContainer?.signOut(it)
                                            showInfo(context.getString(R.string.signed_out_of, it.label))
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
                                                    engineUpdateStatus = engine.updateEngine().fold({ it }, { context.getString(R.string.update_failed) })
                                                    engineVersion = engine.versionLabel()
                                                    engineUpdating = false
                                                }
                                            }
                                        },
                                        mornyeSupported = appContainer?.mornyeEngine?.isSupported == true,
                                        mornyeState = mornyeState,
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
                                                        .onFailure { showInfo(it.message ?: context.getString(R.string.link_stop_failed)) }
                                                } else {
                                                    engine.startLink(Build.MODEL ?: "Luna Android")
                                                        .onSuccess { status ->
                                                            mornyeLinkStatus = status
                                                            mornyeLinkDevices = engine.getLinkDevices().getOrDefault(emptyList())
                                                        }
                                                        .onFailure { showInfo(it.message ?: context.getString(R.string.link_start_failed)) }
                                                }
                                            }
                                        },
                                        onBeginMornyePairing = {
                                            val engine = appContainer?.mornyeEngine ?: return@SettingsScreen
                                            scope.launch {
                                                engine.beginPairing()
                                                    .onSuccess { mornyePairingInfo = it }
                                                    .onFailure { showInfo(it.message ?: context.getString(R.string.pairing_failed)) }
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

                        val hideClipboardBanner = selectionModeActive ||
                            (selectedTab == LunaTab.LIBRARY && stickerStudioActive)
                        clipboardPromptUrl?.takeIf { !hideClipboardBanner }?.let { clipUrl ->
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
                                            text = if (isMusicLink) stringResource(R.string.music_link_copied) else stringResource(R.string.link_copied),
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
                                        Text(if (isMusicLink) stringResource(R.string.open_in_music) else stringResource(R.string.action_select_media), maxLines = 1)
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
                                            contentDescription = stringResource(R.string.action_close),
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

    previewStartId?.let { startId ->
        val previewItems = remember(uiState.items, previewIds) {
            val byId = uiState.items.associateBy { it.id }
            previewIds.mapNotNull { byId[it] }
        }
        if (previewItems.isNotEmpty()) {
            MediaPreviewDialog(
                items = previewItems,
                startId = startId,
                onOpenExternally = {
                    // Close first: a failure message shows in the snackbar behind this dialog.
                    previewStartId = null
                    openDownloadedItem(it)
                },
                onShare = ::shareDownloadedItem,
                onDismiss = { previewStartId = null },
            )
        }
    }

    SocialLogin.entries.firstOrNull { it.id == loginPlatformId }?.let { platform ->
        SocialLoginDialog(
            platform = platform,
            onSignedIn = { cookies ->
                val stored = appContainer?.onSocialLoginFinished(platform, cookies) == true
                loginPlatformId = null
                showInfo(if (stored) context.getString(R.string.signed_in_to, platform.label) else context.getString(R.string.session_save_failed, platform.label))
            },
            onDismiss = { loginPlatformId = null },
        )
    }

    if (showHideOriginal) {
        AlertDialog(
            onDismissRequest = { showHideOriginal = false },
            containerColor = colors.card,
            title = { Text(stringResource(R.string.hide_icon_title), color = colors.text) },
            text = {
                Text(
                    stringResource(R.string.hide_icon_body),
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
                            !pinned -> context.getString(R.string.hide_icon_pin_first)
                            AppIconSwitcher.hideAllLauncherIcons(context) -> context.getString(R.string.hide_icon_done)
                            else -> context.getString(R.string.hide_icon_failed)
                        },
                    )
                }) { Text(stringResource(R.string.hide_icon_confirm), color = colors.accent) }
            },
            dismissButton = { TextButton(onClick = { showHideOriginal = false }) { Text(stringResource(R.string.hide_icon_keep), color = colors.muted) } },
        )
    }

    if (showPhotoOptions) {
        AlertDialog(
            onDismissRequest = { showPhotoOptions = false },
            containerColor = colors.card,
            title = { Text(stringResource(R.string.custom_photo), color = colors.text) },
            confirmButton = {
                TextButton(onClick = {
                    showPhotoOptions = false
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text(stringResource(R.string.custom_photo_change), color = colors.accent) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPhotoOptions = false
                    CustomLogo.clear(context)
                    customLogo = null
                    // Bring the stock launcher icon back in case it was hidden for the photo shortcut.
                    AppIconSwitcher.apply(context, AppIcon.LILAC)
                    currentIcon = AppIcon.LILAC
                    showInfo(context.getString(R.string.custom_photo_removed))
                }) { Text(stringResource(R.string.custom_photo_remove), color = colors.muted) }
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
                        context.getString(R.string.logo_saved_shortcut)
                    } else {
                        context.getString(R.string.logo_saved_app_only)
                    },
                )
            },
            onError = {
                photoUri = null
                showInfo(context.getString(R.string.logo_save_failed))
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
            onAddUrl = { url -> startUrlDownload(url) },
        )
    }

    if (pendingDuplicates.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingDuplicates = emptyList() },
            containerColor = colors.card,
            title = { Text(stringResource(R.string.duplicate_title), color = colors.text) },
            text = {
                Text(
                    pendingDuplicates.singleOrNull()?.existingName?.takeIf { it.isNotBlank() }
                        ?.let { stringResource(R.string.duplicate_body_one, it) }
                        ?: stringResource(R.string.duplicate_body_many, pendingDuplicates.size),
                    color = colors.muted,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingDuplicates.forEach { DownloadForegroundService.enqueue(context, it.url, it.fileName, it.source) }
                    pendingDuplicates = emptyList()
                }) { Text(stringResource(R.string.duplicate_confirm), color = colors.accent) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDuplicates = emptyList() }) {
                    Text(stringResource(R.string.action_cancel), color = colors.muted)
                }
            },
        )
    }

    if (pendingPickerMedia.isNotEmpty()) {
        PostMediaPickerDialog(
            items = pendingPickerMedia,
            knownIndices = pickerKnownIndices,
            onDismiss = {
                pendingPickerMedia = emptyList()
                pendingStickerImport = false
            },
            onConfirm = { chosen ->
                chosen.forEach { media ->
                    DownloadForegroundService.enqueue(context, media.url, media.fileName, media.source)
                }
                pendingPickerMedia = emptyList()
                if (!pendingStickerImport) {
                    selectedTab = LunaTab.DOWNLOADS
                }
            },
        )
    }
}

private data class DuplicateRequest(
    val url: String,
    val fileName: String?,
    val source: DownloadSource?,
    val existingName: String,
)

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

internal fun shouldTrySocialPickerFirst(url: String): Boolean {
    val platform = UrlExtractor.classifyPlatform(url)
    return platform != SocialPlatform.DIRECT && platform != SocialPlatform.YOUTUBE
}
