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
import com.luna.android.engine.EngineStatus
import com.luna.android.extractor.SocialPlatform
import com.luna.android.extractor.UrlExtractor
import com.luna.android.flavor.FlavorCapabilities
import com.luna.android.ui.model.formatSpeedMb
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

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

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Active Downloads", NotificationManager.IMPORTANCE_LOW),
            )
            notifications.createNotificationChannel(
                NotificationChannel(DONE_CHANNEL_ID, "Download Alerts", NotificationManager.IMPORTANCE_DEFAULT),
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
                !wifi && wifiOnly && snapshot.activeCount > 0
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
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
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
                                    title = if (isGrabbable) "Gagal mengambil media publik" else "Buka postingan terlebih dahulu",
                                    message = if (isGrabbable) {
                                        "Pastikan link atau akun bersifat publik, atau buka lewat WebView Sniffer untuk mengambil media langsung."
                                    } else {
                                        "Link halaman beranda tidak berisi media. Buka postingan, Reel, atau profil lalu coba lagi."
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
            ACTION_PAUSE -> intent.getStringExtra(EXTRA_ID)?.let(controller::pause)
            ACTION_RESUME -> intent.getStringExtra(EXTRA_ID)?.let { controller.resume(it, destination) }
            ACTION_CANCEL -> intent.getStringExtra(EXTRA_ID)?.let(controller::cancel)
            ACTION_PAUSE_ALL -> controller.pauseAll()
            ACTION_RESUME_ALL -> controller.resumeAll(destination)
            ACTION_CANCEL_ALL -> controller.state.value.items.forEach { controller.cancel(it.id) }
            ACTION_RESUME_WIFI_PAUSED -> controller.resumeWifiPaused(destination)
        }
        checkStopIfIdle()
        val hasWork = !controller.state.value.isIdle || pendingExtractions.get() > 0
        return if (hasWork) START_STICKY else START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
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
        stopSelf(latestStartId)
    }

    private fun buildNotification(): Notification {
        val snapshot = controller.state.value
        val extracting = pendingExtractions.get() > 0 && snapshot.activeCount == 0
        val activeItems = snapshot.items.filter { it.status == EngineStatus.DOWNLOADING }
        val isPausedOnly = !extracting && snapshot.activeCount == 0 && snapshot.pausedCount > 0
        val title = when {
            extracting -> "Luna · Mengekstrak media publik..."
            isPausedOnly -> "Luna · ${snapshot.pausedCount} unduhan dijeda"
            snapshot.activeCount == 1 -> {
                val singleName = activeItems.firstOrNull()?.fileName?.takeIf { it.isNotBlank() } ?: "Mengunduh"
                "Luna · $singleName"
            }
            else -> "Luna · ${snapshot.activeCount} unduhan aktif"
        }
        val sizedActive = activeItems.filter { it.totalBytes > 0L }
        val total = sizedActive.sumOf { it.totalBytes }
        val downloaded = sizedActive.sumOf { it.downloadedBytes }
        val hasDeterminate = total > 0L && snapshot.activeCount > 0
        val percent = if (hasDeterminate) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
        val text = when {
            extracting -> "Mengambil media tanpa login..."
            isPausedOnly -> "Ketuk Resume All untuk melanjutkan"
            hasDeterminate -> String.format(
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
            builder.addAction(android.R.drawable.ic_media_play, "Resume All", notificationAction(ACTION_RESUME_ALL, 3))
        } else {
            builder.addAction(android.R.drawable.ic_media_pause, "Pause All", notificationAction(ACTION_PAUSE_ALL, 1))
        }
        builder.addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel All", notificationAction(ACTION_CANCEL_ALL, 2))
        return builder.build()
    }

    private fun postTerminalNotification(item: TrackedDownload) {
        val isDone = item.status == EngineStatus.COMPLETED
        val folder = appContainer.folderSettings.value.resolve(item.fileName, item.url)
        val title = if (isDone) "Unduhan selesai" else "Unduhan gagal"
        val message = if (isDone) {
            "${item.fileName.ifBlank { "File" }} · $folder"
        } else {
            item.errorMessage ?: item.fileName.ifBlank { "Terjadi kesalahan" }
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
            builder.addAction(android.R.drawable.ic_menu_rotate, "Coba Lagi", retryPending)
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
