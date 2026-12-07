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
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.luna.android.LunaApplication
import com.luna.android.MainActivity
import com.luna.android.R
import com.luna.android.advanced.AdvancedOptions
import com.luna.android.advanced.shouldUseAdvanced
import com.luna.android.capture.SilentCaptureActivity
import com.luna.android.engine.DownloadSource
import com.luna.android.engine.EngineStatus
import com.luna.android.extractor.SocialPlatform
import com.luna.android.extractor.UrlExtractor
import com.luna.android.flavor.FlavorCapabilities
import com.luna.android.ui.model.formatSpeedMb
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
                NotificationChannel(CHANNEL_ID, "Live downloads", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                },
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
                            sawActiveWork = false
                            val savedCount = snapshot.items.count { it.status == EngineStatus.COMPLETED }
                            val idleKey = "idle/$savedCount"
                            if (throttler.shouldEmit(0, idleKey, false)) {
                                safeNotify(NOTIFICATION_ID, buildNotification())
                            }
                        } else if (sawActiveWork) {
                            stopWhenIdle()
                        }
                    }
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
                        title = "Invalid link",
                        message = "Paste a full http:// or https:// URL.",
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
                            postAlertNotification(id.hashCode(), "Couldn't retry download", "Open Luna and try again.")
                        } finally {
                            pendingExtractions.decrementAndGet()
                            checkStopIfIdle()
                        }
                    }
                }
            }
            ACTION_CANCEL -> intent.getStringExtra(EXTRA_ID)?.let(::cancelDownload)
            ACTION_PAUSE_ALL -> controller.pauseAll()
            ACTION_RESUME_ALL -> controller.resumeAll(destination)
            ACTION_CANCEL_ALL -> controller.state.value.items.forEach { cancelDownload(it.id) }
            ACTION_RESUME_WIFI_PAUSED -> controller.resumeWifiPaused(destination)
        }
        checkStopIfIdle()
        val hasWork = !controller.state.value.isIdle || pendingExtractions.get() > 0 || shouldKeepAliveIdle()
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
                val result = try {
                    val options = AdvancedOptions(
                        appContainer.advancedQuality.value,
                        appContainer.advancedAllowPlaylist.value,
                        appContainer.cookieForUrl(rawUrl),
                    )
                    appContainer.advancedEngine.download(rawUrl, id, destination, options) { percent, eta ->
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
                    for (file in result.extraFiles) {
                        val extra = appContainer.finalizeAndPublish(file, rawUrl)
                        val extraId = controller.startExternal(rawUrl, extra.file.name)
                        controller.completeExternal(extraId, extra.file, extra.folder, extra.contentUri)
                    }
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

    private fun cancelDownload(id: String) {
        val external = controller.isExternal(id)
        controller.cancel(id)
        if (external) appContainer.advancedEngine.cancel(id)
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
            }
        }
    }

    private fun stopWhenIdle() {
        sawActiveWork = false
        throttler.reset()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(latestStartId)
    }

    private fun updateBackgroundClipboardListener(enabled: Boolean) {
        if (!FlavorCapabilities.supportsBackgroundClipboard || !enabled || !hasBgClipboardOp()) {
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

    private fun buildNotification(): Notification {
        val snapshot = controller.state.value
        val extracting = pendingExtractions.get() > 0 && snapshot.activeCount == 0
        val activeItems = snapshot.items.filter { it.status == EngineStatus.DOWNLOADING }
        val isPausedOnly = !extracting && snapshot.activeCount == 0 && snapshot.pausedCount > 0
        val isIdle = !extracting && snapshot.isIdle
        val singleActive = activeItems.singleOrNull()
        val title = when {
            extracting -> "Luna · Extracting public media..."
            isIdle -> getString(R.string.notif_ready_title)
            isPausedOnly -> if (snapshot.pausedCount == 1) {
                "Luna · 1 paused download"
            } else {
                "Luna · ${snapshot.pausedCount} paused downloads"
            }
            singleActive != null -> singleActive.fileName.ifBlank { "Downloading file" }
            else -> "${snapshot.activeCount} downloading · ${formatSpeedMb(snapshot.totalSpeedBytesPerSec)} MB/s"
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
        val etaShort = when {
            hasByteProgress && snapshot.totalSpeedBytesPerSec > 0L && total > downloaded -> {
                val secs = (total - downloaded) / snapshot.totalSpeedBytesPerSec
                when {
                    secs < 60L -> "${secs}s"
                    secs < 3600L -> "${secs / 60L}m"
                    else -> "${secs / 3600L}h"
                }
            }
            singleActive != null && singleActive.externalEtaSeconds > 0L -> {
                val secs = singleActive.externalEtaSeconds
                if (secs < 60L) "${secs}s" else "${secs / 60L}m"
            }
            else -> null
        }
        val text = when {
            extracting -> "Getting media without signing in..."
            isIdle -> {
                val savedCount = snapshot.items.count { it.status == EngineStatus.COMPLETED }
                if (savedCount > 0) {
                    getString(R.string.notif_ready_saved, savedCount)
                } else {
                    getString(R.string.notif_ready_idle)
                }
            }
            isPausedOnly -> "Tap Resume all"
            hasByteProgress -> buildString {
                append(
                    String.format(
                        java.util.Locale.US,
                        "%s / %s · %s MB/s",
                        com.luna.android.ui.model.formatBytes(downloaded),
                        com.luna.android.ui.model.formatBytes(total),
                        formatSpeedMb(snapshot.totalSpeedBytesPerSec),
                    ),
                )
                if (etaShort != null) append(" · $etaShort left")
                if (snapshot.queuedCount > 0) append(" · +${snapshot.queuedCount} queued")
            }
            else -> buildString {
                if (hasDeterminate) append("$percent% · ")
                append("${formatSpeedMb(snapshot.totalSpeedBytesPerSec)} MB/s")
                if (etaShort != null) append(" · $etaShort left")
                if (snapshot.queuedCount > 0) append(" · +${snapshot.queuedCount} queued")
            }
        }

        val activeCountSafe = snapshot.activeCount.coerceAtLeast(1)
        val publicFallbackTitle = when {
            isIdle -> getString(R.string.notif_ready_title)
            isPausedOnly -> "Luna · Paused"
            activeCountSafe == 1 -> "Luna · Downloading 1 file"
            else -> "Luna · Downloading $activeCountSafe files"
        }
        val publicFallback = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_luna)
            .setContentTitle(publicFallbackTitle)
            .setContentText(
                when {
                    isIdle -> "Unlock to paste or input a link"
                    hasDeterminate -> "$percent% complete"
                    else -> "Unlock to view transfer details"
                },
            )
            .apply {
                if (!isIdle) {
                    setProgress(if (hasDeterminate) 100 else 0, percent, !hasDeterminate && (snapshot.activeCount > 0 || extracting))
                }
            }
            .build()

        val collapsedViews = RemoteViews(packageName, R.layout.notification_luna_collapsed)
        val expandedViews = RemoteViews(packageName, R.layout.notification_luna_expanded)
        val useCobalt = !isIdle && !isPausedOnly
        val cardBgRes = if (useCobalt) R.drawable.bg_notif_luna_cobalt else R.drawable.bg_notif_luna_obsidian
        collapsedViews.setInt(R.id.notif_collapsed_root, "setBackgroundResource", cardBgRes)
        expandedViews.setInt(R.id.notif_expanded_root, "setBackgroundResource", cardBgRes)

        val addLinkPending = openAddLinkIntent()
        val pastePending = pasteClipboardPendingIntent()
        val hidePending = notificationAction(ACTION_STOP_IDLE, 4)
        val pauseAllPending = notificationAction(ACTION_PAUSE_ALL, 1)
        val resumeAllPending = notificationAction(ACTION_RESUME_ALL, 3)
        val cancelAllPending = notificationAction(ACTION_CANCEL_ALL, 2)

        collapsedViews.setTextViewText(R.id.notif_collapsed_title, title)
        collapsedViews.setTextViewText(R.id.notif_collapsed_subtitle, text)
        val collapsedBadgeText = when {
            isIdle -> "+ Link"
            extracting -> "…"
            isPausedOnly -> "II $percent%"
            hasDeterminate -> "↓ $percent%"
            else -> "${formatSpeedMb(snapshot.totalSpeedBytesPerSec)} MB/s"
        }
        collapsedViews.setTextViewText(R.id.notif_collapsed_badge, collapsedBadgeText)
        collapsedViews.setOnClickPendingIntent(
            R.id.notif_collapsed_badge,
            when {
                isIdle -> addLinkPending
                isPausedOnly -> resumeAllPending
                else -> pauseAllPending
            },
        )

        val expandedTitle = when {
            isIdle || isPausedOnly -> "Luna"
            else -> title
        }
        expandedViews.setTextViewText(R.id.notif_title, expandedTitle)
        expandedViews.setTextViewText(R.id.notif_subtitle, text)

        when {
            isIdle -> {
                expandedViews.setViewVisibility(R.id.notif_status_badge, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_status_badge, "Ready")
                expandedViews.setInt(R.id.notif_status_badge, "setBackgroundResource", R.drawable.bg_notif_pill_lime_soft)
                expandedViews.setTextColor(R.id.notif_status_badge, 0xFFD3F569.toInt())
                expandedViews.setViewVisibility(R.id.notif_right_badge, View.GONE)

                expandedViews.setViewVisibility(R.id.notif_input_bar, View.VISIBLE)
                expandedViews.setOnClickPendingIntent(R.id.notif_input_bar, addLinkPending)
                expandedViews.setViewVisibility(R.id.notif_progress_lime, View.GONE)
                expandedViews.setViewVisibility(R.id.notif_progress_warn, View.GONE)

                expandedViews.setViewVisibility(R.id.notif_btn_primary, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_btn_primary, getString(R.string.notif_action_input_link))
                expandedViews.setInt(R.id.notif_btn_primary, "setBackgroundResource", R.drawable.bg_notif_pill_lime)
                expandedViews.setTextColor(R.id.notif_btn_primary, 0xFF141C0B.toInt())
                expandedViews.setOnClickPendingIntent(R.id.notif_btn_primary, addLinkPending)

                expandedViews.setViewVisibility(R.id.notif_btn_secondary, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_btn_secondary, getString(R.string.notif_action_paste))
                expandedViews.setInt(R.id.notif_btn_secondary, "setBackgroundResource", R.drawable.bg_notif_pill_dark)
                expandedViews.setTextColor(R.id.notif_btn_secondary, 0xFFFAF9F5.toInt())
                expandedViews.setOnClickPendingIntent(R.id.notif_btn_secondary, pastePending)

                expandedViews.setViewVisibility(R.id.notif_btn_tertiary, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_btn_tertiary, getString(R.string.notif_action_hide))
                expandedViews.setInt(R.id.notif_btn_tertiary, "setBackgroundResource", R.drawable.bg_notif_pill_ghost)
                expandedViews.setTextColor(R.id.notif_btn_tertiary, 0xFFD0D4D9.toInt())
                expandedViews.setOnClickPendingIntent(R.id.notif_btn_tertiary, hidePending)
            }
            isPausedOnly -> {
                expandedViews.setViewVisibility(R.id.notif_status_badge, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_status_badge, "${snapshot.pausedCount} paused")
                expandedViews.setInt(R.id.notif_status_badge, "setBackgroundResource", R.drawable.bg_notif_pill_warn)
                expandedViews.setTextColor(R.id.notif_status_badge, 0xFFF0CE85.toInt())

                expandedViews.setViewVisibility(R.id.notif_right_badge, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_right_badge, "II $percent%")
                expandedViews.setInt(R.id.notif_right_badge, "setBackgroundResource", R.drawable.bg_notif_pill_dark)
                expandedViews.setTextColor(R.id.notif_right_badge, 0xFFF0CE85.toInt())

                expandedViews.setViewVisibility(R.id.notif_input_bar, View.GONE)
                expandedViews.setViewVisibility(R.id.notif_progress_lime, View.GONE)
                expandedViews.setViewVisibility(R.id.notif_progress_warn, View.VISIBLE)
                expandedViews.setProgressBar(R.id.notif_progress_warn, 100, percent, false)

                expandedViews.setViewVisibility(R.id.notif_btn_primary, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_btn_primary, getString(R.string.notif_action_resume_all))
                expandedViews.setInt(R.id.notif_btn_primary, "setBackgroundResource", R.drawable.bg_notif_pill_lime)
                expandedViews.setTextColor(R.id.notif_btn_primary, 0xFF141C0B.toInt())
                expandedViews.setOnClickPendingIntent(R.id.notif_btn_primary, resumeAllPending)

                expandedViews.setViewVisibility(R.id.notif_btn_secondary, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_btn_secondary, "+ Link")
                expandedViews.setInt(R.id.notif_btn_secondary, "setBackgroundResource", R.drawable.bg_notif_pill_dark)
                expandedViews.setTextColor(R.id.notif_btn_secondary, 0xFFFAF9F5.toInt())
                expandedViews.setOnClickPendingIntent(R.id.notif_btn_secondary, addLinkPending)

                expandedViews.setViewVisibility(R.id.notif_btn_tertiary, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_btn_tertiary, getString(R.string.notif_action_cancel_all))
                expandedViews.setInt(R.id.notif_btn_tertiary, "setBackgroundResource", R.drawable.bg_notif_pill_danger)
                expandedViews.setTextColor(R.id.notif_btn_tertiary, 0xFFEF8197.toInt())
                expandedViews.setOnClickPendingIntent(R.id.notif_btn_tertiary, cancelAllPending)
            }
            extracting -> {
                expandedViews.setViewVisibility(R.id.notif_status_badge, View.GONE)
                expandedViews.setViewVisibility(R.id.notif_right_badge, View.GONE)

                expandedViews.setViewVisibility(R.id.notif_input_bar, View.GONE)
                expandedViews.setViewVisibility(R.id.notif_progress_warn, View.GONE)
                expandedViews.setViewVisibility(R.id.notif_progress_lime, View.VISIBLE)
                expandedViews.setProgressBar(R.id.notif_progress_lime, 100, 0, true)

                expandedViews.setViewVisibility(R.id.notif_btn_primary, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_btn_primary, getString(R.string.notif_action_input_link))
                expandedViews.setInt(R.id.notif_btn_primary, "setBackgroundResource", R.drawable.bg_notif_pill_lime)
                expandedViews.setTextColor(R.id.notif_btn_primary, 0xFF141C0B.toInt())
                expandedViews.setOnClickPendingIntent(R.id.notif_btn_primary, addLinkPending)

                expandedViews.setViewVisibility(R.id.notif_btn_secondary, View.GONE)

                expandedViews.setViewVisibility(R.id.notif_btn_tertiary, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_btn_tertiary, getString(R.string.notif_action_cancel_all))
                expandedViews.setInt(R.id.notif_btn_tertiary, "setBackgroundResource", R.drawable.bg_notif_pill_danger)
                expandedViews.setTextColor(R.id.notif_btn_tertiary, 0xFFEF8197.toInt())
                expandedViews.setOnClickPendingIntent(R.id.notif_btn_tertiary, cancelAllPending)
            }
            else -> {
                expandedViews.setViewVisibility(R.id.notif_status_badge, View.GONE)
                expandedViews.setViewVisibility(R.id.notif_right_badge, View.VISIBLE)
                expandedViews.setTextViewText(
                    R.id.notif_right_badge,
                    if (hasDeterminate) "$percent%" else "${formatSpeedMb(snapshot.totalSpeedBytesPerSec)} MB/s",
                )
                expandedViews.setInt(R.id.notif_right_badge, "setBackgroundResource", R.drawable.bg_notif_pill_lime)
                expandedViews.setTextColor(R.id.notif_right_badge, 0xFF141C0B.toInt())

                expandedViews.setViewVisibility(R.id.notif_input_bar, View.GONE)
                expandedViews.setViewVisibility(R.id.notif_progress_warn, View.GONE)
                expandedViews.setViewVisibility(R.id.notif_progress_lime, View.VISIBLE)
                expandedViews.setProgressBar(R.id.notif_progress_lime, 100, percent, !hasDeterminate)

                expandedViews.setViewVisibility(R.id.notif_btn_primary, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_btn_primary, getString(R.string.notif_action_pause_all))
                expandedViews.setInt(R.id.notif_btn_primary, "setBackgroundResource", R.drawable.bg_notif_pill_lime)
                expandedViews.setTextColor(R.id.notif_btn_primary, 0xFF141C0B.toInt())
                expandedViews.setOnClickPendingIntent(R.id.notif_btn_primary, pauseAllPending)

                expandedViews.setViewVisibility(R.id.notif_btn_secondary, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_btn_secondary, "+ Link")
                expandedViews.setInt(R.id.notif_btn_secondary, "setBackgroundResource", R.drawable.bg_notif_pill_dark)
                expandedViews.setTextColor(R.id.notif_btn_secondary, 0xFFFAF9F5.toInt())
                expandedViews.setOnClickPendingIntent(R.id.notif_btn_secondary, addLinkPending)

                expandedViews.setViewVisibility(R.id.notif_btn_tertiary, View.VISIBLE)
                expandedViews.setTextViewText(R.id.notif_btn_tertiary, getString(R.string.notif_action_cancel_all))
                expandedViews.setInt(R.id.notif_btn_tertiary, "setBackgroundResource", R.drawable.bg_notif_pill_danger)
                expandedViews.setTextColor(R.id.notif_btn_tertiary, 0xFFEF8197.toInt())
                expandedViews.setOnClickPendingIntent(R.id.notif_btn_tertiary, cancelAllPending)
            }
        }

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_luna)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent())
            .setCustomContentView(collapsedViews)
            .setCustomBigContentView(expandedViews)
            .setCategory(if (isIdle) NotificationCompat.CATEGORY_STATUS else NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicFallback)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setOngoing(true)

        if (!isIdle) {
            // Android 16 live-update chip; keys are set by string so compileSdk 35 works. Ignored on older versions.
            val criticalText = when {
                isPausedOnly -> "Paused"
                hasDeterminate && etaShort != null -> "$percent% · $etaShort"
                hasDeterminate -> "$percent%"
                else -> "${formatSpeedMb(snapshot.totalSpeedBytesPerSec)} MB/s"
            }
            runCatching {
                builder.addExtras(
                    Bundle().apply {
                        putBoolean("android.requestPromotedOngoing", true)
                        putString("android.shortCriticalText", criticalText)
                    },
                )
            }
        }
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
            builder.addAction(android.R.drawable.ic_menu_rotate, "Retry", retryPending)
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
        val summaryText = buildString {
            if (completedTotal > 0) append("$completedTotal download${if (completedTotal == 1) "" else "s"} complete")
            if (failedTotal > 0) {
                if (isNotEmpty()) append(" · ")
                append("$failedTotal failed")
            }
        }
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
        Intent(this, SilentCaptureActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(SilentCaptureActivity.EXTRA_READ_CLIPBOARD, true)
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val LEGACY_CHANNEL_ID = "luna_downloads"
        private const val CHANNEL_ID = "luna_downloads_live"
        private const val DONE_CHANNEL_ID = "luna_downloads_done"
        private const val NOTIFICATION_ID = 1001
        private const val DONE_SUMMARY_ID = 1002
        private const val DONE_GROUP_KEY = "luna_downloads_done_group"
        private const val KEY_REMOTE_URL = "luna_remote_url"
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
