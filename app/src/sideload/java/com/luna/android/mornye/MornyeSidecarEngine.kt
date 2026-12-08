package com.luna.android.mornye

import android.content.Context
import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

internal class MornyeSidecarEngine(
    private val context: Context,
    private val onInboundLinkRequest: suspend (op: String, method: String, argsJson: String) -> Pair<Int, String> = { _, _, _ ->
        404 to """{"error":"not_found"}"""
    },
) : MornyeEngine {
    override val isSupported: Boolean = MornyeSidecarSession.isBinaryAvailable(context)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _engineState = MutableStateFlow(
        if (isSupported) MornyeEngineState.IDLE else MornyeEngineState.UNAVAILABLE,
    )
    override val engineState: StateFlow<MornyeEngineState> = _engineState.asStateFlow()

    private val sessionMutex = Mutex()
    private val verificationMutex = Mutex()
    private var session: MornyeSidecarSession? = null
    private var activeRefs = 0
    private var linkRunning = false
    private var idleShutdownJob: Job? = null

    private val _pendingVerification = MutableStateFlow<MornyeVerificationChallenge?>(null)
    override val pendingVerification: StateFlow<MornyeVerificationChallenge?> = _pendingVerification.asStateFlow()
    private val verificationStateLock = Any()
    private var verificationDeferred: CompletableDeferred<String?>? = null

    private data class SpeedState(
        var lastBytes: Long = 0L,
        var lastTimeNs: Long = System.nanoTime(),
        var smoothedBytesPerSec: Long = 0L,
    )

    private val progressCallbacks = ConcurrentHashMap<String, (MornyeProgressUpdate) -> Unit>()
    private val progressSpeeds = ConcurrentHashMap<String, SpeedState>()

    override fun submitVerificationGrant(expectedState: String, grant: String?) {
        synchronized(verificationStateLock) {
            if (expectedState.isNotBlank() && _pendingVerification.value?.expectedState == expectedState) {
                verificationDeferred?.complete(grant)
            }
        }
    }

    private suspend fun <T> withSession(block: suspend (MornyeSidecarSession) -> T): T {
        val active = acquireSession()
        return try {
            block(active)
        } finally {
            releaseSession(active)
        }
    }

    private suspend fun acquireSession(): MornyeSidecarSession = sessionMutex.withLock {
        idleShutdownJob?.cancel()
        idleShutdownJob = null
        val existing = session
        if (existing != null && existing.isAlive) {
            activeRefs++
            _engineState.value = MornyeEngineState.ACTIVE
            return@withLock existing
        }
        val started = MornyeSidecarSession.start(
            context = context,
            scope = scope,
            onProgressEvent = ::handleProgressEvent,
            onInboundCall = ::handleInboundEvent,
        ).getOrThrow()
        session = started
        activeRefs++
        _engineState.value = MornyeEngineState.ACTIVE
        started
    }

    private suspend fun releaseSession(released: MornyeSidecarSession) {
        sessionMutex.withLock {
            if (activeRefs > 0) activeRefs--
            if (activeRefs == 0 && !linkRunning && session === released) {
                idleShutdownJob?.cancel()
                idleShutdownJob = scope.launch {
                    delay(60_000L)
                    sessionMutex.withLock {
                        if (activeRefs == 0 && !linkRunning) {
                            session?.close()
                            session = null
                            _engineState.value = if (isSupported) MornyeEngineState.IDLE else MornyeEngineState.UNAVAILABLE
                        }
                    }
                }
            }
        }
    }

    override fun releaseIfIdle() {
        scope.launch {
            sessionMutex.withLock {
                if (activeRefs == 0 && !linkRunning) {
                    idleShutdownJob?.cancel()
                    idleShutdownJob = null
                    session?.close()
                    session = null
                    _engineState.value = if (isSupported) MornyeEngineState.IDLE else MornyeEngineState.UNAVAILABLE
                }
            }
        }
    }

    private fun handleProgressEvent(payload: JSONObject) {
        val items = payload.optJSONObject("items") ?: return
        val nowNs = System.nanoTime()
        for ((itemId, callback) in progressCallbacks) {
            val itemObj = items.optJSONObject(itemId) ?: continue
            val rawProgress = itemObj.optDouble("progress", Double.NaN)
            val received = itemObj.optLong("bytes_received", -1L).coerceAtLeast(0L)
            val total = itemObj.optLong("bytes_total", -1L).let { if (it > 0L) it else -1L }
            val percent = normalizeMornyePercent(rawProgress, received, total)
            val speedMbps = itemObj.optDouble("speed_mbps", 0.0)
            var speedBytesPerSec = if (speedMbps.isFinite() && speedMbps > 0.0) {
                (speedMbps * 1_000_000.0).toLong()
            } else {
                0L
            }
            if (speedBytesPerSec <= 0L && received > 0L) {
                val state = progressSpeeds.getOrPut(itemId) { SpeedState(received, nowNs, 0L) }
                val elapsedNs = nowNs - state.lastTimeNs
                val deltaBytes = received - state.lastBytes
                if (deltaBytes > 0L && elapsedNs >= 150_000_000L) {
                    val instant = (deltaBytes.toDouble() / (elapsedNs / 1_000_000_000.0)).toLong()
                    state.smoothedBytesPerSec = if (state.smoothedBytesPerSec <= 0L) {
                        instant
                    } else {
                        ((state.smoothedBytesPerSec * 0.65) + (instant * 0.35)).toLong()
                    }
                    state.lastBytes = received
                    state.lastTimeNs = nowNs
                } else if (deltaBytes <= 0L && elapsedNs >= 2_000_000_000L) {
                    state.smoothedBytesPerSec = 0L
                }
                speedBytesPerSec = state.smoothedBytesPerSec
            }
            callback(
                MornyeProgressUpdate(
                    percent = percent,
                    bytesReceived = received,
                    bytesTotal = total,
                    speedBytesPerSec = speedBytesPerSec,
                ),
            )
        }
    }

    private fun handleInboundEvent(method: String, args: JSONObject?) {
        if (method != "linkRequest" || args == null) return
        val requestId = args.optString("requestId", "")
        if (requestId.isEmpty()) return
        val op = args.optString("op", "")
        val httpMethod = args.optString("_method", "GET")
        scope.launch {
            val (status, bodyJson) = runCatching {
                onInboundLinkRequest(op, httpMethod, args.toString())
            }.getOrElse { 500 to """{"error":"internal_error"}""" }
            val replyPayload = JSONObject().apply {
                put("requestId", requestId)
                if (status in 200..299) {
                    put("result", runCatching { JSONObject(bodyJson) }.getOrDefault(bodyJson))
                } else {
                    put("error", JSONObject().apply {
                        put("code", if (status == 404) "not_found" else "error")
                        put("message", bodyJson)
                    })
                }
            }
            val current = sessionMutex.withLock { session }
            current?.call("linkReply", replyPayload, timeoutMs = 15_000L)
        }
    }

    override suspend fun find(queryOrUrl: String): MornyeFindResult = withContext(Dispatchers.IO) {
        val trimmed = queryOrUrl.trim()
        if (trimmed.isEmpty()) return@withContext MornyeFindResult("", emptyList(), "Enter a link or search query.")
        runCatching {
            withSession { s ->
                val isUrl = trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true)
                if (isUrl) {
                    val reply = s.call("handleURLWithExtension", JSONObject().put("url", trimmed), timeoutMs = 45_000L)
                    if (!reply.ok) return@withSession MornyeFindResult("", emptyList(), reply.errorMessage())
                    val obj = reply.unwrapValue() as? JSONObject
                        ?: return@withSession MornyeFindResult("", emptyList(), "This link is not supported by your extensions.")
                    val src = obj.optString("extension_id", "")
                    val title = obj.optString("name", "")
                    val tracks = mutableListOf<MornyeTrack>()
                    val many = obj.optJSONArray("tracks")
                    if (many != null) {
                        for (i in 0 until many.length()) {
                            many.optJSONObject(i)?.let { parseTrackObject(it, src) }?.let(tracks::add)
                        }
                    } else {
                        obj.optJSONObject("track")?.let { parseTrackObject(it, src) }?.let(tracks::add)
                    }
                    val err = if (tracks.isEmpty()) "No playable tracks found at this link." else null
                    MornyeFindResult(title, tracks, err)
                } else {
                    val args = JSONObject().apply {
                        put("query", trimmed)
                        put("limit", 20)
                        put("include_extensions", true)
                    }
                    val reply = s.call("searchTracksWithMetadataProviders", args, timeoutMs = 45_000L)
                    if (!reply.ok) return@withSession MornyeFindResult("", emptyList(), reply.errorMessage())
                    val arr = reply.unwrapValue() as? JSONArray
                        ?: return@withSession MornyeFindResult("", emptyList(), "Nothing found.")
                    val tracks = (0 until arr.length()).mapNotNull { idx ->
                        arr.optJSONObject(idx)?.let { parseTrackObject(it) }
                    }
                    val err = if (tracks.isEmpty()) "Nothing found." else null
                    MornyeFindResult("Search Results", tracks, err)
                }
            }
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            MornyeFindResult("", emptyList(), error.message ?: "Search failed.")
        }
    }

    override suspend fun getInstalledExtensions(): Result<List<MornyeExtension>> = withContext(Dispatchers.IO) {
        runCatching {
            withSession { s ->
                val reply = s.call("getInstalledExtensions", null, timeoutMs = 20_000L)
                if (!reply.ok) error(reply.errorMessage())
                parseExtensionList(reply.unwrapValue() as? JSONArray)
            }
        }
    }

    override suspend fun installExtensionFromFile(file: File): Result<MornyeExtension> = withContext(Dispatchers.IO) {
        runCatching {
            withSession { s ->
                val reply = s.call("loadExtensionFromPath", JSONObject().put("file_path", file.absolutePath), timeoutMs = 30_000L)
                if (!reply.ok) error(reply.errorMessage())
                val obj = reply.unwrapValue() as? JSONObject ?: error("Invalid extension response.")
                parseExtensionList(JSONArray().put(obj)).firstOrNull() ?: error("Extension could not be parsed.")
            }
        }
    }

    override suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            withSession { s ->
                val args = JSONObject().put("extension_id", extensionId).put("enabled", enabled)
                val reply = s.call("setExtensionEnabled", args, timeoutMs = 15_000L)
                if (!reply.ok) error(reply.errorMessage())
            }
        }
    }

    override suspend fun removeExtension(extensionId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            withSession { s ->
                val reply = s.call("removeExtension", JSONObject().put("extension_id", extensionId), timeoutMs = 15_000L)
                if (!reply.ok) error(reply.errorMessage())
            }
        }
    }

    override suspend fun setProviderPriority(priorityIds: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            withSession { s ->
                val json = JSONArray(priorityIds).toString()
                val reply = s.call("setProviderPriority", JSONObject().put("priority", json), timeoutMs = 15_000L)
                if (!reply.ok) error(reply.errorMessage())
            }
        }
    }

    override suspend fun setFallbackExtensionIds(allowedIds: List<String>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            withSession { s ->
                val raw = if (allowedIds.isEmpty()) "" else JSONArray(allowedIds).toString()
                val reply = s.call("setDownloadFallbackExtensionIds", JSONObject().put("extension_ids", raw), timeoutMs = 15_000L)
                if (!reply.ok) error(reply.errorMessage())
            }
        }
    }

    override suspend fun openRepository(registryUrl: String): Result<Pair<String, List<MornyeRepoExtension>>> = withContext(Dispatchers.IO) {
        runCatching {
            withSession { s ->
                val resolve = s.call("resolveRepoRegistryUrl", JSONObject().put("registry_url", registryUrl.trim()), timeoutMs = 20_000L)
                if (!resolve.ok) error(resolve.errorMessage())
                val resolved = (resolve.unwrapValue() as? String)?.takeIf { it.isNotBlank() }
                    ?: error("This URL is not a valid extension repository.")
                val setUrls = s.call("setRepoRegistryUrls", JSONObject().put("registry_urls", JSONArray().put(resolved)), timeoutMs = 15_000L)
                if (!setUrls.ok) error(setUrls.errorMessage())
                val catReply = s.call("getRepoCatalog", JSONObject().put("force_refresh", true), timeoutMs = 60_000L)
                if (!catReply.ok) error(catReply.errorMessage())
                val cat = catReply.unwrapValue() as? JSONObject ?: error("Empty repository catalog.")
                val extArr = cat.optJSONArray("extensions") ?: JSONArray()
                val items = (0 until extArr.length()).mapNotNull { idx ->
                    val o = extArr.optJSONObject(idx) ?: return@mapNotNull null
                    val id = o.optString("id", "").trim()
                    if (id.isEmpty()) return@mapNotNull null
                    MornyeRepoExtension(
                        id = id,
                        name = o.optString("name", id),
                        displayName = o.optString("display_name", ""),
                        version = o.optString("version", ""),
                        description = o.optString("description", ""),
                        isInstalled = o.optBoolean("is_installed", false),
                        hasUpdate = o.optBoolean("has_update", false),
                    )
                }
                resolved to items
            }
        }
    }

    override suspend fun installOrUpdateRepoExtension(
        extensionId: String,
        registryUrl: String,
        isUpdate: Boolean,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            withSession { s ->
                val tempDir = File(context.cacheDir, "mornye-repo-dl").apply { mkdirs() }
                val dlArgs = JSONObject().apply {
                    put("extension_id", extensionId)
                    put("dest_dir", tempDir.absolutePath)
                    put("registry_url", registryUrl)
                }
                val dlReply = s.call("downloadRepoExtension", dlArgs, timeoutMs = 60_000L)
                if (!dlReply.ok) error(dlReply.errorMessage())
                val downloadedPath = (dlReply.unwrapValue() as? String)?.takeIf { it.isNotBlank() }
                    ?: error("Downloaded extension file path missing.")
                val downloadedFile = File(downloadedPath)
                if (!isInsideDirectory(downloadedFile, tempDir)) {
                    error("Extension download escaped staging folder.")
                }
                try {
                    val method = if (isUpdate) "upgradeExtension" else "loadExtensionFromPath"
                    val installReply = s.call(method, JSONObject().put("file_path", downloadedFile.absolutePath), timeoutMs = 30_000L)
                    if (!installReply.ok) error(installReply.errorMessage())
                    if (isUpdate) "Updated $extensionId" else "Installed $extensionId"
                } finally {
                    runCatching { downloadedFile.delete() }
                }
            }
        }
    }

    override suspend fun downloadTrack(
        track: MornyeTrack,
        options: MornyeDownloadOptions,
        itemId: String,
        stagingDir: File,
        priorityOrder: List<String>,
        fallbackDisabled: List<String>,
        onProgress: (MornyeProgressUpdate) -> Unit,
    ): Result<MornyeDownloadOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            stagingDir.mkdirs()
            withSession { s ->
                val installed = parseExtensionList(
                    s.call("getInstalledExtensions", null, timeoutMs = 20_000L).unwrapValue() as? JSONArray,
                )
                val providers = orderProviders(
                    installed = installed,
                    selectedProviderId = options.providerId,
                    allowProviderFallback = options.providerFallback,
                    priorityOrder = priorityOrder,
                    fallbackDisabled = fallbackDisabled,
                )
                if (providers.isEmpty()) {
                    error("No enabled download provider installed. Add one in Extensions.")
                }

                val defaultQuality = options.quality.isBlank()
                val requestedWasLossless = defaultQuality || isLosslessQuality(providers.first(), options.quality)
                var lastError = "Download failed."

                for (provider in providers) {
                    val qualities = buildQualityChain(
                        provider = provider,
                        requestedQuality = options.quality,
                        allowFallback = options.qualityFallback,
                        defaultQuality = defaultQuality,
                        requestedWasLossless = requestedWasLossless,
                    )
                    for (quality in qualities) {
                        val subId = "$itemId-${UUID.randomUUID().toString().take(8)}"
                        val attemptDir = File(stagingDir, ".stage-$subId").apply { mkdirs() }
                        progressCallbacks[subId] = onProgress
                        runCatching { s.call("initItemProgress", JSONObject().put("item_id", subId), timeoutMs = 5_000L) }
                        try {
                            val requireFlac = isLosslessQuality(provider, quality) && !quality.equals("ALAC", ignoreCase = true)
                            val reqJson = buildDownloadRequestJson(
                                track = track,
                                itemId = subId,
                                outputDir = attemptDir,
                                service = provider.id,
                                quality = quality,
                                options = options,
                                requireFlac = requireFlac,
                            )
                            val (reply, verificationError) = downloadWithVerification(s, reqJson, provider.id)
                            if (verificationError != null) {
                                error(verificationError)
                            }
                            if (reply.ok) {
                                val resObj = reply.unwrapValue() as? JSONObject
                                if (resObj == null) {
                                    lastError = "The music engine gave no result."
                                } else if (!resObj.optBoolean("success", false)) {
                                    lastError = resObj.optString("error", "")
                                        .ifBlank { resObj.optString("message", "") }
                                        .ifBlank { "The track could not be downloaded." }
                                } else {
                                    val filePath = resObj.optString("file_path", "")
                                    var outFile = File(filePath)
                                    val convertContainer = resObj.optBoolean("requires_container_conversion", false)
                                    Log.d("MornyeAudio", "file_path extension=${outFile.extension.take(12)} " +
                                        "audio_codec=${resObj.optString("audio_codec").take(24)} " +
                                        "requires_container_conversion=$convertContainer " +
                                        "quality=${resObj.optString("quality", quality).take(32)}")
                                    if (filePath.isNotEmpty() && isInsideDirectory(outFile, attemptDir) && outFile.isFile && outFile.length() > 0L) {
                                        if (!resObj.isNull("decryption") ||
                                            (!resObj.isNull("decryption_key") && resObj.optString("decryption_key").isNotBlank())
                                        ) {
                                            lastError = "${provider.label} returned encrypted audio."
                                            continue
                                        }
                                        if ((requireFlac || convertContainer) &&
                                            !(outFile.extension.equals("flac", ignoreCase = true) && isNativeMornyeFlac(outFile))
                                        ) {
                                            val conversionDir = Files.createTempDirectory(attemptDir.toPath(), "converted-").toFile()
                                            val converted = File(conversionDir, "${outFile.nameWithoutExtension}.flac")
                                            if (!runInterruptible { convertToFlac(context, outFile, converted) }) {
                                                lastError = "${provider.label} did not return playable FLAC audio."
                                                continue
                                            }
                                            outFile = converted
                                        }
                                        val promoted = File(stagingDir, outFile.name)
                                        if (outFile.renameTo(promoted) || runCatching { outFile.copyTo(promoted, overwrite = true); outFile.delete() }.isSuccess) {
                                            return@withSession MornyeDownloadOutcome(
                                                file = promoted,
                                                qualityUsed = quality,
                                                providerUsed = provider.label,
                                            )
                                        }
                                        lastError = "Failed to stage downloaded audio file."
                                    } else {
                                        lastError = "Output file missing or outside staging directory."
                                    }
                                }
                            } else {
                                lastError = reply.errorMessage()
                            }
                        } catch (cancelled: CancellationException) {
                            runCatching { s.call("cancelDownload", JSONObject().put("item_id", subId), timeoutMs = 5_000L) }
                            throw cancelled
                        } finally {
                            progressCallbacks.remove(subId)
                            progressSpeeds.remove(subId)
                            runCatching { s.call("clearItemProgress", JSONObject().put("item_id", subId), timeoutMs = 5_000L) }
                            cleanStaging(attemptDir)
                            runCatching { attemptDir.deleteRecursively() }
                        }
                    }
                }
                error(lastError)
            }
        }
    }

    private suspend fun downloadWithVerification(
        s: MornyeSidecarSession,
        reqJson: String,
        serviceId: String,
    ): Pair<SidecarReply, String?> {
        var reply = s.call("downloadByStrategy", reqJson, timeoutMs = 600_000L)
        val firstObj = reply.unwrapValue() as? JSONObject
        if (!reply.ok || firstObj?.optString("error_type", "") != "verification_required") {
            return reply to null
        }

        val extId = firstObj.optString("service", "").ifBlank { serviceId }
        verificationMutex.withLock {
            val pendingReply = s.call("getExtensionPendingAuth", JSONObject().put("extension_id", extId), timeoutMs = 30_000L)
            val pending = pendingReply.unwrapValue() as? JSONObject
            val authUrl = pending?.optString("auth_url", "").orEmpty()
            val callbackUrl = pending?.optString("callback_url", "").orEmpty()
            val pendingExtId = pending?.optString("extension_id", "").orEmpty()
            val expectedState = parseVerificationCallbackField(callbackUrl, "state")

            if (!isValidVerificationAuthUrl(authUrl) || pendingExtId != extId || expectedState.isEmpty()) {
                return reply to "Verification required, but verification link is unavailable. Retry again."
            }

            val deferred = CompletableDeferred<String?>()
            synchronized(verificationStateLock) {
                verificationDeferred = deferred
                _pendingVerification.value = MornyeVerificationChallenge(
                    extensionId = extId,
                    authUrl = authUrl,
                    expectedState = expectedState,
                )
            }

            val grant = try {
                withTimeoutOrNull(180_000L) { deferred.await() }
            } finally {
                synchronized(verificationStateLock) {
                    if (verificationDeferred === deferred) verificationDeferred = null
                    if (_pendingVerification.value?.expectedState == expectedState) {
                        _pendingVerification.value = null
                    }
                }
            }

            if (grant.isNullOrBlank()) {
                return reply to "Verification was not completed. Retry to verify again."
            }

            val grantReply = s.call(
                "completeExtensionSessionGrant",
                JSONObject().put("extension_id", extId).put("grant", grant),
                timeoutMs = 30_000L,
            )
            val accepted = grantReply.ok && (grantReply.unwrapValue() == true || grantReply.unwrapValue() == "true")
            if (!accepted) {
                return reply to "The source rejected verification. Retry to verify again."
            }
        }

        reply = s.call("downloadByStrategy", reqJson, timeoutMs = 600_000L)
        val retryObj = reply.unwrapValue() as? JSONObject
        if (retryObj?.optString("error_type", "") == "verification_required") {
            return reply to "The source still requires verification. Retry to verify again."
        }
        return reply to null
    }

    override suspend fun cancelDownload(itemId: String) {
        val current = sessionMutex.withLock { session } ?: return
        for (key in progressCallbacks.keys) {
            if (key == itemId || key.startsWith("$itemId-")) {
                runCatching { current.call("cancelDownload", JSONObject().put("item_id", key), timeoutMs = 5_000L) }
            }
        }
    }

    override suspend fun startLink(deviceName: String): Result<MornyeLinkStatus> = withContext(Dispatchers.IO) {
        runCatching {
            withSession { s ->
                val args = JSONObject().apply {
                    put("name", deviceName)
                    put("platform", "android")
                    put("features", JSONArray().put("downloads"))
                    put("advertise", true)
                }
                val reply = s.call("linkStart", args, timeoutMs = 15_000L)
                if (!reply.ok) error(reply.errorMessage())
                sessionMutex.withLock { linkRunning = true }
                val obj = reply.unwrapValue() as? JSONObject ?: JSONObject()
                MornyeLinkStatus(
                    running = true,
                    port = obj.optInt("port", 0),
                    name = obj.optString("name", deviceName),
                    addresses = obj.optJSONArray("addresses")?.let { arr ->
                        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
                    } ?: emptyList(),
                )
            }
        }
    }

    override suspend fun stopLink(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val current = sessionMutex.withLock { session }
            if (current != null && current.isAlive) {
                val reply = current.call("linkStop", null, timeoutMs = 10_000L)
                if (!reply.ok) error(reply.errorMessage())
            }
            sessionMutex.withLock { linkRunning = false }
            releaseIfIdle()
        }
    }

    override suspend fun getLinkStatus(): Result<MornyeLinkStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val current = sessionMutex.withLock { session } ?: return@runCatching MornyeLinkStatus(running = false)
            val reply = current.call("linkStatus", null, timeoutMs = 10_000L)
            if (!reply.ok) error(reply.errorMessage())
            val obj = reply.unwrapValue() as? JSONObject ?: JSONObject()
            MornyeLinkStatus(
                running = obj.optBoolean("running", false),
                port = obj.optInt("port", 0),
                name = obj.optString("name", ""),
            )
        }
    }

    override suspend fun beginPairing(): Result<MornyePairingInfo> = withContext(Dispatchers.IO) {
        runCatching {
            withSession { s ->
                val reply = s.call("linkBeginPairing", null, timeoutMs = 10_000L)
                if (!reply.ok) error(reply.errorMessage())
                val obj = reply.unwrapValue() as? JSONObject ?: error("Invalid pairing response.")
                MornyePairingInfo(
                    pin = obj.optString("pin", ""),
                    expiresMs = obj.optLong("expiresMs", 0L),
                    fingerprint = obj.optString("fingerprint", ""),
                )
            }
        }
    }

    override suspend fun endPairing(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val current = sessionMutex.withLock { session } ?: return@runCatching Unit
            val reply = current.call("linkEndPairing", null, timeoutMs = 10_000L)
            if (!reply.ok) error(reply.errorMessage())
        }
    }

    override suspend fun getLinkDevices(): Result<List<MornyeLinkDevice>> = withContext(Dispatchers.IO) {
        runCatching {
            val current = sessionMutex.withLock { session } ?: return@runCatching emptyList()
            val reply = current.call("linkDevices", null, timeoutMs = 10_000L)
            if (!reply.ok) error(reply.errorMessage())
            val arr = reply.unwrapValue() as? JSONArray ?: JSONArray()
            (0 until arr.length()).mapNotNull { idx ->
                val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                MornyeLinkDevice(
                    deviceId = o.optString("deviceId", ""),
                    name = o.optString("name", "Desktop"),
                    address = o.optString("address", ""),
                    connected = o.optBoolean("connected", false),
                )
            }
        }
    }

    override suspend fun revokeLinkDevice(deviceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            withSession { s ->
                val reply = s.call("linkRevoke", JSONObject().put("deviceId", deviceId), timeoutMs = 10_000L)
                if (!reply.ok) error(reply.errorMessage())
            }
        }
    }

    private fun cleanStaging(dir: File) {
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { f ->
            if (f.isFile && isStagingFileName(f.name)) {
                runCatching { f.delete() }
            }
        }
    }

    internal fun convertToFlac(context: Context, input: File, output: File): Boolean {
        val (ffmpegPath, ffprobePath, extraLibraryPath) = MornyeSidecarSession.resolveFfmpegPaths(context)
        Log.d("MornyeAudio", "ffmpeg=$ffmpegPath ffprobe=$ffprobePath")
        if (ffmpegPath.isBlank() || ffprobePath.isBlank()) return false
        val libraryPath = listOfNotNull(
            context.applicationInfo.nativeLibraryDir,
            extraLibraryPath,
            System.getenv("LD_LIBRARY_PATH"),
        ).joinToString(":")

        fun runTool(path: String, vararg args: String): String? {
            val proc = try {
                ProcessBuilder(listOf(path) + args).apply {
                    environment()["LD_LIBRARY_PATH"] = libraryPath
                    redirectErrorStream(true)
                }.start()
            } catch (e: IOException) {
                Log.w("MornyeAudio", "Could not start $path", e)
                return null
            }
            val tail = StringBuffer()
            val drainThread = Thread({
                runCatching {
                    val buffer = CharArray(1024)
                    proc.inputStream.bufferedReader().use { reader ->
                        var count = reader.read(buffer)
                        while (count != -1) {
                            synchronized(tail) {
                                tail.append(buffer, 0, count)
                                if (tail.length > 4096) tail.delete(0, tail.length - 4096)
                            }
                            count = reader.read(buffer)
                        }
                    }
                }
            }, "mornye-ffmpeg-drain").apply {
                isDaemon = true
                start()
            }
            try {
                if (!proc.waitFor(45, TimeUnit.SECONDS)) {
                    Log.w("MornyeAudio", "${File(path).name} timed out")
                    return null
                }
                drainThread.join(1000)
                val message = tail.toString().trim()
                if (proc.exitValue() == 0) return message
                val redacted = message.replace(input.absolutePath, "<input>").replace(output.absolutePath, "<output>")
                Log.w("MornyeAudio", "${File(path).name} exited ${proc.exitValue()}: $redacted")
                return null
            } finally {
                if (proc.isAlive) proc.destroyForcibly()
            }
        }

        val codec = runTool(
            ffprobePath, "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=codec_name",
            "-of", "default=noprint_wrappers=1:nokey=1", input.absolutePath,
        )
        if (codec != "flac" && codec != "alac") return false

        fun writeFlac(vararg audioArgs: String): Boolean = runTool(
            ffmpegPath, "-nostdin", "-v", "error", "-xerror", "-err_detect", "crccheck+explode",
            "-y", "-i", input.absolutePath, "-map", "0:a:0", "-map", "0:v:disp:attached_pic?",
            "-c:v", "copy", "-map_metadata", "0", *audioArgs, "-f", "flac", output.absolutePath,
        ) != null && isNativeMornyeFlac(output)

        if (codec == "flac" && writeFlac("-c:a", "copy")) {
            val validated = runTool(
                ffmpegPath, "-nostdin", "-v", "error", "-xerror", "-err_detect", "crccheck+explode",
                "-i", output.absolutePath, "-map", "0:a:0", "-f", "null", "-",
            ) != null
            if (validated) return true
        }
        return writeFlac("-c:a", "flac", "-compression_level", "8")
    }
}
