package com.luna.android

import android.app.Application
import android.content.Context
import android.os.Environment
import com.luna.android.data.db.LunaDatabase
import com.luna.android.engine.RoomDownloadStore
import com.luna.android.engine.SegDownloadEngine
import com.luna.android.engine.TokenBucketRateLimiter
import com.luna.android.extractor.Tier1SocialExtractor
import com.luna.android.service.DownloadQueueController
import com.luna.android.service.NetworkMonitor
import com.luna.android.storage.MediaStoragePublisher
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class AppContainer(context: Context) {
    val okHttpClient: OkHttpClient = OkHttpClient.Builder().build()
    val database: LunaDatabase = LunaDatabase.getInstance(context)
    val store: RoomDownloadStore = RoomDownloadStore(database.downloadDao())
    val rateLimiter: TokenBucketRateLimiter = TokenBucketRateLimiter()
    val engine: SegDownloadEngine = SegDownloadEngine(okHttpClient, store, rateLimiter = rateLimiter)
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val controller: DownloadQueueController = DownloadQueueController(
        engine = engine,
        store = store,
        scope = appScope,
        maxParallel = 3,
        rateLimiter = rateLimiter,
    )
    val networkMonitor: NetworkMonitor = NetworkMonitor(context)
    val socialExtractor: Tier1SocialExtractor = Tier1SocialExtractor(okHttpClient)
    val mediaPublisher: MediaStoragePublisher = MediaStoragePublisher(context)
    val speedLimitEnabled: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val wifiOnly: MutableStateFlow<Boolean> = MutableStateFlow(true)
    val dynamicIslandOverlay: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val backgroundClipboardMonitor: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val downloadDir: File = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
}

class LunaApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.appScope.launch {
            container.controller.restoreFromStore()
        }
    }
}
