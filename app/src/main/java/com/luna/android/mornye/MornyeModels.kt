package com.luna.android.mornye

import androidx.compose.runtime.Immutable
import java.io.DataInputStream
import java.io.File
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class MornyeEngineState {
    IDLE,
    ACTIVE,
    UNAVAILABLE,
}

@Immutable
data class MornyeQualityOption(
    val id: String,
    val label: String,
    val kind: String = "",
)

@Immutable
data class MornyeExtension(
    val id: String,
    val name: String,
    val displayName: String,
    val version: String,
    val enabled: Boolean,
    val hasDownloadProvider: Boolean,
    val hasMetadataProvider: Boolean,
    val status: String,
    val errorMessage: String,
    val qualityOptions: List<MornyeQualityOption> = emptyList(),
) {
    val label: String get() = displayName.ifBlank { name }.ifBlank { id }
    val canDownload: Boolean get() = enabled && hasDownloadProvider && status != "error"
}

@Immutable
data class MornyeRepoExtension(
    val id: String,
    val name: String,
    val displayName: String,
    val version: String,
    val description: String,
    val isInstalled: Boolean,
    val hasUpdate: Boolean,
) {
    val label: String get() = displayName.ifBlank { name }.ifBlank { id }
}

@Immutable
data class MornyeTrack(
    val id: String,
    val name: String,
    val artists: String,
    val albumName: String,
    val albumArtist: String = "",
    val coverUrl: String = "",
    val durationMs: Long = 0L,
    val source: String = "",
    val isrc: String = "",
    val releaseDate: String = "",
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val totalTracks: Int = 0,
    val totalDiscs: Int = 0,
    val explicit: Boolean = false,
    val rawJson: String = "{}",
) {
    val displayLabel: String get() = if (artists.isNotBlank()) "$artists - $name" else name

    val formattedDuration: String
        get() {
            if (durationMs <= 0L) return ""
            val totalSec = durationMs / 1000L
            val h = totalSec / 3600L
            val m = (totalSec % 3600L) / 60L
            val s = totalSec % 60L
            return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
        }
}

@Immutable
data class MornyeFindResult(
    val title: String,
    val tracks: List<MornyeTrack>,
    val error: String? = null,
)

@Immutable
data class MornyeDownloadOptions(
    val providerId: String = "",
    val quality: String = "HI_RES_LOSSLESS",
    val qualityFallback: Boolean = true,
    val providerFallback: Boolean = true,
    val embedMetadata: Boolean = true,
    val embedLyrics: Boolean = true,
)

@Immutable
data class MornyeLinkDevice(
    val deviceId: String,
    val name: String,
    val address: String = "",
    val connected: Boolean = false,
)

@Immutable
data class MornyePairingInfo(
    val pin: String,
    val expiresMs: Long,
    val fingerprint: String = "",
)

@Immutable
data class MornyeLinkStatus(
    val running: Boolean = false,
    val port: Int = 0,
    val name: String = "",
    val addresses: List<String> = emptyList(),
)

@Immutable
data class MornyeVerificationChallenge(
    val extensionId: String,
    val authUrl: String,
    val expectedState: String,
)

data class MornyeProgressUpdate(
    val percent: Float,
    val bytesReceived: Long = 0L,
    val bytesTotal: Long = 0L,
    val speedBytesPerSec: Long = 0L,
)

data class MornyeDownloadOutcome(
    val file: File,
    val qualityUsed: String,
    val providerUsed: String,
)

interface MornyeEngine {
    val isSupported: Boolean
    val engineState: StateFlow<MornyeEngineState>
    val pendingVerification: StateFlow<MornyeVerificationChallenge?>

