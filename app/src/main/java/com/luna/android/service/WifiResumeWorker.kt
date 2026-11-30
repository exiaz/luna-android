package com.luna.android.service

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.luna.android.LunaApplication

class WifiResumeWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as LunaApplication
        if (app.container.controller.hasWifiPausedItems()) {
            try {
                DownloadForegroundService.resumeWifiPaused(applicationContext)
            } catch (_: IllegalStateException) {
                // Includes ForegroundServiceStartNotAllowedException: resume in-process instead.
                app.container.controller.resumeWifiPaused(app.container.downloadDir)
            }
        }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.UNMETERED)
                .build()
            val request = OneTimeWorkRequestBuilder<WifiResumeWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork("luna_wifi_resume", ExistingWorkPolicy.KEEP, request)
        }
    }
}
