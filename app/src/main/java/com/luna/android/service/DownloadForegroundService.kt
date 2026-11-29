package com.luna.android.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.luna.android.LunaApplication
import com.luna.android.extractor.SocialPlatform
import com.luna.android.extractor.UrlExtractor
import com.luna.android.flavor.FlavorCapabilities
import com.luna.android.ui.model.formatSpeedMb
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
    private var sawActiveWork = false

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Active Downloads", NotificationManager.IMPORTANCE_LOW),
            )
        }
        scope.launch {
            controller.state.collect { snapshot ->
                if (snapshot.isIdle) {
                    if (sawActiveWork) stopWhenIdle()
                    return@collect
                }
                sawActiveWork = true
                val statusKey = "${snapshot.activeCount}/${snapshot.queuedCount}/${snapshot.pausedCount}"
                if (throttler.shouldEmit(snapshot.activeCount, statusKey, false)) {
                    notifications.notify(NOTIFICATION_ID, buildNotification())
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
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
        val destination = appContainer.downloadDir
        when (intent?.action) {
            ACTION_ENQUEUE -> intent.getStringExtra(EXTRA_URL)?.let { rawUrl ->
                if (FlavorCapabilities.supportsSocialCapture &&
                    UrlExtractor.classifyPlatform(rawUrl) != SocialPlatform.DIRECT
                ) {
                    sawActiveWork = true
                    scope.launch(Dispatchers.IO) {
                        val extracted = runCatching { appContainer.socialExtractor.extract(rawUrl) }
                            .getOrDefault(emptyList())
                        if (extracted.isEmpty()) {
                            controller.enqueue(rawUrl, destination)
                        } else {
                            extracted.forEach { media ->
                                controller.enqueue(media.url, destination, media.fileName)
                            }
                        }
                    }
                } else {
                    controller.enqueue(rawUrl, destination)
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
        val snapshot = controller.state.value
        if (snapshot.isIdle && snapshot.activeCount == 0 && snapshot.queuedCount == 0) {
            stopWhenIdle()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun stopWhenIdle() {
        sawActiveWork = false
        throttler.reset()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(): Notification {
        val snapshot = controller.state.value
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Luna · ${snapshot.activeCount} unduhan aktif")
            .setContentText(formatSpeedMb(snapshot.totalSpeedBytesPerSec))
            .setProgress(0, 0, snapshot.activeCount > 0)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Pause All", notificationAction(ACTION_PAUSE_ALL, 1))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel All", notificationAction(ACTION_CANCEL_ALL, 2))
            .build()
    }

    private fun notificationAction(action: String, requestCode: Int): PendingIntent = PendingIntent.getService(
        this,
        requestCode,
        Intent(this, DownloadForegroundService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val CHANNEL_ID = "luna_downloads"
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
        const val EXTRA_ID = "id"

        fun enqueue(context: Context, url: String) = start(context, ACTION_ENQUEUE, EXTRA_URL, url)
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