    fun submitVerificationGrant(expectedState: String, grant: String?)
    suspend fun find(queryOrUrl: String): MornyeFindResult
    suspend fun getInstalledExtensions(): Result<List<MornyeExtension>>
    suspend fun installExtensionFromFile(file: File): Result<MornyeExtension>
    suspend fun setExtensionEnabled(extensionId: String, enabled: Boolean): Result<Unit>
    suspend fun removeExtension(extensionId: String): Result<Unit>
    suspend fun setProviderPriority(priorityIds: List<String>): Result<Unit>
    suspend fun setFallbackExtensionIds(allowedIds: List<String>): Result<Unit>
    suspend fun openRepository(registryUrl: String): Result<Pair<String, List<MornyeRepoExtension>>>
    suspend fun installOrUpdateRepoExtension(extensionId: String, registryUrl: String, isUpdate: Boolean): Result<String>
    suspend fun downloadTrack(
        track: MornyeTrack,
        options: MornyeDownloadOptions,
        itemId: String,
        stagingDir: File,
        priorityOrder: List<String>,
        fallbackDisabled: List<String>,
        onProgress: (MornyeProgressUpdate) -> Unit,
    ): Result<MornyeDownloadOutcome>
    suspend fun cancelDownload(itemId: String)

    suspend fun startLink(deviceName: String): Result<MornyeLinkStatus>
    suspend fun stopLink(): Result<Unit>
    suspend fun getLinkStatus(): Result<MornyeLinkStatus>
    suspend fun beginPairing(): Result<MornyePairingInfo>
    suspend fun endPairing(): Result<Unit>
    suspend fun getLinkDevices(): Result<List<MornyeLinkDevice>>
    suspend fun revokeLinkDevice(deviceId: String): Result<Unit>
    fun releaseIfIdle()
}

internal fun isLosslessQuality(provider: MornyeExtension?, qualityId: String): Boolean {
    val id = qualityId.trim().uppercase()
    if (id == "HI_RES_LOSSLESS" || id == "HI_RES" || id == "LOSSLESS") return true
    if (id.contains("FLAC") || id.contains("LOSSLESS")) return true
    val match = provider?.qualityOptions?.firstOrNull { it.id.trim().equals(id, ignoreCase = true) } ?: return false
    if (match.kind.trim().equals("lossless", ignoreCase = true)) return true
    val label = match.label.uppercase()
    return label.contains("FLAC") || label.contains("LOSSLESS")
}

internal fun qualityRank(option: MornyeQualityOption): Int {
    val id = option.id.trim().uppercase()
    val label = option.label.uppercase()
    val kind = option.kind.trim().lowercase()
    if (id == "HI_RES_LOSSLESS") return 300
    if (id == "HI_RES" || id.contains("HI_RES") || id.contains("HIRES")) return 250
    val lossless = kind == "lossless" || id.contains("FLAC") || id.contains("LOSSLESS") ||
        label.contains("FLAC") || label.contains("LOSSLESS")
    if (lossless && label.contains("24")) return 250
    if (id == "LOSSLESS") return 200
    if (lossless) return 150
    if (id.contains("HIGH") || id.contains("320") || label.contains("320")) return 60
    if (id.contains("MEDIUM") || id.contains("256") || id.contains("192") ||
        label.contains("256") || label.contains("192")
    ) return 40
    if (id.contains("LOW") || id.contains("128") || id.contains("96") ||
        label.contains("128") || label.contains("96")
    ) return 20
    return 10
}

