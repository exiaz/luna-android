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
import com.luna.android.storage.FolderSettings
import com.luna.android.storage.MediaPostProcessor
import com.luna.android.storage.MediaStoragePublisher
import com.luna.android.storage.PhotoDownloadFormat
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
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
            val builder = request.newBuilder()
            if (request.header("User-Agent") == null) {
                builder.header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
                )
            }
            val host = request.url.host.lowercase()
            if (request.header("Referer") == null) {
                when {
                    host.contains("fbcdn.net") || host.contains("cdninstagram.com") || host.contains("instagram.com") ->
                        builder.header("Referer", "https://www.instagram.com/")
                    host.contains("twimg.com") ->
                        builder.header("Referer", "https://x.com/")
                    host.contains("tiktokcdn.com") ->
                        builder.header("Referer", "https://www.tiktok.com/")
                }
            }
            if (request.header("Cookie") == null && (
                    host.contains("instagram.com") ||
                        host.contains("fbcdn.net") ||
                        host.contains("cdninstagram.com") ||
                        host.contains("tiktok.com") ||
                        host.contains("x.com") ||
                        host.contains("twitter.com")
                    )
            ) {
                val cookie = runCatching { CookieManager.getInstance().getCookie(request.url.toString()) }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
                if (cookie != null) {
                    builder.header("Cookie", cookie)
                }
            }
            chain.proceed(builder.build())
        }
        .build()
    val database: LunaDatabase = LunaDatabase.getInstance(context)
    val store: RoomDownloadStore = RoomDownloadStore(database.downloadDao())
    val rateLimiter: TokenBucketRateLimiter = TokenBucketRateLimiter()
    val engine: SegDownloadEngine = SegDownloadEngine(okHttpClient, store, rateLimiter = rateLimiter)
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val networkMonitor: NetworkMonitor = NetworkMonitor(context)
    val extractorClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
    val socialExtractor: Tier1SocialExtractor = Tier1SocialExtractor(
        client = extractorClient,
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
    val folderSettings: MutableStateFlow<FolderSettings> = MutableStateFlow(
        FolderSettings.decode(prefs.getString("folder_settings", null)),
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
            val processed = try {
                mediaPostProcessor.process(source, photoFormat.value)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            // On failure keep the original path, never one that may not exist.
            val latest = processed?.takeIf { it.exists() } ?: source
            if (!latest.exists()) {
                record
            } else {
                runCatching { mediaPublisher.publish(latest, folderSettings.value, record.url) }
                val updated = record.copy(
                    fileName = latest.name,
                    finalFilePath = latest.absolutePath,
                    downloadedBytes = latest.length(),
                    totalBytes = latest.length(),
                    updatedAtMs = System.currentTimeMillis(),
                )
                try {
                    store.complete(updated)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                }
                updated
            }
        },
    )

    fun setFolderSettings(settings: FolderSettings) {
        folderSettings.value = settings
        prefs.edit().putString("folder_settings", settings.encode()).apply()
    }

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
