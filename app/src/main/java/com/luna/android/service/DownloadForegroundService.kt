package com.luna.android.service

import android.Manifest
import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Process
import android.text.format.DateUtils
import android.text.format.Formatter
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.luna.android.LunaApplication
import com.luna.android.MainActivity
import com.luna.android.R
import com.luna.android.advanced.AdvancedAccessException
import com.luna.android.advanced.AdvancedOptions
import com.luna.android.advanced.shouldUseAdvanced
import com.luna.android.capture.ClipboardCaptureActivity
import com.luna.android.engine.DownloadSource
import com.luna.android.engine.EngineStatus
import com.luna.android.extractor.ExtractResult
import com.luna.android.extractor.SocialPlatform
import com.luna.android.extractor.UrlExtractor
import com.luna.android.extractor.messageRes
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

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
    private var idleDismissed = false
    private var latestStartId = 0
    private val terminalChildIds = ArrayDeque<Int>()
    private var completedTotal = 0
    private var failedTotal = 0
    private var lastTerminalPostMs = 0L
    private var clipboardManager: ClipboardManager? = null
    private var clipboardListener: ClipboardManager.OnPrimaryClipChangedListener? = null
    private var lastClipboardUrl: String? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.deleteNotificationChannel(LEGACY_CHANNEL_ID)
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.notif_channel_live), NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
            )
            notifications.createNotificationChannel(
                NotificationChannel(DONE_CHANNEL_ID, getString(R.string.notif_channel_alerts), NotificationManager.IMPORTANCE_DEFAULT),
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
            controller.state.collect { snapshot ->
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
                    if (pendingExtractions.get() == 0) {
                        if (shouldKeepAliveIdle()) {
                            updateIdleNotification(snapshot)
                        } else if (sawActiveWork) {
                            stopWhenIdle()
                        }
                    }
                    return@collect
                }
                sawActiveWork = true
                val transferring = snapshot.items.any { it.isTransferring() }
                val downloadingCount = snapshot.items.count { it.status == EngineStatus.DOWNLOADING }
                val statusKey = "${snapshot.activeCount}/$downloadingCount/${snapshot.queuedCount}/${snapshot.pausedCount}/$transferring"
                if (throttler.shouldEmit(snapshot.activeCount, statusKey, false)) {
                    safeNotify(NOTIFICATION_ID, buildNotification(snapshot))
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
        scope.launch {
            appContainer.backgroundClipboardMonitor.collect { enabled ->
                updateBackgroundClipboardListener(enabled)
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
            ACTION_SYNC_LIVE -> {
                idleDismissed = false
                throttler.reset()
                safeNotify(NOTIFICATION_ID, buildNotification())
            }
            ACTION_STOP_IDLE -> {
                idleDismissed = true
            }
            ACTION_REMOTE_INPUT_URL -> {
                idleDismissed = false
                val rawInput = RemoteInput.getResultsFromIntent(intent)
                    ?.getCharSequence(KEY_REMOTE_URL)
                    ?.toString()
                    .orEmpty()
                val parsedUrl = UrlExtractor.extractFirstHttpUrl(rawInput) ?: rawInput.trim()
                if (parsedUrl.startsWith("http://", ignoreCase = true) ||
                    parsedUrl.startsWith("https://", ignoreCase = true)
                ) {
                    enqueueUrl(parsedUrl, explicitFileName = null, destination = destination, source = null)
                } else {
                    postAlertNotification(
                        id = NOTIFICATION_ID + 10,
                        title = getString(R.string.notif_invalid_link_title),
                        message = getString(R.string.notif_invalid_link_body),
                    )
                }
                throttler.reset()
                safeNotify(NOTIFICATION_ID, buildNotification())
            }
            ACTION_ENQUEUE -> intent.getStringExtra(EXTRA_URL)?.let { rawUrl ->
                idleDismissed = false
                val explicitFileName = intent.getStringExtra(EXTRA_FILE_NAME)?.takeIf { it.isNotBlank() }
                val source = intent.getStringExtra(EXTRA_POST_URL)?.let { postUrl ->
                    DownloadSource(
                        postUrl,
                        intent.getIntExtra(EXTRA_VIDEO_WIDTH, 0).takeIf { it > 0 },
                        intent.getIntExtra(EXTRA_VIDEO_HEIGHT, 0).takeIf { it > 0 },
                        intent.getBooleanExtra(EXTRA_IS_VIDEO, false).takeIf { intent.hasExtra(EXTRA_IS_VIDEO) },
                    )
                }
                enqueueUrl(rawUrl, explicitFileName, destination, source)
            }
            // yt-dlp tasks cannot pause, so the queue's action button cancels them instead.
            ACTION_PAUSE -> intent.getStringExtra(EXTRA_ID)?.let {
                if (controller.isExternal(it)) cancelDownload(it) else controller.pause(it)
            }
            ACTION_RESUME -> intent.getStringExtra(EXTRA_ID)?.let { id ->
                if (controller.state.value.items.any { it.id == id }) {
                    controller.resume(id, destination)
                } else {
                    pendingExtractions.incrementAndGet()
                    scope.launch {
                        try {
                            controller.restoreFromStore()
                            controller.resume(id, destination)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            postAlertNotification(
                                id.hashCode(),
                                getString(R.string.notif_retry_failed_title),
                                getString(R.string.notif_retry_failed_body),
                            )
                        } finally {
                            pendingExtractions.decrementAndGet()
                            checkStopIfIdle()
                        }
                    }
                }
            }
            ACTION_CANCEL -> intent.getStringExtra(EXTRA_ID)?.let { cancelDownload(it) }
            ACTION_PAUSE_ALL -> controller.pauseAll()
            ACTION_RESUME_ALL -> controller.resumeAll(destination)
            ACTION_CANCEL_ALL -> controller.state.value.items.forEach { cancelDownload(it.id, pendingOnly = true) }
            ACTION_RESUME_WIFI_PAUSED -> controller.resumeWifiPaused(destination)
        }
        checkStopIfIdle()
        val hasWork = !controller.state.value.isIdle || pendingExtractions.get() > 0 || shouldKeepAliveIdle()
        // Android posts startForeground() after a direct notify(), so the card from before this action would win.
        if (hasWork) startDownloadForeground()
        return if (hasWork) START_STICKY else START_NOT_STICKY
    }

    private fun enqueueUrl(
        rawUrl: String,
        explicitFileName: String?,
        destination: File,
        source: DownloadSource?,
    ) {
        if (source != null) {
            controller.enqueue(
                rawUrl, destination, explicitFileName,
                maxSegments = appContainer.segmentsPerFile.value, source = source,
            )
        } else if (appContainer.advancedEngineEnabled.value && appContainer.advancedEngine.isSupported &&
            shouldUseAdvanced(rawUrl)
        ) {
            enqueueAdvanced(rawUrl, explicitFileName, destination)
        } else {
            enqueueStandard(rawUrl, explicitFileName, destination)
        }
    }

    private fun enqueueAdvanced(rawUrl: String, explicitFileName: String?, destination: File) {
        sawActiveWork = true
        pendingExtractions.incrementAndGet()
        val host = rawUrl.toHttpUrlOrNull()?.host?.removePrefix("www.")
        val id = controller.startExternal(rawUrl, host?.let { "$it video" } ?: "Video")
        scope.launch(Dispatchers.IO) {
            try {
                if (!controller.isExternal(id)) return@launch
                var advancedError: String? = null
                val result = try {
                    val options = AdvancedOptions(
                        appContainer.advancedQuality.value,
                        appContainer.advancedAllowPlaylist.value,
                        appContainer.cookieForUrl(rawUrl),
                    )
                    appContainer.advancedEngine.download(rawUrl, id, destination, options) { percent, eta ->
                        controller.updateExternal(id, percent, eta)
                    }.getOrThrow()
                } catch (error: Exception) {
                    currentCoroutineContext().ensureActive()
                    Log.w(TAG, "yt-dlp failed for $rawUrl", error)
                    advancedError = if (error is AdvancedAccessException) {
                        getString(error.messageResId)
                    } else {
                        error.message?.lineSequence()?.lastOrNull { it.isNotBlank() }?.trim()?.take(160)?.let { "yt-dlp: $it" }
                    }
                    null
                }
                if (result != null && result.file.isFile) {
                    if (!controller.isExternal(id)) return@launch
                    val finalized = appContainer.finalizeAndPublish(result.file, rawUrl)
                    controller.completeExternal(id, finalized.file, finalized.folder, finalized.contentUri)
                    for (file in result.extraFiles) {
                        val extra = appContainer.finalizeAndPublish(file, rawUrl)
                        val extraId = controller.startExternal(rawUrl, extra.file.name)
                        controller.completeExternal(extraId, extra.file, extra.folder, extra.contentUri)
                    }
                } else {
                    withContext(Dispatchers.Main.immediate) {
                        if (!controller.isExternal(id)) return@withContext
                        controller.removeExternal(id)
                        if (UrlExtractor.classifyPlatform(rawUrl) == SocialPlatform.DIRECT) {
                            // Without a social extractor, the standard path would save the provider's page.
                            postAlertNotification(
                                id = rawUrl.hashCode(),
                                title = getString(R.string.notif_download_failed),
                                message = advancedError ?: getString(R.string.error_advanced_media_unavailable),
                            )
                        } else {
                            enqueueStandard(rawUrl, explicitFileName, destination, advancedError)
                        }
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

    private fun enqueueStandard(
        rawUrl: String,
        explicitFileName: String?,
        destination: File,
        advancedError: String? = null,
    ) {
        if (UrlExtractor.classifyPlatform(rawUrl) != SocialPlatform.DIRECT
        ) {
            sawActiveWork = true
            pendingExtractions.incrementAndGet()
            safeNotify(NOTIFICATION_ID, buildNotification())
            scope.launch(Dispatchers.IO) {
                try {
                    val result = try {
                        appContainer.socialExtractor.extractResult(rawUrl)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        ExtractResult(emptyList())
                    }
                    val extracted = result.media
                    if (extracted.isEmpty()) {
                        val isGrabbable = UrlExtractor.isGrabbableSocialUrl(rawUrl)
                        postAlertNotification(
                            id = rawUrl.hashCode(),
                            title = when {
                                advancedError != null -> getString(R.string.notif_download_failed)
                                isGrabbable || result.failure != null -> getString(R.string.notif_no_media_title)
                                else -> getString(R.string.notif_open_post_title)
                            },
                            message = if (advancedError != null) {
                                advancedError
                            } else if (result.failure != null) {
                                getString(result.failure.messageRes())
                            } else if (isGrabbable) {
                                getString(R.string.notif_no_media_body)
                            } else {
                                getString(R.string.notif_open_post_body)
                            },
                        )
                    } else {
                        extracted.forEach { media ->
                            controller.enqueue(
                                media.url, destination, media.fileName,
                                maxSegments = appContainer.segmentsPerFile.value, source = media.source,
                            )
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
            controller.enqueue(rawUrl, destination, explicitFileName, maxSegments = appContainer.segmentsPerFile.value)
        }
    }

    private fun cancelDownload(id: String, pendingOnly: Boolean = false) {
        val item = controller.cancel(id, pendingOnly) ?: return
        if (item.externalProgress != null) {
            if (item.url.startsWith("mornye://")) appContainer.cancelMornyeItem(id)
            else appContainer.advancedEngine.cancel(id)
        }
    }

    override fun onDestroy() {
        updateBackgroundClipboardListener(false)
        scope.cancel()
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    private fun startDownloadForeground() {
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    }

    private fun hasNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    private fun shouldKeepAliveIdle(): Boolean =
        appContainer.liveNotificationEnabled.value && !idleDismissed && hasNotificationPermission()

    private fun checkStopIfIdle() {
        val snapshot = controller.state.value
        if (pendingExtractions.get() == 0 && snapshot.isIdle && snapshot.activeCount == 0 && snapshot.queuedCount == 0) {
            if (!shouldKeepAliveIdle()) {
                stopWhenIdle()
            } else if (sawActiveWork) {
                updateIdleNotification(snapshot)
            }
        }
    }

    private fun updateIdleNotification(snapshot: QueueSnapshot) {
        val savedCount = snapshot.items.count { it.status == EngineStatus.COMPLETED }
        val idleKey = "idle/$savedCount/${snapshot.pausedCount}"
        if (throttler.shouldEmit(0, idleKey, force = sawActiveWork)) {
            safeNotify(NOTIFICATION_ID, buildNotification(snapshot))
        }
        sawActiveWork = false
    }

    private fun stopWhenIdle() {
        sawActiveWork = false
        throttler.reset()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(latestStartId)
    }

    private fun updateBackgroundClipboardListener(enabled: Boolean) {
        if (!enabled || !hasBgClipboardOp()) {
            clipboardListener?.let { listener ->
                runCatching { clipboardManager?.removePrimaryClipChangedListener(listener) }
            }
            clipboardListener = null
            return
        }
        if (clipboardListener != null) return
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        clipboardManager = cm
        val listener = ClipboardManager.OnPrimaryClipChangedListener {
            val text = runCatching { cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() }.getOrNull()
            val candidate = UrlExtractor.extractFirstHttpUrl(text) ?: return@OnPrimaryClipChangedListener
            if (candidate != lastClipboardUrl && UrlExtractor.isGrabbableSocialUrl(candidate)) {
                lastClipboardUrl = candidate
                enqueue(this, candidate)
            }
        }
        clipboardListener = listener
        runCatching { cm.addPrimaryClipChangedListener(listener) }
    }

    private fun hasBgClipboardOp(): Boolean = runCatching {
        val appOps = getSystemService(AppOpsManager::class.java)
        val uid = Process.myUid()
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps?.unsafeCheckOpNoThrow("android:read_clipboard_in_background", uid, packageName)
        } else {
            appOps?.checkOpNoThrow("android:read_clipboard_in_background", uid, packageName)
        }
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    private fun TrackedDownload.isTransferring(): Boolean =
        status == EngineStatus.DOWNLOADING &&
            (totalBytes <= 0L || downloadedBytes < totalBytes) &&
            (externalProgress == null || externalProgress < 1f) &&
            (downloadedBytes > 0L || speedBytesPerSec > 0L || (externalProgress ?: 0f) > 0f)

    private fun buildNotification(snapshot: QueueSnapshot = controller.state.value): Notification {
        val extracting = pendingExtractions.get() > 0 && snapshot.activeCount == 0
        val isPausedOnly = !extracting && snapshot.activeCount == 0 && snapshot.pausedCount > 0
        val isIdle = !extracting && !isPausedOnly && snapshot.isIdle
        val downloading = snapshot.items.filter { it.status == EngineStatus.DOWNLOADING }
        val hasTransfer = downloading.any { it.isTransferring() }
        val singleDownload = downloading.singleOrNull()
        val title = when {
            extracting -> getString(R.string.notif_extracting)
            isIdle -> getString(R.string.notif_ready_title)
            isPausedOnly -> resources.getQuantityString(
                R.plurals.notif_downloads_paused, snapshot.pausedCount, snapshot.pausedCount,
            )
            singleDownload != null -> singleDownload.fileName.ifBlank { getString(R.string.notif_downloading) }
            downloading.isNotEmpty() -> resources.getQuantityString(
                R.plurals.notif_downloads_active, downloading.size, downloading.size,
            )
            snapshot.activeCount > 0 -> getString(R.string.notif_preparing)
            else -> getString(R.string.notif_queued)
        }

        val progressItems = if (isPausedOnly) snapshot.items.filter { it.status == EngineStatus.PAUSED } else downloading
        val hasByteProgress = progressItems.isNotEmpty() && progressItems.all { it.totalBytes > 0L }
        val total = if (hasByteProgress) progressItems.sumOf { it.totalBytes } else 0L
        val downloaded = progressItems.sumOf { it.downloadedBytes }
        val percent = when {
            total > 0L -> (100.0 * downloaded / total).roundToInt().coerceIn(0, 100)
            progressItems.isNotEmpty() && progressItems.all { (it.externalProgress ?: 0f) > 0f } ->
                (progressItems.mapNotNull { it.externalProgress }.average() * 100).roundToInt()
            else -> null
        }
        val progressText = percent?.let { getString(R.string.notif_progress_percent, it) }
        val progressMax = if (percent != null) 100 else 0
        val indeterminate = percent == null && (extracting || snapshot.activeCount > 0)
        val speed = snapshot.totalSpeedBytesPerSec
        val speedText = if (hasTransfer && speed > 0L) {
            getString(R.string.notif_speed, Formatter.formatShortFileSize(this, speed))
        } else {
            null
        }
        val etaSeconds = when {
            !hasTransfer -> 0L
            singleDownload != null && singleDownload.externalEtaSeconds > 0L -> singleDownload.externalEtaSeconds
            speed > 0L && total > downloaded -> ((total - downloaded) / speed).coerceAtLeast(1L)
            else -> 0L
        }
        val etaText = etaSeconds.takeIf { it > 0L }?.let {
            getString(R.string.notif_eta, DateUtils.formatElapsedTime(it))
        }
        val amountText = when {
            total > 0L -> getString(
                R.string.notif_downloaded_of_total,
                Formatter.formatShortFileSize(this, downloaded),
                Formatter.formatShortFileSize(this, total),
            )
            downloaded > 0L -> Formatter.formatShortFileSize(this, downloaded)
            else -> null
        }
        val queuedText = snapshot.queuedCount.takeIf { it > 0 }?.let {
            getString(R.string.notif_queued_count, it)
        }
        val text = when {
            isIdle -> {
                val savedCount = snapshot.items.count { it.status == EngineStatus.COMPLETED }
                if (savedCount > 0) getString(R.string.notif_ready_saved, savedCount)
                else getString(R.string.notif_ready_idle)
            }
            extracting -> null
            isPausedOnly -> listOfNotNull(progressText, queuedText).joinToString(" · ").ifEmpty { null }
            hasTransfer -> listOfNotNull(progressText, speedText, etaText, queuedText)
                .joinToString(" · ").ifEmpty { getString(R.string.notif_downloading) }
            downloading.isNotEmpty() -> listOfNotNull(
                if (percent == 100) getString(R.string.notif_finishing) else getString(R.string.notif_preparing),
                queuedText,
            ).joinToString(" · ")
            else -> queuedText
        }

        val publicFallback = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_luna)
            .setContentTitle(
                when {
                    isIdle || isPausedOnly || extracting || downloading.isEmpty() -> title
                    else -> getString(R.string.notif_downloading)
                },
            )
            .setContentText(progressText ?: getString(R.string.notif_unlock))
            .setProgress(progressMax, percent ?: 0, indeterminate)
            .build()

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_luna)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(amountText)
            .setContentIntent(openAppIntent())
            .setProgress(progressMax, percent ?: 0, indeterminate)
            .setCategory(if (isIdle) NotificationCompat.CATEGORY_STATUS else NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicFallback)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(true)

        if (hasTransfer && canPromote()) {
            if (snapshot.canPauseAny()) {
                builder.addAction(0, getString(R.string.notif_action_pause_all), notificationAction(ACTION_PAUSE_ALL, 1))
            }
            if (snapshot.pausedCount > 0) {
                builder.addAction(0, getString(R.string.notif_action_resume_all), notificationAction(ACTION_RESUME_ALL, 3))
            }
            if (snapshot.activeCount > 0 || snapshot.queuedCount > 0 || snapshot.pausedCount > 0) {
                builder.addAction(0, getString(R.string.notif_action_cancel_all), notificationAction(ACTION_CANCEL_ALL, 2))
            }
            // Android 16 promotion extras are available at runtime with compileSdk 35.
            builder.addExtras(
                Bundle().apply {
                    putBoolean("android.requestPromotedOngoing", true)
                    if (progressText != null) putString("android.shortCriticalText", progressText)
                },
            )
        } else {
            // Live Updates reject custom views, so the branded card is used only when no status-bar chip is possible.
            val subtitle = when {
                isIdle || extracting -> text
                else -> listOfNotNull(amountText, speedText, etaText).joinToString(" · ").ifEmpty { text }
            }
            val (collapsed, expanded) = buildLunaCard(title, subtitle, percent, isIdle, isPausedOnly, extracting, snapshot)
            builder.setCustomContentView(collapsed).setCustomBigContentView(expanded)
        }
        return builder.build()
    }

    private fun canPromote(): Boolean = Build.VERSION.SDK_INT >= 36 && runCatching {
        // NotificationManager.canPostPromotedNotifications() is API 36; compileSdk is 35.
        val nm = getSystemService(NotificationManager::class.java)
        nm.javaClass.getMethod("canPostPromotedNotifications").invoke(nm) as Boolean
    }.getOrDefault(true)

    private fun buildLunaCard(
        title: String,
        subtitle: String?,
        percent: Int?,
        isIdle: Boolean,
        isPausedOnly: Boolean,
        extracting: Boolean,
        snapshot: QueueSnapshot,
    ): Pair<RemoteViews, RemoteViews> {
        val collapsed = RemoteViews(packageName, R.layout.notification_luna_collapsed)
        val expanded = RemoteViews(packageName, R.layout.notification_luna_expanded)
        val bg = if (isIdle || isPausedOnly) R.drawable.bg_notif_luna_obsidian else R.drawable.bg_notif_luna_cobalt
        collapsed.setInt(R.id.notif_collapsed_root, "setBackgroundResource", bg)
        expanded.setInt(R.id.notif_expanded_root, "setBackgroundResource", bg)

        val addLink = openAddLinkIntent()
        val pauseAll = notificationAction(ACTION_PAUSE_ALL, 1)
        val resumeAll = notificationAction(ACTION_RESUME_ALL, 3)
        val cancelAll = notificationAction(ACTION_CANCEL_ALL, 2)
        val percentLabel = percent?.let { "$it%" }
        val canPause = snapshot.canPauseAny()

        fun badge(id: Int, label: String?, bgRes: Int, color: Long) {
            expanded.setViewVisibility(id, if (label == null) View.GONE else View.VISIBLE)
            if (label == null) return
            expanded.setTextViewText(id, label)
            expanded.setInt(id, "setBackgroundResource", bgRes)
            expanded.setTextColor(id, color.toInt())
        }
        fun button(id: Int, label: String?, bgRes: Int, color: Long, intent: PendingIntent?) {
            badge(id, label, bgRes, color)
            if (label != null) expanded.setOnClickPendingIntent(id, intent)
        }

        collapsed.setTextViewText(R.id.notif_collapsed_title, title)
        collapsed.setTextViewText(R.id.notif_collapsed_subtitle, subtitle)
        collapsed.setTextViewText(
            R.id.notif_collapsed_badge,
            when {
                isIdle -> getString(R.string.notif_action_add_link_short)
                extracting -> "…"
                isPausedOnly -> "II ${percentLabel.orEmpty()}".trim()
                else -> percentLabel ?: "↓"
            },
        )
        collapsed.setOnClickPendingIntent(
            R.id.notif_collapsed_badge,
            when {
                isIdle -> addLink
                isPausedOnly -> resumeAll
                canPause -> pauseAll
                else -> null
            },
        )

        expanded.setTextViewText(R.id.notif_title, if (isIdle || isPausedOnly) "Luna" else title)
        expanded.setTextViewText(R.id.notif_subtitle, if (isIdle || isPausedOnly) title else subtitle)
        expanded.setViewVisibility(R.id.notif_input_bar, if (isIdle) View.VISIBLE else View.GONE)
        if (isIdle) expanded.setOnClickPendingIntent(R.id.notif_input_bar, addLink)
        expanded.setViewVisibility(R.id.notif_progress_lime, if (!isIdle && !isPausedOnly) View.VISIBLE else View.GONE)
        expanded.setViewVisibility(R.id.notif_progress_warn, if (isPausedOnly) View.VISIBLE else View.GONE)
        expanded.setProgressBar(
            if (isPausedOnly) R.id.notif_progress_warn else R.id.notif_progress_lime,
            100, percent ?: 0, percent == null && !isPausedOnly,
        )

        val addLinkLabel = getString(R.string.notif_action_add_link_short)
        val cancelLabel = getString(R.string.notif_action_cancel_all).takeIf {
            snapshot.activeCount > 0 || snapshot.queuedCount > 0 || snapshot.pausedCount > 0
        }
        when {
            isIdle -> {
                badge(R.id.notif_status_badge, getString(R.string.notif_ready_badge), R.drawable.bg_notif_pill_lime_soft, 0xFFD3F569)
                badge(R.id.notif_right_badge, null, 0, 0)
                button(R.id.notif_btn_primary, getString(R.string.notif_action_input_link), R.drawable.bg_notif_pill_lime, 0xFF141C0B, addLink)
                button(R.id.notif_btn_secondary, getString(R.string.notif_action_paste), R.drawable.bg_notif_pill_dark, 0xFFFAF9F5, pasteClipboardPendingIntent())
                button(R.id.notif_btn_tertiary, getString(R.string.notif_action_hide), R.drawable.bg_notif_pill_ghost, 0xFFD0D4D9, notificationAction(ACTION_STOP_IDLE, 4))
            }
            isPausedOnly -> {
                badge(R.id.notif_status_badge, null, 0, 0)
                badge(R.id.notif_right_badge, percentLabel?.let { "II $it" }, R.drawable.bg_notif_pill_dark, 0xFFF0CE85)
                button(R.id.notif_btn_primary, getString(R.string.notif_action_resume_all), R.drawable.bg_notif_pill_lime, 0xFF141C0B, resumeAll)
                button(R.id.notif_btn_secondary, addLinkLabel, R.drawable.bg_notif_pill_dark, 0xFFFAF9F5, addLink)
                button(R.id.notif_btn_tertiary, cancelLabel, R.drawable.bg_notif_pill_danger, 0xFFEF8197, cancelAll)
            }
            else -> {
                // Mornye and yt-dlp transfers cannot pause, so paused downloads behind them still need a way to resume.
                val primaryLabel = if (canPause) R.string.notif_action_pause_all else R.string.notif_action_resume_all
                badge(R.id.notif_status_badge, null, 0, 0)
                badge(R.id.notif_right_badge, percentLabel, R.drawable.bg_notif_pill_lime, 0xFF141C0B)
                button(
                    R.id.notif_btn_primary,
                    getString(primaryLabel).takeIf { canPause || snapshot.pausedCount > 0 },
                    R.drawable.bg_notif_pill_lime, 0xFF141C0B, if (canPause) pauseAll else resumeAll,
                )
                button(R.id.notif_btn_secondary, addLinkLabel, R.drawable.bg_notif_pill_dark, 0xFFFAF9F5, addLink)
                button(R.id.notif_btn_tertiary, cancelLabel, R.drawable.bg_notif_pill_danger, 0xFFEF8197, cancelAll)
            }
        }
        return collapsed to expanded
    }

    private fun QueueSnapshot.canPauseAny(): Boolean = items.any {
        it.externalProgress == null && (it.status == EngineStatus.DOWNLOADING ||
            it.status == EngineStatus.PROBING || it.status == EngineStatus.QUEUED)
    }

    private fun postTerminalNotification(item: TrackedDownload) {
        val isDone = item.status == EngineStatus.COMPLETED
        val folder = appContainer.folderSettings.value.resolve(item.fileName, item.url)
        val title = getString(if (isDone) R.string.notif_download_complete else R.string.notif_download_failed)
        val message = if (isDone) {
            "${item.fileName.ifBlank { getString(R.string.notif_unnamed_file) }} · $folder"
        } else {
            item.errorMessage ?: item.fileName.ifBlank { getString(R.string.notif_unknown_error) }
        }
        val icon = if (isDone) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error
        val builder = NotificationCompat.Builder(this, DONE_CHANNEL_ID)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setGroup(DONE_GROUP_KEY)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
        if (isDone) builder.setTimeoutAfter(60_000L)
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
            builder.addAction(android.R.drawable.ic_menu_rotate, getString(R.string.action_retry), retryPending)
        }
        val now = System.currentTimeMillis()
        if (now - lastTerminalPostMs > 60_000L) {
            completedTotal = 0
            failedTotal = 0
            terminalChildIds.clear()
        }
        lastTerminalPostMs = now
        if (isDone) completedTotal++ else failedTotal++
        val childId = item.id.hashCode()
        terminalChildIds.remove(childId)
        terminalChildIds.addLast(childId)
        // Shade cap: one summary plus at most three child notifications.
        while (terminalChildIds.size > 3) runCatching { notifications.cancel(terminalChildIds.removeFirst()) }
        safeNotify(childId, builder.build())
        val summaryText = listOfNotNull(
            completedTotal.takeIf { it > 0 }?.let { resources.getQuantityString(R.plurals.notif_summary_complete, it, it) },
            failedTotal.takeIf { it > 0 }?.let { getString(R.string.notif_summary_failed, it) },
        ).joinToString(" · ")
        val summary = NotificationCompat.Builder(this, DONE_CHANNEL_ID)
            .setSmallIcon(if (failedTotal > 0) android.R.drawable.stat_notify_error else android.R.drawable.stat_sys_download_done)
            .setContentTitle(summaryText)
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setGroup(DONE_GROUP_KEY)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
        if (failedTotal == 0) summary.setTimeoutAfter(60_000L)
        safeNotify(DONE_SUMMARY_ID, summary.build())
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

    private fun openAddLinkIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        7,
        Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_ADD_LINK, true)
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun notificationAction(action: String, requestCode: Int): PendingIntent = PendingIntent.getService(
        this,
        requestCode,
        Intent(this, DownloadForegroundService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun remoteInputPendingIntent(): PendingIntent {
        val mutability = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        return PendingIntent.getService(
            this,
            5,
            Intent(this, DownloadForegroundService::class.java).setAction(ACTION_REMOTE_INPUT_URL),
            mutability or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun pasteClipboardPendingIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        6,
        Intent(this, ClipboardCaptureActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val LEGACY_CHANNEL_ID = "luna_downloads"
        private const val CHANNEL_ID = "luna_downloads_live"
        private const val DONE_CHANNEL_ID = "luna_downloads_done"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "LunaDownload"
        private const val DONE_SUMMARY_ID = 1002
        private const val DONE_GROUP_KEY = "luna_downloads_done_group"
        private const val KEY_REMOTE_URL = "luna_remote_url"
        private const val ACTION_OBSERVE_TRANSFERS = "com.luna.android.action.OBSERVE_TRANSFERS"
        const val ACTION_SYNC_LIVE = "com.luna.android.action.SYNC_LIVE"
        const val ACTION_STOP_IDLE = "com.luna.android.action.STOP_IDLE"
        const val ACTION_REMOTE_INPUT_URL = "com.luna.android.action.REMOTE_INPUT_URL"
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
        private const val EXTRA_POST_URL = "post_url"
        private const val EXTRA_VIDEO_WIDTH = "video_width"
        private const val EXTRA_VIDEO_HEIGHT = "video_height"
        private const val EXTRA_IS_VIDEO = "is_video"

        fun enqueue(context: Context, url: String, fileName: String? = null, source: DownloadSource? = null) {
            val intent = Intent(context, DownloadForegroundService::class.java)
                .setAction(ACTION_ENQUEUE)
                .putExtra(EXTRA_URL, url)
            if (!fileName.isNullOrBlank()) {
                intent.putExtra(EXTRA_FILE_NAME, fileName)
            }
            if (source != null) {
                intent.putExtra(EXTRA_POST_URL, source.postUrl)
                source.videoWidth?.let { intent.putExtra(EXTRA_VIDEO_WIDTH, it) }
                source.videoHeight?.let { intent.putExtra(EXTRA_VIDEO_HEIGHT, it) }
                source.isVideo?.let { intent.putExtra(EXTRA_IS_VIDEO, it) }
            }
            ContextCompat.startForegroundService(context, intent)
        }
        fun pause(context: Context, id: String) = start(context, ACTION_PAUSE, EXTRA_ID, id)
        fun resume(context: Context, id: String) = start(context, ACTION_RESUME, EXTRA_ID, id)
        fun cancel(context: Context, id: String) = start(context, ACTION_CANCEL, EXTRA_ID, id)
        fun pauseAll(context: Context) = start(context, ACTION_PAUSE_ALL)
        fun resumeAll(context: Context) = start(context, ACTION_RESUME_ALL)
        fun resumeWifiPaused(context: Context) = start(context, ACTION_RESUME_WIFI_PAUSED)

        fun observeTransfers(context: Context) {
            runCatching { start(context, ACTION_OBSERVE_TRANSFERS) }
        }

        fun syncLiveNotification(context: Context) {
            runCatching {
                val intent = Intent(context, DownloadForegroundService::class.java).setAction(ACTION_SYNC_LIVE)
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stopIdle(context: Context) {
            runCatching {
                val intent = Intent(context, DownloadForegroundService::class.java).setAction(ACTION_STOP_IDLE)
                context.startService(intent)
            }
        }

        private fun start(context: Context, action: String, key: String? = null, value: String? = null) {
            val intent = Intent(context, DownloadForegroundService::class.java).setAction(action)
            if (key != null) intent.putExtra(key, value)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