internal fun orderProviders(
    installed: List<MornyeExtension>,
    selectedProviderId: String,
    allowProviderFallback: Boolean,
    priorityOrder: List<String>,
    fallbackDisabled: List<String>,
): List<MornyeExtension> {
    val downloadable = installed.filter { it.canDownload }
    val disabled = fallbackDisabled.map { it.lowercase() }.toSet()
    val orderMap = mutableMapOf<String, Int>()
    priorityOrder.forEachIndexed { idx, raw ->
        val id = raw.trim().lowercase()
        if (id.isNotEmpty() && id !in orderMap) orderMap[id] = idx
    }
    val ordered = downloadable.withIndex()
        .sortedWith(compareBy({ orderMap[it.value.id.lowercase()] ?: Int.MAX_VALUE }, { it.index }))
        .map { it.value }

    if (selectedProviderId.isBlank()) {
        if (ordered.isEmpty()) return emptyList()
        if (!allowProviderFallback) return listOf(ordered.first())
        return listOf(ordered.first()) + ordered.drop(1).filter { it.id.lowercase() !in disabled }
    }

    val primary = ordered.firstOrNull { it.id.equals(selectedProviderId, ignoreCase = true) } ?: return emptyList()
    if (!allowProviderFallback) return listOf(primary)
    return listOf(primary) + ordered.filter { it !== primary && it.id.lowercase() !in disabled }
}

internal fun buildQualityChain(
    provider: MornyeExtension,
    requestedQuality: String,
    allowFallback: Boolean,
    defaultQuality: Boolean,
    requestedWasLossless: Boolean,
): List<String> {
    val opts = provider.qualityOptions.filter { it.id.isNotBlank() }
    fun sortedIds(items: List<MornyeQualityOption>): List<String> {
        val seen = mutableSetOf<String>()
        return items.withIndex()
            .sortedWith(compareByDescending<IndexedValue<MornyeQualityOption>> { qualityRank(it.value) }.thenBy { it.index })
            .mapNotNull { indexed ->
                val qid = indexed.value.id.trim()
                if (qid.isNotEmpty() && seen.add(qid.lowercase())) qid else null
            }
    }

    if (defaultQuality) {
        val lossless = sortedIds(opts.filter { isLosslessQuality(provider, it.id) }).ifEmpty { listOf("LOSSLESS") }
        return if (!allowFallback && lossless.size > 1) listOf(lossless.first()) else lossless
    }

    val req = requestedQuality.trim()
    val exact = opts.firstOrNull { it.id.trim().equals(req, ignoreCase = true) }
    if (exact != null) {
        val chain = mutableListOf(exact.id.trim())
        if (!allowFallback) return chain
        val exactRank = qualityRank(exact)
        val exactIdx = opts.indexOf(exact)
        val lower = opts.filterIndexed { idx, candidate ->
            if (candidate === exact) return@filterIndexed false
            if (requestedWasLossless && !isLosslessQuality(provider, candidate.id)) return@filterIndexed false
            val rank = qualityRank(candidate)
            rank < exactRank || (rank == exactRank && idx > exactIdx)
        }
        sortedIds(lower).forEach { id ->
            if (chain.none { it.equals(id, ignoreCase = true) }) chain.add(id)
        }
        return chain
    }

    if (requestedWasLossless) {
        val lossless = sortedIds(opts.filter { isLosslessQuality(provider, it.id) }).ifEmpty { listOf("LOSSLESS") }
        return if (!allowFallback && lossless.size > 1) listOf(lossless.first()) else lossless
    }

    val lossy = sortedIds(opts.filter { !isLosslessQuality(provider, it.id) })
        .ifEmpty { sortedIds(opts) }
        .ifEmpty { if (req.isNotEmpty()) listOf(req) else emptyList() }
    return if (!allowFallback && lossy.size > 1) listOf(lossy.first()) else lossy
}

internal fun isInsideDirectory(file: File, directory: File): Boolean = runCatching {
    val canonicalDir = directory.canonicalFile.toPath().normalize()
    val canonicalFile = file.canonicalFile.toPath().normalize()
    canonicalFile.startsWith(canonicalDir) && canonicalFile != canonicalDir
}.getOrDefault(false)

internal fun isStagingFileName(name: String): Boolean {
    val n = name.lowercase()
    if (n.startsWith(".tmp") || n.endsWith(".partial")) return true
    val dot = n.lastIndexOf('.')
    return dot > 0 && n.substring(0, dot).endsWith(".partial")
}

