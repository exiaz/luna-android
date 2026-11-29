package com.luna.android

import android.app.Application
import android.content.Context
import android.os.Environment
import android.webkit.CookieManager
import com.luna.android.data.db.LunaDatabase
import com.luna.android.engine.RoomDownloadStore
import com.luna.android.engine.SegDownloadEngine
import com.luna.android.engine.TokenBucketRateLimiter
import com.luna.android.extractor.Tier1SocialExtractor
import com.luna.android.service.DownloadQueueController
import com.luna.android.service.NetworkMonitor
import com.luna.android.storage.MediaPostProcessor
import com.luna.android.storage.MediaStoragePublisher
import com.luna.android.storage.PhotoDownloadFormat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class AppContainer(context: Context) {
    private val prefs = context.getSharedPreferences("luna_prefs", Context.MODE_PRIVATE)
    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val request = chain.request()
            if (request.header("User-Agent") != null) {
                chain.proceed(request)
            } else {
                chain.proceed(
                    request.newBuilder()
                        .header(
                            "User-Agent",
                            "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
                        )
                        .build(),
                )
            }
        }
        .build()
    val database: LunaDatabase = LunaDatabase.getInstance(context)
    val store: RoomDownloadStore = RoomDownloadStore(database.downloadDao())
    val rateLimiter: TokenBucketRateLimiter = TokenBucketRateLimiter()
    val engine: SegDownloadEngine = SegDownloadEngine(okHttpClient, store, rateLimiter = rateLimiter)
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val networkMonitor: NetworkMonitor = NetworkMonitor(context)
    val socialExtractor: Tier1SocialExtractor = Tier1SocialExtractor(
        client = okHttpClient,
        cookieProvider = { url -> runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull() },
    )
    val mediaPublisher: MediaStoragePublisher = MediaStoragePublisher(context)
    val mediaPostProcessor: MediaPostProcessor = MediaPostProcessor()
    val speedLimitEnabled: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val wifiOnly: MutableStateFlow<Boolean> = MutableStateFlow(true)
    val dynamicIslandOverlay: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val backgroundClipboardMonitor: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val photoFormat: MutableStateFlow<PhotoDownloadFormat> = MutableStateFlow(
        PhotoDownloadFormat.fromName(prefs.getString("photo_format", null)),
    )
    val downloadDir: File = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir

    val controller: DownloadQueueController = DownloadQueueController(
        engine = engine,
        store = store,
        scope = appScope,
        maxParallel = 3,
        rateLimiter = rateLimiter,
        onDownloadCompleted = { record ->
            val source = File(record.finalFilePath)
            val processed = mediaPostProcessor.process(source, photoFormat.value)
            runCatching { mediaPublisher.publish(processed) }
            val updated = record.copy(
                fileName = processed.name,
                finalFilePath = processed.absolutePath,
                downloadedBytes = processed.length(),
                totalBytes = processed.length(),
                updatedAtMs = System.currentTimeMillis(),
            )
            store.complete(updated)
            updated
        },
    )

    fun setPhotoFormat(format: PhotoDownloadFormat) {
        photoFormat.value = format
        prefs.edit().putString("photo_format", format.name).apply()
    }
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
