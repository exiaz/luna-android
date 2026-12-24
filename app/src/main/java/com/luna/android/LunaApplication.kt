package com.luna.android

import android.app.Application
import android.content.Context
import android.os.Environment
import android.webkit.CookieManager
import com.luna.android.advanced.AdvancedEngine
import com.luna.android.advanced.AdvancedEngineProvider
import com.luna.android.advanced.AdvancedQuality
import com.luna.android.data.db.LunaDatabase
import com.luna.android.engine.RoomDownloadStore
import com.luna.android.engine.SegDownloadEngine
import com.luna.android.engine.TokenBucketRateLimiter
import com.luna.android.extractor.Tier1SocialExtractor
import com.luna.android.mornye.MornyeDownloadOptions
import com.luna.android.mornye.MornyeEngine
import com.luna.android.mornye.MornyeEngineProvider
import com.luna.android.mornye.MornyePreferences
import com.luna.android.mornye.MornyeTrack
import com.luna.android.service.DownloadForegroundService
import com.luna.android.service.DownloadQueueController
import com.luna.android.service.NetworkMonitor
import com.luna.android.storage.FolderSettings
import com.luna.android.storage.KeystoreSecretBox
import com.luna.android.storage.MediaPostProcessor
import com.luna.android.storage.MediaStoragePublisher
import com.luna.android.storage.PhotoDownloadFormat
import com.luna.android.storage.SessionVault
import com.luna.android.storage.SocialPlatform
import com.luna.android.storage.decodeSession
import com.luna.android.storage.encodeSession
import com.luna.android.storage.parseCookieHeader
import com.luna.android.storage.sharedContentUriOrNull
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient

// "api.x.com" and "x.com" share a key; "instagram.com" and "cdninstagram.com" do not.
internal fun siteKey(host: String): String =
    if (host.none { it.isLetter() }) host else host.split('.').takeLast(2).joinToString(".")

// Cookies are added for the first request only; OkHttp copies headers onto redirects, so drop
// the Cookie header whenever a redirect leaves the site the cookie was meant for.
internal val instagramRedirectGuard = Interceptor { chain ->
    val request = chain.request()
    val safeRequest = if (siteKey(chain.call().request().url.host) != siteKey(request.url.host)) {
        request.newBuilder().removeHeader("Cookie").build()
    } else {
        request
    }
    chain.proceed(safeRequest)
}

data class FinalizedFile(val file: File, val folder: String, val contentUri: String?)

private const val FALLBACK_USER_AGENT =
    "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