private val TRACK_COPY_KEYS = listOf(
    "isrc", "album_artist", "cover_url", "release_date", "genre", "label",
    "copyright", "composer", "upc", "album_type", "explicit", "duration_ms",
    "track_number", "disc_number", "total_tracks", "total_discs",
    "spotify_id", "deezer_id", "tidal_id", "qobuz_id",
)

internal fun buildDownloadRequestJson(
    track: MornyeTrack,
    itemId: String,
    outputDir: File,
    service: String,
    quality: String,
    options: MornyeDownloadOptions,
    requireFlac: Boolean = false,
): String {
    val raw = runCatching { JSONObject(track.rawJson) }.getOrNull() ?: JSONObject()
    val payload = JSONObject().apply {
        put("contract_version", 1)
        put("item_id", itemId)
        put("output_dir", outputDir.canonicalPath)
        put("service", service)
        put("download_provider", service)
        put("source", track.source)
        put("provider_track_id", track.id)
        put("track_name", track.name)
        put("artist_name", track.artists)
        put("album_name", track.albumName)
        TRACK_COPY_KEYS.forEach { key ->
            if (raw.has(key) && !raw.isNull(key)) {
                put(key, raw.get(key))
            }
        }
        put("filename_format", "{title} - {artist}")
        put("quality", quality)
        if (requireFlac) put("output_ext", ".flac")
        put("embed_metadata", options.embedMetadata)
        put("embed_lyrics", options.embedLyrics)
        put("lyrics_mode", if (options.embedLyrics) "embed" else "none")
        put("embed_replaygain", false)
        put("use_extensions", true)
        put("use_fallback", false)
        put("songlink_region", "US")
        put("network_concurrency_limit", 3)
    }
    return payload.toString()
}

internal fun isNativeMornyeFlac(file: File): Boolean = runCatching {
    file.length() > 42 && DataInputStream(file.inputStream()).use { input ->
        val signature = input.readInt()
        val metadataHeader = input.readInt() and Int.MAX_VALUE
        input.skipBytes(10)
        // FLAC STREAMINFO stores the total sample count in the low 36 bits.
        val totalSamples = input.readLong() and 0xF_FFFF_FFFFL
        signature == 0x664C6143 && metadataHeader == 34 && totalSamples > 0
    }
}.getOrDefault(false)

internal fun parseExtensionList(jsonArray: JSONArray?): List<MornyeExtension> {
    if (jsonArray == null) return emptyList()
    return (0 until jsonArray.length()).mapNotNull { idx ->
        val obj = jsonArray.optJSONObject(idx) ?: return@mapNotNull null
        val id = obj.optString("id", "").trim()
        if (id.isEmpty()) return@mapNotNull null
        val qualitiesArr = obj.optJSONArray("quality_options")
        val qualities = if (qualitiesArr == null) emptyList() else {
            (0 until qualitiesArr.length()).mapNotNull { qIdx ->
                val qObj = qualitiesArr.optJSONObject(qIdx) ?: return@mapNotNull null
                val qId = qObj.optString("id", "").trim()
                if (qId.isEmpty()) return@mapNotNull null
                MornyeQualityOption(
                    id = qId,
                    label = qObj.optString("label", qId),
                    kind = qObj.optString("kind", ""),
                )
            }
        }
        MornyeExtension(
            id = id,
            name = obj.optString("name", id),
            displayName = obj.optString("display_name", ""),
            version = obj.optString("version", ""),
            enabled = obj.optBoolean("enabled", false),
            hasDownloadProvider = obj.optBoolean("has_download_provider", false),
            hasMetadataProvider = obj.optBoolean("has_metadata_provider", false),
            status = obj.optString("status", ""),
            errorMessage = obj.optString("error_message", ""),
            qualityOptions = qualities,
        )
    }
}

