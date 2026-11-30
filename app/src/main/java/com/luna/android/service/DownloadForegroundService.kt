package com.luna.android.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.luna.android.LunaApplication
import com.luna.android.MainActivity
import com.luna.android.advanced.shouldUseAdvanced
import com.luna.android.engine.EngineStatus
import com.luna.android.extractor.SocialPlatform
import com.luna.android.extractor.UrlExtractor
import com.luna.android.flavor.FlavorCapabilities
import com.luna.android.island.IslandCallbacks
import com.luna.android.island.IslandMode
import com.luna.android.island.IslandOverlay
import com.luna.android.island.IslandOverlayProvider
import com.luna.android.island.islandStateFrom
import com.luna.android.ui.model.formatSpeedMb
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private class IslandInputs(
    val snapshot: QueueSnapshot,
    val enabled: Boolean,
    val completed: TrackedDownload?,
    val failed: TrackedDownload?,
)

class DownloadForegroundService : Service() {
    private val appContainer get() = (application as LunaApplication).container
    private val controller get() = appContainer.controller
    private val notifications get() = requireNotNull(getSystemService(NotificationManager::class.java))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val throttler = NotificationThrottler(1000L)
    private val pendingExtractions = AtomicInteger(0)
    private val notifiedTerminalIds = mutableSetOf<String>()
    private var seededInitialTerminal = false
    private var sawActiveWork = false
    private var latestStartId = 0
    private var islandOverlay: IslandOverlay? = null
    private val completedFlash = MutableStateFlow<TrackedDownload?>(null)
    private var completedFlashTimer: Job? = null
    private val failedFlash = MutableStateFlow<TrackedDownload?>(null)
    private var failedFlashTimer: Job? = null
    private var awaitingIslandWhileIdle = false

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Active downloads", NotificationManager.IMPORTANCE_LOW),
            )
            notifications.createNotificationChannel(
                NotificationChannel(DONE_CHANNEL_ID, "Download alerts", NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        scope.launch {
            // Seed terminal ids only after the store is restored, so old items do not re-notify.
            try {
                controller.restoreFromStore()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
            }
            scope.launch {
                combine(
                    controller.state, appContainer.dynamicIslandOverlay, completedFlash, failedFlash,
                ) { snapshot, enabled, flash, failed -> IslandInputs(snapshot, enabled, flash, failed) }
                    .collect { updateIsland(it.snapshot, it.enabled, it.completed, it.failed) }
            }
            var previousCompletedIds: Set<String>? = null
            var previousFailedIds: Set<String>? = null
            controller.state.collect { snapshot ->
                val completed = snapshot.items.filter { it.status == EngineStatus.COMPLETED }
                val lastCompletedIds = previousCompletedIds
                previousCompletedIds = completed.mapTo(mutableSetOf()) { it.id }
                if (lastCompletedIds != null) {
                    completed.lastOrNull { it.id !in lastCompletedIds }?.let(::flashCompleted)
                }
                val failedItems = snapshot.items.filter { it.status == EngineStatus.FAILED }
                val lastFailedIds = previousFailedIds
                previousFailedIds = failedItems.mapTo(mutableSetOf()) { it.id }
                if (lastFailedIds != null) {
                    failedItems.lastOrNull { it.id !in lastFailedIds }?.let(::flashFailed)
                }

                if (!seededInitialTerminal) {
                    seededInitialTerminal = true
                    snapshot.items
                        .filter { it.status == EngineStatus.COMPLETED || it.status == EngineStatus.FAILED }
                        .forEach { notifiedTerminalIds.add(it.id) }
                } else {
                    snapshot.items
                        .filter {
                            (it.status == EngineStatus.COMPLETED || it.status == EngineStatus.FAILED) &&
                                it.id !in notifiedTerminalIds
                        }
                        .forEach { item ->
                            notifiedTerminalIds.add(item.id)
                            postTerminalNotification(item)
                        }
                }

                if (snapshot.isIdle) {
                    if (sawActiveWork && pendingExtractions.get() == 0) stopWhenIdle()
                    return@collect
                }
                sawActiveWork = true
                val statusKey = "${snapshot.activeCount}/${snapshot.queuedCount}/${snapshot.pausedCount}"
                if (throttler.shouldEmit(snapshot.activeCount, statusKey, false)) {
                    safeNotify(NOTIFICATION_ID, buildNotification())
                }
            }
        }
        scope.launch {
            combine(appContainer.networkMonitor.isUnmeteredWifi, appContainer.wifiOnly, controller.state) { wifi, wifiOnly, snapshot ->
                !wifi && wifiOnly && snapshot.items.any {
                    it.externalProgress == null &&
                        (it.status == EngineStatus.DOWNLOADING || it.status == EngineStatus.PROBING)
                }
            }.distinctUntilChanged().collect { shouldPause ->
                if (shouldPause) {
                    controller.pauseAllForWifi()
                    WifiResumeWorker.schedule(this@DownloadForegroundService)
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        startDownloadForeground()
        val destination = appContainer.downloadDir
        if (intent == null) {
            scope.launch {
                controller.restoreFromStore()
                checkStopIfIdle()
            }
            return START_STICKY
        }
        when (intent.action) {
            ACTION_ENQUEUE -> intent.getStringExtra(EXTRA_URL)?.let { rawUrl ->
                val explicitFileName = intent.getStringExtra(EXTRA_FILE_NAME)?.takeIf { it.isNotBlank() }
                if (appContainer.advancedEngineEnabled.value && appContainer.advancedEngine.isSupported &&
                    shouldUseAdvanced(rawUrl)
                ) {
                    enqueueAdvanced(rawUrl, explicitFileName, destination)
                } else {
                    enqueueStandard(rawUrl, explicitFileName, destination)
                }
            }
            // yt-dlp tasks cannot pause, so the queue's action button cancels them instead.
            ACTION_PAUSE -> intent.getStringExtra(EXTRA_ID)?.let {
                if (controller.isExternal(it)) cancelDownload(it) else controller.pause(it)
            }
            ACTION_RESUME -> intent.getStringExtra(EXTRA_ID)?.let { controller.resume(it, destination) }
            ACTION_CANCEL -> intent.getStringExtra(EXTRA_ID)?.let(::cancelDownload)
            ACTION_PAUSE_ALL -> controller.pauseAll()
            ACTION_RESUME_ALL -> controller.resumeAll(destination)
            ACTION_CANCEL_ALL -> controller.state.value.items.forEach { cancelDownload(it.id) }
            ACTION_RESUME_WIFI_PAUSED -> controller.resumeWifiPaused(destination)
        }
        checkStopIfIdle()
        val hasWork = !controller.state.value.isIdle || pendingExtractions.get() > 0
        return if (hasWork) START_STICKY else START_NOT_STICKY
    }

    private fun enqueueAdvanced(rawUrl: String, explicitFileName: String?, destination: File) {
        sawActiveWork = true
        pendingExtractions.incrementAndGet()
        val host = rawUrl.toHttpUrlOrNull()?.host?.removePrefix("www.")
        val id = controller.startExternal(rawUrl, host?.let { "$it video" } ?: "Video")
        scope.launch(Dispatchers.IO) {
            try {
                if (!controller.isExternal(id)) return@launch
                val result = try {
                    appContainer.advancedEngine.download(rawUrl, id, destination) { percent, eta ->
                        controller.updateExternal(id, percent, eta)
                    }.getOrThrow()
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    null
                }
                if (result != null && result.file.isFile) {
                    if (!controller.isExternal(id)) return@launch
                    val finalized = appContainer.finalizeAndPublish(result.file, rawUrl)
                    controller.completeExternal(id, finalized.file, finalized.folder, finalized.contentUri)
                } else {
                    withContext(Dispatchers.Main.immediate) {
                        if (!controller.isExternal(id)) return@withContext
                        controller.removeExternal(id)
                        enqueueStandard(rawUrl, explicitFileName, destination)
                    }
                }
            } catch (cancelled: CancellationException) {
                controller.removeExternal(id)
                throw cancelled
            } finally {
                pendingExtractions.decrementAndGet()
                scope.launch(Dispatchers.Main.immediate) { checkStopIfIdle() }
            }
        }
    }

    private fun enqueueStandard(rawUrl: String, explicitFileName: String?, destination: File) {
        if (FlavorCapabilities.supportsSocialCapture &&
            UrlExtractor.classifyPlatform(rawUrl) != SocialPlatform.DIRECT
        ) {
            sawActiveWork = true
            pendingExtractions.incrementAndGet()
            safeNotify(NOTIFICATION_ID, buildNotification())
            scope.launch(Dispatchers.IO) {
                try {
                    val extracted = try {
                        appContainer.socialExtractor.extract(rawUrl)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        emptyList()
                    }
                    if (extracted.isEmpty()) {
                        val isGrabbable = UrlExtractor.isGrabbableSocialUrl(rawUrl)
                        postAlertNotification(
                            id = rawUrl.hashCode(),
                            title = if (isGrabbable) "Couldn't get public media" else "Open the post first",
                            message = if (isGrabbable) {
                                "Make sure the link or account is public, or use the media detector in WebView."
                            } else {
                                "Home page links have no media. Open a post, Reel, or profile and try again."
                            },
                        )
                    } else {
                        extracted.forEach { media ->
                            controller.enqueue(media.url, destination, media.fileName)
                        }
                    }
                } finally {
                    pendingExtractions.decrementAndGet()
                    scope.launch(Dispatchers.Main.immediate) {
                        checkStopIfIdle()
                    }
                }
            }
        } else {
            controller.enqueue(rawUrl, destination, explicitFileName)
        }
    }

    private fun cancelDownload(id: String) {
        val external = controller.isExternal(id)
        controller.cancel(id)
        if (external) appContainer.advancedEngine.cancel(id)
    }

    override fun onDestroy() {
        scope.cancel()
        islandOverlay?.hide()
        islandOverlay?.release()
        super.onDestroy()
    }

    private fun startDownloadForeground() {
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    private fun flashCompleted(item: TrackedDownload) {
        completedFlash.value = item
        completedFlashTimer?.cancel()
        completedFlashTimer = scope.launch {
            delay(4_000L)
            completedFlash.value = null
        }
    }

    private fun flashFailed(item: TrackedDownload) {
        failedFlash.value = item
        failedFlashTimer?.cancel()
        failedFlashTimer = scope.launch {
            delay(6_000L)
            failedFlash.value = null
        }
    }

    private fun updateIsland(
        snapshot: QueueSnapshot,
        enabled: Boolean,
        flash: TrackedDownload?,
        failed: TrackedDownload?,
    ) {
        val state = if (enabled && IslandOverlayProvider.isAvailable(this)) {
            islandStateFrom(snapshot, flash, failed)
        } else {
            null
        }
        val visible = state != null && state.mode != IslandMode.HIDDEN
        if (visible && islandOverlay == null) {
            islandOverlay = IslandOverlayProvider.create(
                this,
                IslandCallbacks(
                    onTogglePause = {
                        if (controller.state.value.activeCount > 0) {
                            controller.pauseAll()
                        } else {
                            if (awaitingIslandWhileIdle && controller.state.value.pausedCount > 0) {
                                startDownloadForeground()
                            }
                            controller.resumeAll(appContainer.downloadDir)
                        }
                    },
                    onCancel = {
                        controller.state.value.items.forEach { item ->
                            when (item.status) {
                                EngineStatus.PROBING, EngineStatus.DOWNLOADING,
                                EngineStatus.QUEUED, EngineStatus.PAUSED -> cancelDownload(item.id)
                                else -> Unit
                            }
                        }
                    },
                    onOpen = {
                        packageManager.getLaunchIntentForPackage(packageName)
                            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            ?.let { startActivity(it) }
                    },
                    onRetry = {
                        failedFlash.value?.let { item ->
                            if (awaitingIslandWhileIdle) startDownloadForeground()
                            controller.resume(item.id, appContainer.downloadDir)
                            failedFlash.value = null
                        }
                    },
                ),
            )
        }
        if (state != null) islandOverlay?.update(state) else islandOverlay?.hide()

        if (awaitingIslandWhileIdle) {
            if (!snapshot.isIdle) awaitingIslandWhileIdle = false
            else if (!visible) checkStopIfIdle()
        }
    }

    private fun checkStopIfIdle() {
        val snapshot = controller.state.value
        if (pendingExtractions.get() == 0 && snapshot.isIdle && snapshot.activeCount == 0 && snapshot.queuedCount == 0) {
            stopWhenIdle()
        }
    }

    private fun stopWhenIdle() {
        sawActiveWork = false
        throttler.reset()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // Keep the overlay available after the download notification is removed.
        awaitingIslandWhileIdle = (
            completedFlash.value != null || failedFlash.value != null || controller.state.value.pausedCount > 0
            ) &&
            appContainer.dynamicIslandOverlay.value && IslandOverlayProvider.isAvailable(this)
        if (!awaitingIslandWhileIdle) stopSelf(latestStartId)
    }

    private fun buildNotification(): Notification {
        val snapshot = controller.state.value
        val extracting = pendingExtractions.get() > 0 && snapshot.activeCount == 0
        val activeItems = snapshot.items.filter { it.status == EngineStatus.DOWNLOADING }
        val isPausedOnly = !extracting && snapshot.activeCount == 0 && snapshot.pausedCount > 0
        val title = when {
            extracting -> "Luna · Extracting public media..."
            isPausedOnly -> "Luna · ${snapshot.pausedCount} paused downloads"
            snapshot.activeCount == 1 -> {
                val singleName = activeItems.firstOrNull()?.fileName?.takeIf { it.isNotBlank() } ?: "Downloading"
                "Luna · $singleName"
            }
            else -> "Luna · ${snapshot.activeCount} active downloads"
        }
        val sizedActive = activeItems.filter { it.totalBytes > 0L }
        val total = sizedActive.sumOf { it.totalBytes }
        val downloaded = sizedActive.sumOf { it.downloadedBytes }
        val hasByteProgress = total > 0L && snapshot.activeCount > 0
        val externalProgress = if (activeItems.isNotEmpty() && activeItems.size == snapshot.activeCount &&
            activeItems.all { it.externalProgress != null }
        ) activeItems.mapNotNull { it.externalProgress }.average() else null
        val hasDeterminate = hasByteProgress || externalProgress != null
        val percent = when {
            hasByteProgress -> ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
            externalProgress != null -> (externalProgress * 100).roundToInt()
            else -> 0
        }
        val text = when {
            extracting -> "Getting media without signing in..."
            isPausedOnly -> "Tap Resume all"
            hasByteProgress -> String.format(
                java.util.Locale.US,
                "%.1f / %.1f MB · %s MB/s",
                downloaded / (1024.0 * 1024.0),
                total / (1024.0 * 1024.0),
                formatSpeedMb(snapshot.totalSpeedBytesPerSec),
            )
            else -> "${formatSpeedMb(snapshot.totalSpeedBytesPerSec)} MB/s"
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent())
            .setProgress(if (hasDeterminate) 100 else 0, percent, !hasDeterminate && (snapshot.activeCount > 0 || extracting))
            .setOnlyAlertOnce(true)
            .setOngoing(true)

        if (isPausedOnly) {
            builder.addAction(android.R.drawable.ic_media_play, "Resume all", notificationAction(ACTION_RESUME_ALL, 3))
        } else {
            builder.addAction(android.R.drawable.ic_media_pause, "Pause all", notificationAction(ACTION_PAUSE_ALL, 1))
        }
        builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel all", notificationAction(ACTION_CANCEL_ALL, 2))
        return builder.build()
    }

    private fun postTerminalNotification(item: TrackedDownload) {
        val isDone = item.status == EngineStatus.COMPLETED
        val folder = appContainer.folderSettings.value.resolve(item.fileName, item.url)
        val title = if (isDone) "Download complete" else "Download failed"
        val message = if (isDone) {
            "${item.fileName.ifBlank { "File" }} · $folder"
        } else {
            item.errorMessage ?: item.fileName.ifBlank { "Something went wrong" }
        }
        val icon = if (isDone) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error
        val builder = NotificationCompat.Builder(this, DONE_CHANNEL_ID)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
        if (!isDone) {
            val retryIntent = Intent(this, DownloadForegroundService::class.java)
                .setAction(ACTION_RESUME)
                .putExtra(EXTRA_ID, item.id)
            val retryPending = PendingIntent.getService(
                this,
                item.id.hashCode(),
                retryIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(android.R.drawable.ic_menu_rotate, "Retry", retryPending)
        }
        safeNotify(item.id.hashCode(), builder.build())
    }

    private fun postAlertNotification(id: Int, title: String, message: String) {
        val notification = NotificationCompat.Builder(this, DONE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .build()
        safeNotify(id, notification)
    }

    private fun safeNotify(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching { notifications.notify(id, notification) }
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun notificationAction(action: String, requestCode: Int): PendingIntent = PendingIntent.getService(
        this,
        requestCode,
        Intent(this, DownloadForegroundService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val CHANNEL_ID = "luna_downloads"
        private const val DONE_CHANNEL_ID = "luna_downloads_done"
        private const val NOTIFICATION_ID = 1001
        const val ACTION_ENQUEUE = "com.luna.android.action.ENQUEUE"
        const val ACTION_PAUSE = "com.luna.android.action.PAUSE"
        const val ACTION_RESUME = "com.luna.android.action.RESUME"
        const val ACTION_CANCEL = "com.luna.android.action.CANCEL"
        const val ACTION_PAUSE_ALL = "com.luna.android.action.PAUSE_ALL"
        const val ACTION_RESUME_ALL = "com.luna.android.action.RESUME_ALL"
        const val ACTION_CANCEL_ALL = "com.luna.android.action.CANCEL_ALL"
        const val ACTION_RESUME_WIFI_PAUSED = "com.luna.android.action.RESUME_WIFI_PAUSED"
        const val EXTRA_URL = "url"
        const val EXTRA_FILE_NAME = "file_name"
        const val EXTRA_ID = "id"

        fun enqueue(context: Context, url: String, fileName: String? = null) {
            val intent = Intent(context, DownloadForegroundService::class.java)
                .setAction(ACTION_ENQUEUE)
                .putExtra(EXTRA_URL, url)
            if (!fileName.isNullOrBlank()) {
                intent.putExtra(EXTRA_FILE_NAME, fileName)
            }
            ContextCompat.startForegroundService(context, intent)
        }
        fun pause(context: Context, id: String) = start(context, ACTION_PAUSE, EXTRA_ID, id)
        fun resume(context: Context, id: String) = start(context, ACTION_RESUME, EXTRA_ID, id)
        fun cancel(context: Context, id: String) = start(context, ACTION_CANCEL, EXTRA_ID, id)
        fun pauseAll(context: Context) = start(context, ACTION_PAUSE_ALL)
        fun resumeAll(context: Context) = start(context, ACTION_RESUME_ALL)
        fun resumeWifiPaused(context: Context) = start(context, ACTION_RESUME_WIFI_PAUSED)

        private fun start(context: Context, action: String, key: String? = null, value: String? = null) {
            val intent = Intent(context, DownloadForegroundService::class.java).setAction(action)
            if (key != null) intent.putExtra(key, value)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
