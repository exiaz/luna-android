package com.luna.android.ui.model

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.luna.android.storage.PhotoDownloadFormat
import java.net.URI
import java.util.Locale
import kotlin.math.roundToInt

enum class MediaCategory {
    VIDEO,
    PHOTO,
    AUDIO,
    FILE,
    ARCHIVE,
}

enum class DownloadStatus {
    DOWNLOADING,
    QUEUED,
    PAUSED,
    COMPLETED,
    FAILED,
}

enum class QueueFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    MUSIC("Music"),
    QUEUED("Queued"),
    DOWNLOADING("Downloading"),
    PAUSED("Paused"),
    DONE("Done"),
}

enum class LunaTab(val label: String) {
    DOWNLOADS("Downloads"),
    MUSIC("Music"),
    BROWSER("Browser"),
    LIBRARY("Library"),
    SETTINGS("Settings"),
}

@Immutable
data class DownloadItem(
    val id: String,
    val name: String,
    val sourceLabel: String,
    val category: MediaCategory,
    val status: DownloadStatus,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val etaLabel: String,
    val segments: Int,
    val progress: Float,
    val savedFolder: String,
    val localFilePath: String? = null,
    val isExternal: Boolean = false,
    val contentUri: String? = null,
    val sourceUrl: String? = null,
    val createdAtMs: Long = 0L,
)

internal fun DownloadItem.externalProgressLabel(): String = buildString {
    append("${(progress * 100f).roundToInt()}%")
    if (speedBytesPerSec > 0L) append(" · ${formatSpeedMb(speedBytesPerSec)} MB/s")
    if (totalBytes > 0L) append(" · ${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}")
    if (etaLabel != "--:--") append(" · $etaLabel left")
}

@Immutable
data class LunaUiState(
    val items: List<DownloadItem> = defaultSampleItems(),
    val selectedFilter: QueueFilter = QueueFilter.ALL,
    val speedLimitEnabled: Boolean = false,
    val speedLimitMbps: Int = 5,
    val wifiOnly: Boolean = true,
    val backgroundClipboardMonitor: Boolean = false,
    val photoFormat: PhotoDownloadFormat = PhotoDownloadFormat.ORIGINAL,
    val maxParallelDownloads: Int = 3,
    val segmentsPerFile: Int = 8,
) {
    val speedLimitLabel: String get() = "$speedLimitMbps MB/s"

    val activeItems: List<DownloadItem>
        get() = items.filter { it.status == DownloadStatus.DOWNLOADING }

    val activeCount: Int
        get() = activeItems.size

    val pausedCount: Int
        get() = items.count { it.status == DownloadStatus.PAUSED }

    val queuedCount: Int get() = items.count { it.status == DownloadStatus.QUEUED }

    // Mornye and yt-dlp transfers cannot pause, so they must not hide "Resume all".
    val canPauseAny: Boolean
        get() = items.any {
            !it.isExternal && (it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.QUEUED)
        }

    val failedCount: Int get() = items.count { it.status == DownloadStatus.FAILED }

    val completedItems: List<DownloadItem>
        get() = items.filter { it.status == DownloadStatus.COMPLETED }

    val totalSpeedBytesPerSec: Long
        get() = activeItems.sumOf { it.speedBytesPerSec }

    val totalSegments: Int
        get() = activeItems.sumOf { it.segments }

    val primaryActiveItem: DownloadItem?
        get() = activeItems.firstOrNull()
            // Items are newest first, so the oldest queued item (next to run) is the last one.
            ?: items.lastOrNull { it.status == DownloadStatus.QUEUED }
            ?: items.firstOrNull { it.status == DownloadStatus.PAUSED }

    val filteredItems: List<DownloadItem>
        get() = when (selectedFilter) {
            QueueFilter.ALL -> items
            QueueFilter.ACTIVE -> items.filter {
                it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.PAUSED
            }
            QueueFilter.MUSIC -> items.filter { it.category == MediaCategory.AUDIO }
            QueueFilter.QUEUED -> items.filter { it.status == DownloadStatus.QUEUED }
            QueueFilter.DOWNLOADING -> items.filter { it.status == DownloadStatus.DOWNLOADING }
            QueueFilter.PAUSED -> items.filter { it.status == DownloadStatus.PAUSED }
            QueueFilter.DONE -> items.filter { it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.FAILED }
        }
}

class LunaStateHolder(initialState: LunaUiState = LunaUiState()) {
    var uiState by mutableStateOf(initialState)
        private set

    private var nextId = 100

    fun toggleItemPause(id: String) {
        val updated = uiState.items.map { item ->
            if (item.id != id) {
                item
            } else {
                when (item.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> item.copy(
                        status = DownloadStatus.PAUSED,
                        speedBytesPerSec = 0L,
                        etaLabel = "Paused",
                    )
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> item.copy(
                        status = DownloadStatus.DOWNLOADING,
                        speedBytesPerSec = restoredSpeed(item.category),
                        etaLabel = "01:12",
                    )
                    DownloadStatus.COMPLETED -> item
                }
            }
        }
        uiState = uiState.copy(items = updated)
    }

    fun togglePauseAll() {
        val hasActive = uiState.activeCount + uiState.queuedCount > 0
        val updated = uiState.items.map { item ->
            when {
                hasActive && (item.status == DownloadStatus.DOWNLOADING || item.status == DownloadStatus.QUEUED) -> item.copy(
                    status = DownloadStatus.PAUSED,
                    speedBytesPerSec = 0L,
                    etaLabel = "Paused",
                )
                !hasActive && item.status == DownloadStatus.PAUSED -> item.copy(
                    status = DownloadStatus.DOWNLOADING,
                    speedBytesPerSec = restoredSpeed(item.category),
                    etaLabel = "01:12",
                )
                else -> item
            }
        }
        uiState = uiState.copy(items = updated)
    }