internal fun parseTrackObject(obj: JSONObject, sourceOverride: String = ""): MornyeTrack? {
    val id = obj.optString("id", "").ifBlank { obj.optString("spotify_id", "") }
    val name = obj.optString("name", "").trim()
    if (name.isEmpty()) return null
    val artists = obj.optString("artists", "").ifBlank { obj.optString("artist", "") }
    val source = sourceOverride.ifBlank { obj.optString("_source", obj.optString("provider_id", "")) }
    return MornyeTrack(
        id = id,
        name = name,
        artists = artists,
        albumName = obj.optString("album_name", ""),
        albumArtist = obj.optString("album_artist", ""),
        coverUrl = obj.optString("cover_url", ""),
        durationMs = obj.optLong("duration_ms", 0L),
        source = source,
        isrc = obj.optString("isrc", ""),
        releaseDate = obj.optString("release_date", ""),
        trackNumber = obj.optInt("track_number", 0),
        discNumber = obj.optInt("disc_number", 0),
        totalTracks = obj.optInt("total_tracks", 0),
        totalDiscs = obj.optInt("total_discs", 0),
        explicit = obj.optBoolean("explicit", false),
        rawJson = obj.toString(),
    )
}

internal fun isValidVerificationAuthUrl(url: String): Boolean {
    val trimmed = url.trim()
    if (trimmed.isEmpty() || trimmed.length > 8192) return false
    val uri = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return false
    return uri.scheme.equals("https", ignoreCase = true) &&
        !uri.host.isNullOrBlank() &&
        uri.rawUserInfo.isNullOrEmpty()
}

internal fun parseVerificationCallbackField(callbackUrl: String, field: String): String {
    val trimmed = callbackUrl.trim()
    if (trimmed.isEmpty() || trimmed.length > 8192) return ""
    val uri = runCatching { java.net.URI(trimmed) }.getOrNull() ?: return ""
    if (!uri.scheme.equals("mornye", ignoreCase = true) ||
        !uri.host.equals("session-grant", ignoreCase = true) ||
        !uri.rawUserInfo.isNullOrEmpty() ||
        (!uri.rawPath.isNullOrEmpty() && uri.rawPath != "/") ||
        !uri.rawFragment.isNullOrEmpty()
    ) {
        return ""
    }
    val query = uri.rawQuery ?: return ""
    val matches = query.split('&').mapNotNull { pair ->
        if (pair.isEmpty()) return@mapNotNull null
        val eq = pair.indexOf('=')
        val rawKey = if (eq >= 0) pair.substring(0, eq) else pair
        val rawVal = if (eq >= 0) pair.substring(eq + 1) else ""
        val key = runCatching { java.net.URLDecoder.decode(rawKey, "UTF-8") }.getOrNull() ?: return@mapNotNull null
        if (key != field) return@mapNotNull null
        runCatching { java.net.URLDecoder.decode(rawVal, "UTF-8") }.getOrNull()
    }
    return if (matches.size == 1) matches.first() else ""
}

internal fun matchingVerificationGrant(callbackUrl: String, expectedState: String): String {
    if (expectedState.isEmpty()) return ""
    return if (parseVerificationCallbackField(callbackUrl, "state") == expectedState) {
        parseVerificationCallbackField(callbackUrl, "grant")
    } else {
        ""
    }
}

internal fun normalizeMornyePercent(rawProgress: Double, bytesReceived: Long, bytesTotal: Long): Float = when {
    bytesTotal > 0L && bytesReceived > 0L ->
        (bytesReceived.toDouble() / bytesTotal.toDouble() * 100.0).toFloat().coerceIn(0f, 100f)
    rawProgress.isFinite() && rawProgress > 1.0 ->
        rawProgress.toFloat().coerceIn(0f, 100f)
    rawProgress.isFinite() && rawProgress >= 0.0 ->
        (rawProgress * 100.0).toFloat().coerceIn(0f, 100f)
    else -> 0f
}