class AppContainer(private val context: Context) {
    private val webViewUserAgent: String? by lazy {
        runCatching { android.webkit.WebSettings.getDefaultUserAgent(context) }.getOrNull()?.takeIf { it.isNotBlank() }
    }
    private val prefs = context.getSharedPreferences("luna_prefs", Context.MODE_PRIVATE)
    val sessionVault: SessionVault = SessionVault(
        context.getSharedPreferences("luna_vault", Context.MODE_PRIVATE),
        KeystoreSecretBox(),
    )
    val signedInPlatforms: MutableStateFlow<Set<SocialPlatform>> = MutableStateFlow(emptySet())

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val request = chain.request()
            val builder = request.newBuilder()
            var attachedCookie = false
            val host = request.url.host.lowercase()
            if (request.header("Referer") == null) {
                when {
                    host.contains("fbcdn.net") || host.contains("cdninstagram.com") || host.contains("instagram.com") ->
                        builder.header("Referer", "https://www.instagram.com/")
                    host.contains("twimg.com") ->
                        builder.header("Referer", "https://x.com/")
                    host.contains("tiktokcdn") ->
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
                val cookie = cookieFor(request.url.toString(), request.url)
                if (cookie != null) {
                    builder.header("Cookie", cookie)
                    attachedCookie = true
                }
            }
            if (request.header("User-Agent") == null) {
                // Cookies come from the WebView, so send its User-Agent with them to match the session.
                builder.header("User-Agent", if (attachedCookie) webViewUserAgent ?: FALLBACK_USER_AGENT else FALLBACK_USER_AGENT)
            }
            chain.proceed(builder.build())
        }
        .addNetworkInterceptor(instagramRedirectGuard)
        .build()
    val database: LunaDatabase = LunaDatabase.getInstance(context)
    val store: RoomDownloadStore = RoomDownloadStore(database.downloadDao())
    val rateLimiter: TokenBucketRateLimiter = TokenBucketRateLimiter()
    val engine: SegDownloadEngine = SegDownloadEngine(okHttpClient, store, rateLimiter = rateLimiter)
    val advancedEngine: AdvancedEngine = AdvancedEngineProvider.create(context)
    val advancedEngineEnabled: MutableStateFlow<Boolean> = MutableStateFlow(prefs.getBoolean("advanced_engine", false))
    val advancedQuality = MutableStateFlow(AdvancedQuality.fromName(prefs.getString("advanced_quality", null)))
    val advancedAllowPlaylist = MutableStateFlow(prefs.getBoolean("advanced_allow_playlist", false))
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val mornyePreferences: MornyePreferences = MornyePreferences(prefs)
    private val mornyeJobs = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()
    private val mornyeSaveLock = Any()
    val mornyeEngine: MornyeEngine = MornyeEngineProvider.create(context) { op, method, argsJson ->
        handleMornyeLinkRequest(op, method, argsJson)
    }
    val networkMonitor: NetworkMonitor = NetworkMonitor(context)
    val extractorClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .addNetworkInterceptor(instagramRedirectGuard)
        .build()
    val socialExtractor: Tier1SocialExtractor = Tier1SocialExtractor(
        client = extractorClient,
        cookieProvider = ::cookieForUrl,
        probeSizes = true,
    )
    val mediaPublisher: MediaStoragePublisher = MediaStoragePublisher(context)
    val mediaPostProcessor: MediaPostProcessor = MediaPostProcessor()
    val speedLimitEnabled = MutableStateFlow(prefs.getBoolean("speed_limit_enabled", false))
    val speedLimitMbps = MutableStateFlow(prefs.getInt("speed_limit_mbps", 5).coerceIn(1, 50))
    val wifiOnly = MutableStateFlow(prefs.getBoolean("wifi_only", true))
    val dynamicIslandEnabled = MutableStateFlow(prefs.getBoolean("dynamic_island_enabled", true))
    val liveNotificationEnabled = MutableStateFlow(prefs.getBoolean("live_notification_enabled", true))
    val batteryHintDismissed = MutableStateFlow(prefs.getBoolean("battery_hint_dismissed", false))
    val maxParallelDownloads = MutableStateFlow(prefs.getInt("max_parallel_downloads", 3).coerceIn(1, 5))
    val segmentsPerFile = MutableStateFlow(prefs.getInt("segments_per_file", 8).coerceIn(1, 16))
    val backgroundClipboardMonitor = MutableStateFlow(prefs.getBoolean("background_clipboard", false))
    val photoFormat: MutableStateFlow<PhotoDownloadFormat> = MutableStateFlow(
        // One-time reset: the old JPG default re-encoded WebP/PNG photos, so move everyone to ORIGINAL.
        if (prefs.getBoolean("photo_format_original_default", false)) {
            PhotoDownloadFormat.fromName(prefs.getString("photo_format", null))
        } else {
            prefs.edit().putString("photo_format", PhotoDownloadFormat.ORIGINAL.name)
                .putBoolean("photo_format_original_default", true).apply()
            PhotoDownloadFormat.ORIGINAL
        },
    )
    val folderSettings: MutableStateFlow<FolderSettings> = MutableStateFlow(
        FolderSettings.decode(prefs.getString("folder_settings", null)),
    )
    val downloadDir: File = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
    private val mornyeStagingRoot: File = File(context.cacheDir, "mornye-staging")

    val controller: DownloadQueueController = DownloadQueueController(
        engine = engine,
        store = store,
        scope = appScope,
        maxParallel = maxParallelDownloads.value,
        rateLimiter = rateLimiter,
        refreshMedia = socialExtractor::refreshMedia,
        onDownloadCompleted = { record ->
            val finalized = finalizeAndPublish(File(record.finalFilePath), record.source?.postUrl ?: record.url)
            val latest = finalized.file
            if (!latest.exists()) {
                record
            } else {
                val bytes = latest.length()
                val updated = record.copy(
                    fileName = latest.name,
                    finalFilePath = latest.absolutePath,
                    downloadedBytes = bytes,
                    totalBytes = bytes,
                    updatedAtMs = System.currentTimeMillis(),
                    publishedFolder = finalized.folder,
                    contentUri = finalized.contentUri,
                )
                try {
                    store.complete(updated)
                    if (updated.contentUri != null) runCatching { latest.delete() }
                    updated
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    updated.copy(contentUri = null)
                }
            }
        },
    )