    fun clearCompleted() {
        uiState = uiState.copy(items = uiState.items.filter { it.status != DownloadStatus.COMPLETED })
    }

    fun removeItem(id: String) {
        uiState = uiState.copy(items = uiState.items.filterNot { it.id == id })
    }

    fun toggleSpeedLimit() {
        uiState = uiState.copy(speedLimitEnabled = !uiState.speedLimitEnabled)
    }

    fun setFilter(filter: QueueFilter) {
        uiState = uiState.copy(selectedFilter = filter)
    }

    fun addUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false

        val parsed = runCatching { URI(trimmed) }.getOrNull()
        val host = parsed?.host?.removePrefix("www.") ?: "Direct link"
        val lastSegment = parsed?.path
            ?.trimEnd('/')
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }

        val lower = trimmed.lowercase(Locale.ROOT)
        val (category, fallbackName, folder) = when {
            "instagram.com" in lower || "tiktok.com" in lower -> Triple(
                MediaCategory.VIDEO,
                "Social_Media_${nextId}.mp4",
                "Movies/Luna",
            )
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") -> Triple(
                MediaCategory.PHOTO,
                "Luna_Image_${nextId}.jpg",
                "Pictures/Luna",
            )
            lower.endsWith(".zip") || lower.endsWith(".7z") || lower.endsWith(".tar.gz") -> Triple(
                MediaCategory.ARCHIVE,
                "Luna_Archive_${nextId}.zip",
                "Download/Luna",
            )
            else -> Triple(
                MediaCategory.FILE,
                "Luna_Download_${nextId}.bin",
                "Download/Luna",
            )
        }

        val item = DownloadItem(
            id = "dl-${nextId++}",
            name = lastSegment ?: fallbackName,
            sourceLabel = host,
            category = category,
            status = DownloadStatus.DOWNLOADING,
            downloadedBytes = 0L,
            totalBytes = 128L * 1024L * 1024L,
            speedBytesPerSec = restoredSpeed(category),
            etaLabel = "00:18",
            segments = 8,
            progress = 0.04f,
            savedFolder = folder,
        )
        uiState = uiState.copy(items = listOf(item) + uiState.items)
        return true
    }

    fun toggleWifiOnly() {
        uiState = uiState.copy(wifiOnly = !uiState.wifiOnly)
    }

    fun toggleBackgroundClipboard() {
        uiState = uiState.copy(backgroundClipboardMonitor = !uiState.backgroundClipboardMonitor)
    }

    fun setPhotoFormat(format: PhotoDownloadFormat) {
        uiState = uiState.copy(photoFormat = format)
    }

    private fun restoredSpeed(category: MediaCategory): Long = when (category) {
        MediaCategory.VIDEO -> 18_400_000L
        MediaCategory.PHOTO -> 6_200_000L
        MediaCategory.AUDIO -> 4_800_000L
        MediaCategory.FILE -> 11_800_000L
        MediaCategory.ARCHIVE -> 9_400_000L
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

fun formatSpeedMb(bytesPerSec: Long): String {
    val mbPerSec = bytesPerSec / (1000.0 * 1000.0)
    return String.format(Locale.US, "%.1f", mbPerSec)
}

fun defaultSampleItems(): List<DownloadItem> = listOf(
    DownloadItem(
        id = "sample-1",
        name = "4K_Trip_Tokyo_Raw.mp4",
        sourceLabel = "Direct CDN",
        category = MediaCategory.VIDEO,
        status = DownloadStatus.DOWNLOADING,
        downloadedBytes = 1_524_713_390L,
        totalBytes = 2_254_857_830L,
        speedBytesPerSec = 18_400_000L,
        etaLabel = "00:38",
        segments = 8,
        progress = 0.68f,
        savedFolder = "Movies/Luna",
    ),
    DownloadItem(
        id = "sample-2",
        name = "IG_Carousel_6_Photos",
        sourceLabel = "Instagram · 4 / 6 photos",
        category = MediaCategory.PHOTO,
        status = DownloadStatus.DOWNLOADING,
        downloadedBytes = 28_100_000L,
        totalBytes = 44_000_000L,
        speedBytesPerSec = 6_200_000L,
        etaLabel = "00:04",
        segments = 4,
        progress = 0.64f,
        savedFolder = "Pictures/Luna",
    ),
    DownloadItem(
        id = "sample-3",
        name = "Ubuntu_24.04_LTS.iso",
        sourceLabel = "releases.ubuntu.com",
        category = MediaCategory.FILE,
        status = DownloadStatus.PAUSED,
        downloadedBytes = 1_181_116_006L,
        totalBytes = 6_120_328_396L,
        speedBytesPerSec = 0L,
        etaLabel = "Paused",
        segments = 8,
        progress = 0.19f,
        savedFolder = "Download/Luna",
    ),
    DownloadItem(
        id = "sample-4",
        name = "IMG_2026_Night_Sky.png",
        sourceLabel = "Pictures/Luna",
        category = MediaCategory.PHOTO,
        status = DownloadStatus.COMPLETED,
        downloadedBytes = 14_889_779L,
        totalBytes = 14_889_779L,
        speedBytesPerSec = 0L,
        etaLabel = "Done",
        segments = 1,
        progress = 1f,
        savedFolder = "Pictures/Luna",
    ),
)
