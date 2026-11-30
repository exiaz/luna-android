package com.luna.android.island

import com.luna.android.engine.EngineStatus
import com.luna.android.service.QueueSnapshot
import com.luna.android.service.TrackedDownload
import java.util.Locale
import kotlin.math.roundToInt

enum class IslandMode { HIDDEN, ACTIVE, COMPLETE, FAILED }

data class IslandState(
    val mode: IslandMode = IslandMode.HIDDEN,
    val title: String = "",
    val subtitle: String = "",
    val progress: Float = 0f,
    val speedLabel: String = "",
    val paused: Boolean = false,
    val activeCount: Int = 0,
    val canRetry: Boolean = false,
)

class IslandCallbacks(
    val onTogglePause: () -> Unit,
    val onCancel: () -> Unit,
    val onOpen: () -> Unit,
    val onRetry: () -> Unit = {},
)

interface IslandOverlay {
    fun update(state: IslandState)
    fun hide()
    fun release()
}

fun islandStateFrom(
    snapshot: QueueSnapshot,
    completed: TrackedDownload?,
    failed: TrackedDownload? = null,
): IslandState {
    if (failed != null && snapshot.items.any { it.id == failed.id && it.status == EngineStatus.FAILED }) {
        val host = runCatching { java.net.URI(failed.url).host }.getOrNull()
            ?.removePrefix("www.")?.takeIf { it.isNotBlank() }
        val reason = failed.errorMessage.orEmpty().lineSequence().firstOrNull().orEmpty().trim()
        return IslandState(
            mode = IslandMode.FAILED,
            title = failed.fileName.ifBlank { host ?: "Download" },
            subtitle = when {
                reason.isEmpty() -> "Download failed"
                reason.length > MAX_REASON_CHARS -> reason.take(MAX_REASON_CHARS) + "…"
                else -> reason
            },
            canRetry = failed.externalProgress == null,
        )
    }

    if (snapshot.activeCount > 0) {
        val active = snapshot.items.filter {
            it.status == EngineStatus.PROBING || it.status == EngineStatus.DOWNLOADING
        }
        val title = if (snapshot.activeCount == 1) {
            active.firstOrNull()?.fileName.orEmpty().ifBlank { "Downloading" }
        } else {
            "${snapshot.activeCount} downloads"
        }
        if (active.isNotEmpty() && active.all { it.externalProgress != null }) {
            val progress = active.mapNotNull { it.externalProgress }.average().toFloat()
            val eta = active.maxOf { it.externalEtaSeconds }
            val subtitle = buildString {
                append("${(progress * 100f).roundToInt()}%")
                if (eta > 0L) {
                    append(String.format(Locale.US, " · %d:%02d left", eta / 60L, eta % 60L))
                }
            }
            return IslandState(
                mode = IslandMode.ACTIVE,
                title = title,
                subtitle = subtitle,
                progress = progress,
                activeCount = snapshot.activeCount,
            )
        }
        val total = active.sumOf { it.totalBytes.coerceAtLeast(0L).toDouble() }
        val downloaded = active.sumOf { it.downloadedBytes.toDouble() }
        val progress = if (total > 0.0) downloaded.coerceIn(0.0, total) / total else 0.0
        val percent = if (total > 0.0) (downloaded * 100 / total).toInt().coerceIn(0, 100) else 0
        val speed = snapshot.totalSpeedBytesPerSec
        val speedLabel = String.format(Locale.US, "%.1f MB/s", speed / BYTES_PER_MB)
        val subtitle = buildString {
            append("$percent% \u00B7 $speedLabel")
            if (speed > 0L) {
                val seconds = ((total - downloaded).coerceAtLeast(0.0) / speed).toLong()
                append(String.format(Locale.US, " \u00B7 %d:%02d left", seconds / 60L, seconds % 60L))
            }
        }
        return IslandState(
            mode = IslandMode.ACTIVE,
            title = title,
            subtitle = subtitle,
            progress = progress.toFloat(),
            speedLabel = speedLabel,
            activeCount = snapshot.activeCount,
        )
    }

    val waitingCount = snapshot.pausedCount + snapshot.queuedCount
    if (waitingCount > 0) {
        val title = if (waitingCount == 1) {
            snapshot.items.firstOrNull {
                it.status == EngineStatus.PAUSED || it.status == EngineStatus.QUEUED
            }?.fileName.orEmpty().ifBlank { "1 download" }
        } else {
            "$waitingCount downloads"
        }
        return IslandState(mode = IslandMode.ACTIVE, title = title, subtitle = "Paused", paused = true)
    }

    if (completed != null) {
        val size = completed.totalBytes.takeIf { it > 0L } ?: completed.downloadedBytes
        return IslandState(
            mode = IslandMode.COMPLETE,
            title = completed.fileName,
            subtitle = String.format(Locale.US, "%.1f MB", size / BYTES_PER_MB),
            progress = 1f,
        )
    }

    return IslandState()
}

private const val MAX_REASON_CHARS = 60
private const val BYTES_PER_MB = 1024.0 * 1024.0