    init {
        rateLimiter.setLimitBytesPerSec(if (speedLimitEnabled.value) speedLimitMbps.value * 1024L * 1024L else 0L)
        controller.setDefaultMaxSegments(segmentsPerFile.value)
        appScope.launch {
            advancedEngineEnabled.collect { prefs.edit().putBoolean("advanced_engine", it).apply() }
        }
        // Keystore and CookieManager work stays off the main thread and cannot crash startup.
        appScope.launch {
            // A transient Keystore failure leaves the vault entry intact; the next start retries.
            signedInPlatforms.value = SocialPlatform.entries.filter { platform ->
                runCatching { loadSession(platform)?.also { restoreSession(platform, it) } }.getOrNull() != null
            }.toSet()
        }
    }

    suspend fun finalizeAndPublish(file: File, sourceUrl: String): FinalizedFile {
        val processed = try {
            mediaPostProcessor.process(file, photoFormat.value)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        val latest = processed?.takeIf { it.exists() } ?: file
        if (!latest.exists()) return FinalizedFile(latest, context.getString(R.string.app_storage), null)
        val published = runCatching { mediaPublisher.publish(latest, folderSettings.value, sourceUrl) }.getOrNull()
        return FinalizedFile(
            latest,
            published?.relativeFolder ?: context.getString(R.string.app_storage),
            sharedContentUriOrNull(published?.uri?.toString()),
        )
    }

    /** Returns true when a valid session was found and stored. */
    fun onSocialLoginFinished(platform: SocialPlatform, cookiesByOrigin: Map<String, String>): Boolean {
        if (!platform.hasSession(cookiesByOrigin.values)) return false
        if (runCatching { sessionVault.save(platform.vaultKey, encodeSession(cookiesByOrigin)) }.isFailure) {
            // Don't leave a live WebView session that Luna cannot track or sign out of.
            signOut(platform)
            return false
        }
        runCatching { CookieManager.getInstance().flush() }
        signedInPlatforms.value = signedInPlatforms.value + platform
        return true
    }

    fun signOut(platform: SocialPlatform) {
        sessionVault.clear(platform.vaultKey)
        val remaining = signedInPlatforms.value - platform
        val cookies = CookieManager.getInstance()
        for (origin in platform.origins) {
            val host = origin.toHttpUrlOrNull()?.host ?: continue
            if (remaining.any { it.ownsHost(host) }) continue // e.g. Threads shares instagram.com with Instagram
            val names = cookies.getCookie(origin).orEmpty().split(';')
                .map { it.substringBefore('=').trim() }
                .filter { it.isNotEmpty() }
                .distinct()
            for (name in names) {
                val expired = "$name=; Max-Age=0; Path=/; Secure"
                cookies.setCookie(origin, expired)
                cookies.setCookie(origin, "$expired; Domain=.${siteKey(host)}")
            }
        }
        cookies.flush()
        signedInPlatforms.value = remaining
    }

    /** Null when nothing is saved. A permanently unreadable entry is cleared by the vault; a transient failure throws. */
    private fun loadSession(platform: SocialPlatform): Map<String, String>? =
        sessionVault.load(platform.vaultKey)?.let { decodeSession(it, platform.origins.first()) }

    fun cookieForUrl(url: String): String? = cookieFor(url, url.toHttpUrlOrNull())

    private fun cookieFor(url: String, parsedUrl: HttpUrl?): String? {
        if (parsedUrl?.isHttps != true) return null // never attach session cookies to cleartext requests
        val webCookie = runCatching { CookieManager.getInstance().getCookie(url) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
        if (webCookie != null) return webCookie
        // Vault fallback only for https requests to the platform's own hosts.
        if (parsedUrl?.isHttps != true) return null
        val key = siteKey(parsedUrl.host)
        for (platform in SocialPlatform.forHost(parsedUrl.host)) {
            val saved = runCatching { loadSession(platform) }.getOrNull() ?: continue
            saved.entries.firstOrNull { siteKey(it.key.toHttpUrlOrNull()?.host.orEmpty()) == key }
                ?.value?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    /** Puts the vault copy back into the WebView cookie jar when the jar lost it (e.g. cleared WebView data). */
    private fun restoreSession(platform: SocialPlatform, saved: Map<String, String>) {
        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        if (platform.hasSession(platform.origins.map { cookies.getCookie(it) })) return
        for ((origin, header) in saved) {
            val host = origin.toHttpUrlOrNull()?.host ?: continue
            for ((name, value) in parseCookieHeader(header)) {
                val httpOnly = if (name in platform.sessionCookieNames) "; HttpOnly" else ""
                cookies.setCookie(origin, "$name=$value; Domain=.${siteKey(host)}; Path=/; Secure$httpOnly")
            }
        }
        cookies.flush()
    }

    fun setAdvancedQuality(q: AdvancedQuality) {
        advancedQuality.value = q
        prefs.edit().putString("advanced_quality", q.name).apply()
    }

    fun setAdvancedAllowPlaylist(allow: Boolean) {
        advancedAllowPlaylist.value = allow
        prefs.edit().putBoolean("advanced_allow_playlist", allow).apply()
    }

    fun setWifiOnly(enabled: Boolean) {
        wifiOnly.value = enabled
        prefs.edit().putBoolean("wifi_only", enabled).apply()
    }

    fun setSpeedLimit(enabled: Boolean, mbps: Int = speedLimitMbps.value) {
        val coerced = mbps.coerceIn(1, 50)
        speedLimitEnabled.value = enabled
        speedLimitMbps.value = coerced
        prefs.edit().putBoolean("speed_limit_enabled", enabled).putInt("speed_limit_mbps", coerced).apply()
        controller.setSpeedLimitBytesPerSec(if (enabled) coerced * 1024L * 1024L else 0L)
    }

    fun setDynamicIslandEnabled(enabled: Boolean) {
        dynamicIslandEnabled.value = enabled
        prefs.edit().putBoolean("dynamic_island_enabled", enabled).apply()
    }

    fun dismissBatteryHint() {
        batteryHintDismissed.value = true
        prefs.edit().putBoolean("battery_hint_dismissed", true).apply()
    }

    fun setLiveNotificationEnabled(enabled: Boolean) {
        liveNotificationEnabled.value = enabled
        prefs.edit().putBoolean("live_notification_enabled", enabled).apply()
    }

    fun setMaxParallelDownloads(count: Int) {
        val coerced = count.coerceIn(1, 5)
        maxParallelDownloads.value = coerced
        prefs.edit().putInt("max_parallel_downloads", coerced).apply()
        controller.setMaxParallel(coerced)
    }

    fun setSegmentsPerFile(count: Int) {
        val coerced = count.coerceIn(1, 16)
        segmentsPerFile.value = coerced
        prefs.edit().putInt("segments_per_file", coerced).apply()
        controller.setDefaultMaxSegments(coerced)
    }

    fun setBackgroundClipboardMonitor(enabled: Boolean) {
        backgroundClipboardMonitor.value = enabled
        prefs.edit().putBoolean("background_clipboard", enabled).apply()
    }

    fun setFolderSettings(settings: FolderSettings) {
        folderSettings.value = settings
        prefs.edit().putString("folder_settings", settings.encode()).apply()
    }

    fun setPhotoFormat(format: PhotoDownloadFormat) {
        photoFormat.value = format
        prefs.edit().putString("photo_format", format.name).apply()
    }

    fun enqueueMornyeTracks(tracks: List<MornyeTrack>, options: MornyeDownloadOptions) {
        if (!mornyeEngine.isSupported || tracks.isEmpty()) return
        val stagingRoot = mornyeStagingRoot.apply { mkdirs() }
        for (track in tracks) {
            val url = "mornye://track/${track.id.ifBlank { java.util.UUID.randomUUID().toString() }}"
            val label = track.displayLabel.ifBlank { context.getString(R.string.track) }
            val itemId = controller.startExternal(url, label)
            val job = appScope.launch(start = CoroutineStart.LAZY) {
                val trackStage = File(stagingRoot, itemId).apply { mkdirs() }
                try {
                    val outcome = mornyeEngine.downloadTrack(
                        track = track,
                        options = options,
                        itemId = itemId,
                        stagingDir = trackStage,
                        priorityOrder = mornyePreferences.providerOrder.value,
                        fallbackDisabled = mornyePreferences.fallbackDisabled.value,
                        onProgress = { u ->
                            val etaSec = if (u.speedBytesPerSec > 0L && u.bytesTotal > u.bytesReceived) {
                                (u.bytesTotal - u.bytesReceived) / u.speedBytesPerSec
                            } else {
                                0L
                            }
                            controller.updateExternal(
                                id = itemId,
                                percent = u.percent,
                                etaSeconds = etaSec,
                                downloadedBytes = u.bytesReceived,
                                totalBytes = u.bytesTotal,
                                speedBytesPerSec = u.speedBytesPerSec,
                            )
                        },
                    ).getOrThrow()
                    val fileBytes = outcome.file.length()
                    val published = runCatching {
                        mediaPublisher.publish(outcome.file, folderSettings.value, url)
                    }.getOrNull()
                    val uri = sharedContentUriOrNull(published?.uri?.toString())
                    if (uri != null) {
                        val folder = published?.relativeFolder ?: "Music/Luna"
                        controller.completeExternal(itemId, outcome.file, folder, uri, fileBytes)
                    } else {
                        val savedDir = File(downloadDir, "mornye-saved").apply { mkdirs() }
                        val target = synchronized(mornyeSaveLock) {
                            val primary = File(savedDir, outcome.file.name)
                            val fallback = File(savedDir, "${itemId.take(8)}_${outcome.file.name}")
                            when {
                                primary.createNewFile() -> primary
                                fallback.createNewFile() -> fallback
                                else -> {
                                    var unique: File? = null
                                    for (attempt in 0 until 8) {
                                        val candidate = File(savedDir, "${java.util.UUID.randomUUID().toString().take(8)}_${outcome.file.name}")
                                        if (candidate.createNewFile()) {
                                            unique = candidate
                                            break
                                        }
                                    }
                                    checkNotNull(unique) { context.getString(R.string.audio_save_failed) }
                                }
                            }
                        }
                        val moved = runCatching {
                            outcome.file.copyTo(target, overwrite = true)
                            outcome.file.delete()
                            true
                        }.getOrDefault(false)
                        if (moved && target.isFile) {
                            controller.completeExternal(itemId, target, context.getString(R.string.app_storage), null, target.length())
                        } else {
                            runCatching { target.delete() }
                            controller.failExternal(itemId, context.getString(R.string.audio_save_failed))
                        }
                    }
                } catch (cancelled: CancellationException) {
                    controller.failExternal(itemId, context.getString(R.string.download_cancelled))
                } catch (error: Exception) {
                    controller.failExternal(itemId, error.message ?: context.getString(R.string.music_download_failed))
                } finally {
                    mornyeJobs.remove(itemId)
                    runCatching { trackStage.deleteRecursively() }
                }
            }
            mornyeJobs[itemId] = job
            job.start()
        }
        DownloadForegroundService.observeTransfers(context)
    }

    fun cancelMornyeItem(itemId: String) {
        val job = mornyeJobs.remove(itemId) ?: return
        job.cancel()
        appScope.launch { mornyeEngine.cancelDownload(itemId) }
    }

    private fun handleMornyeLinkRequest(op: String, method: String, argsJson: String): Pair<Int, String> {
        return when (op) {
            "downloads" -> {
                if (method.equals("POST", ignoreCase = true)) {
                    val body = runCatching { org.json.JSONObject(argsJson) }.getOrNull()
                    val url = body?.optString("url", "").orEmpty()
                    if (url.isNotBlank()) {
                        appScope.launch {
                            val res = mornyeEngine.find(url)
                            if (res.tracks.isNotEmpty()) {
                                enqueueMornyeTracks(res.tracks, mornyePreferences.currentOptions())
                            }
                        }
                        200 to """{"queued":true}"""
                    } else {
                        400 to """{"error":"missing_url"}"""
                    }
                } else {
                    val items = org.json.JSONArray()
                    controller.state.value.items.take(200).forEach { item ->
                        items.put(org.json.JSONObject().apply {
                            put("id", item.id)
                            put("title", item.fileName)
                            put("artist", "")
                            put("status", item.status.name.lowercase())
                            put("progress", item.externalProgress ?: 0f)
                        })
                    }
                    200 to org.json.JSONObject().put("items", items).toString()
                }
            }
            "state" -> 200 to """{"playing":false,"queue":[]}"""
            else -> 404 to """{"error":"not_found"}"""
        }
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
