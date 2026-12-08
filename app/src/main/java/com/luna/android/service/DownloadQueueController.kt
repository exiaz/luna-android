package com.luna.android.service

import androidx.compose.runtime.Immutable
import com.luna.android.engine.DownloadProgress
import com.luna.android.engine.DownloadRecord
import com.luna.android.engine.DownloadSource
import com.luna.android.engine.DownloadStore
import com.luna.android.engine.EngineStatus
import com.luna.android.engine.SegDownloadEngine
import com.luna.android.engine.TokenBucketRateLimiter
import com.luna.android.storage.sharedContentUriOrNull
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class TrackedDownload(
    val id: String,
    val url: String,
    val fileName: String,
    val partFilePath: String,
    val finalFilePath: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val speedBytesPerSec: Long,
    val activeSegments: Int,
    val segmentCount: Int,
    val status: EngineStatus,
    val errorMessage: String? = null,
    val pausedByWifiConstraint: Boolean = false,
    val publishedFolder: String? = null,
    val externalEtaSeconds: Long = 0L,
    val externalProgress: Float? = null,
    val contentUri: String? = null,
    val source: DownloadSource? = null,
)

@Immutable
data class QueueSnapshot(
    val items: List<TrackedDownload> = emptyList(),
    val activeCount: Int = 0,
    val queuedCount: Int = 0,
    val pausedCount: Int = 0,
    val totalSpeedBytesPerSec: Long = 0L,
    val totalSegments: Int = 0,
    val isIdle: Boolean = true,
)

class DownloadQueueController(
    private val engine: SegDownloadEngine,
    private val store: DownloadStore,
    private val scope: CoroutineScope,
    maxParallel: Int = 3,
    private val rateLimiter: TokenBucketRateLimiter? = null,
    private val onDownloadCompleted: (suspend (DownloadRecord) -> DownloadRecord)? = null,
    private val refreshMedia: (suspend (DownloadSource, String) -> String?)? = null,
) {
    private data class Request(val directory: File, val fileName: String?, val maxSegments: Int, val refresh: Boolean = false)
    private class Entry(var item: TrackedDownload, var request: Request?) {
        var externalCompletion: Job? = null
    }

    private val lock = Any()
    @Volatile private var maxParallelLimit: Int = maxParallel.coerceIn(1, 5)
    @Volatile private var defaultMaxSegments: Int = 8
    private val entries = linkedMapOf<String, Entry>()
    private val jobs = mutableMapOf<String, Job>()
    private val cancelling = mutableSetOf<String>()
    private var deletionVersion = 0L
    private var lastProgressNs: Long? = null
    private val snapshots = MutableStateFlow(QueueSnapshot())
    val state: StateFlow<QueueSnapshot> = snapshots.asStateFlow()

    init {
        require(maxParallel > 0)
    }

    suspend fun restoreFromStore() {
        while (true) {
            val version = synchronized(lock) { deletionVersion }
            val records = store.observeDownloads().first()
            synchronized(lock) {
                if (version == deletionVersion) {
                    for (record in records.asReversed()) {
                        if (record.id in entries || record.id in cancelling) continue
                        val item = record.toTracked()
                        // A restored record has no running job to resume its transfer.
                        val restored = if (item.status.isActive() || item.status == EngineStatus.QUEUED) {
                            item.copy(status = EngineStatus.PAUSED)
                        } else {
                            item
                        }
                        entries[record.id] = Entry(restored, null)
                    }
                    publish()
                    return
                }
            }
        }
    }

    fun enqueue(url: String, destinationDir: File, fileName: String? = null, maxSegments: Int = defaultMaxSegments, source: DownloadSource? = null): String =
        synchronized(lock) {
            val id = UUID.randomUUID().toString()
            val item = TrackedDownload(id, url, fileName.orEmpty(), "", "", -1L, 0L, 0L, 0, 0, EngineStatus.QUEUED, source = source)
            entries[id] = Entry(item, Request(destinationDir, fileName, maxSegments))
            publish()
            dispatch()
            id
        }

    fun startExternal(url: String, label: String): String = synchronized(lock) {
        val id = UUID.randomUUID().toString()
        val item = TrackedDownload(
            id, url, label, "", "", -1L, 0L, 0L, 0, 0, EngineStatus.DOWNLOADING,
            externalProgress = 0f,
        )
        entries[id] = Entry(item, null)
        publish()
        id
    }

    fun updateExternal(
        id: String,
        percent: Float,
        etaSeconds: Long,
        downloadedBytes: Long = -1L,
        totalBytes: Long = -1L,
        speedBytesPerSec: Long = -1L,
    ) {
        synchronized(lock) {
            val entry = entries[id] ?: return
            if (entry.item.externalProgress == null || entry.item.status != EngineStatus.DOWNLOADING) return
            entry.item = entry.item.copy(
                externalProgress = if (percent.isNaN()) 0f else (percent / 100f).coerceIn(0f, 1f),
                externalEtaSeconds = etaSeconds.coerceAtLeast(0L),
                downloadedBytes = if (downloadedBytes >= 0L) downloadedBytes else entry.item.downloadedBytes,
                totalBytes = if (totalBytes > 0L) totalBytes else entry.item.totalBytes,
                speedBytesPerSec = if (speedBytesPerSec >= 0L) speedBytesPerSec else entry.item.speedBytesPerSec,
            )
            publish()
        }
    }

    fun completeExternal(
        id: String,
        file: File,
        publishedFolder: String?,
        contentUri: String? = null,
        fileSizeBytes: Long = -1L,
    ) {
        synchronized(lock) {
            val entry = entries[id] ?: return
            val item = entry.item
            if (item.externalProgress == null || item.status != EngineStatus.DOWNLOADING ||
                entry.externalCompletion != null
            ) return
            entry.externalCompletion = scope.launch(Dispatchers.IO) {
                try {
                    val stillActive = synchronized(lock) { entries[id] === entry && id !in cancelling }
                    if (!stillActive) return@launch
                    val bytes = if (fileSizeBytes >= 0L) fileSizeBytes else file.length()
                    val now = System.currentTimeMillis()
                    val record = DownloadRecord(
                        id, item.url, file.name, "", file.absolutePath, bytes, bytes, false, 0,
                        null, null, EngineStatus.COMPLETED, null, now, now, publishedFolder,
                        sharedContentUriOrNull(contentUri),
                    )
                    store.savePlan(record.copy(contentUri = null), emptyList())
                    store.complete(record)
                    val removedConcurrently = synchronized(lock) { entries[id] !== entry || id in cancelling }
                    if (removedConcurrently) {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                            runCatching { store.deleteDownload(id) }
                        }
                        return@launch
                    }
                    if (record.contentUri != null) runCatching { file.delete() }
                    synchronized(lock) {
                        if (entries[id] === entry && id !in cancelling) {
                            entry.item = record.toTracked().copy(externalProgress = 1f)
                            publish()
                        }
                    }
                } catch (cancelled: CancellationException) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                        val wasRemoved = synchronized(lock) { id in cancelling }
                        if (wasRemoved) runCatching { store.deleteDownload(id) }
                    }
                    throw cancelled
                } catch (failure: Exception) {
                    failExternal(id, failure.message ?: "Couldn't save download")
                }
            }
        }
    }

    fun failExternal(id: String, message: String) {
        synchronized(lock) {
            val entry = entries[id] ?: return
            if (entry.item.externalProgress == null || entry.item.status != EngineStatus.DOWNLOADING) return
            entry.item = entry.item.stopped(EngineStatus.FAILED, message).copy(externalEtaSeconds = 0L)
            publish()
        }
    }

    fun removeExternal(id: String) {
        synchronized(lock) {
            val entry = entries[id] ?: return
            if (entry.item.externalProgress == null) return
            cancelling.add(id)
            entry.externalCompletion?.cancel()
            entries.remove(id)
            publish()
        }
    }

    fun isExternal(id: String): Boolean = synchronized(lock) {
        entries[id]?.item?.externalProgress != null
    }

    fun pause(id: String) = pauseMatching(forWifi = false) { it.id == id }

    fun resume(id: String, destinationDir: File) =
        resumeMatching(destinationDir, includeTerminal = true) { it.id == id }

    fun cancel(id: String, pendingOnly: Boolean = false): TrackedDownload? {
        synchronized(lock) {
            val entry = entries[id] ?: return null
            val item = entry.item
            if (pendingOnly && !item.status.isActive() &&
                item.status != EngineStatus.QUEUED && item.status != EngineStatus.PAUSED
            ) return null
            entries.remove(id)
            if (item.externalProgress != null && entry.externalCompletion == null) {
                publish()
                return item
            }
            cancelling.add(id)
            val job = jobs[id]
            job?.cancel()
            publish()
            scope.launch(Dispatchers.IO) {
                try {
                    // The engine checkpoints after cancellation. Delete only after it stops writing.
                    if (item.externalProgress != null) {
                        entry.externalCompletion?.join()
                    } else {
                        job?.join()
                    }
                    val record = store.getDownload(id)
                    if (pendingOnly && record?.status == EngineStatus.COMPLETED) {
                        synchronized(lock) {
                            entry.item = record.toTracked()
                            entries[id] = entry
                            publish()
                        }
                        return@launch
                    }
                    if (item.externalProgress == null) {
                        val path = record?.partFilePath ?: item.partFilePath
                        if (path.isNotEmpty()) Files.deleteIfExists(File(path).toPath())
                    }
                    // A completed file belongs to the user even after its queue entry is removed.
                    store.deleteDownload(id)
                } catch (failure: CancellationException) {
                    throw failure
                } catch (failure: Exception) {
                    synchronized(lock) {
                        entry.item = entry.item.stopped(EngineStatus.FAILED, failure.message)
                        entries[id] = entry
                        publish()
                    }
                } finally {
                    synchronized(lock) {
                        cancelling.remove(id)
                        deletionVersion++
                    }
                }
            }
            return item
        }
    }

    fun pauseAll() = pauseMatching(forWifi = false) { true }

    fun pauseAllForWifi() = pauseMatching(forWifi = true) { true }

    fun resumeAll(destinationDir: File) = resumeMatching(destinationDir) { true }

    fun retryAllFailed(destinationDir: File) =
        resumeMatching(destinationDir, includeTerminal = true) {
            it.status == EngineStatus.FAILED || it.status == EngineStatus.LINK_EXPIRED
        }

    fun resumeWifiPaused(destinationDir: File) =
        resumeMatching(destinationDir) { it.pausedByWifiConstraint }

    fun refreshLink(id: String, newUrl: String, destinationDir: File) {
        val trimmed = newUrl.trim()
        if (trimmed.isEmpty()) return
        synchronized(lock) {
            val entry = entries[id] ?: return
            val status = entry.item.status
            if (entry.item.externalProgress != null) return
            if (status != EngineStatus.LINK_EXPIRED &&
                status != EngineStatus.FAILED &&
                status != EngineStatus.PAUSED
            ) {
                return
            }
            entry.request = entry.request?.copy(directory = destinationDir, refresh = false)
                ?: Request(destinationDir, entry.item.fileName.ifBlank { null }, entry.item.segmentCount.takeIf { it > 0 } ?: 8)
            entry.item = entry.item.copy(
                url = trimmed,
                status = EngineStatus.QUEUED,
                errorMessage = null,
                pausedByWifiConstraint = false,
            )
            publish()
            dispatch()
        }
    }

    fun setSpeedLimitBytesPerSec(bytesPerSec: Long) {
        rateLimiter?.setLimitBytesPerSec(bytesPerSec)
    }

    fun setMaxParallel(count: Int) {
        synchronized(lock) {
            maxParallelLimit = count.coerceIn(1, 5)
            dispatch()
        }
    }

    fun setDefaultMaxSegments(count: Int) {
        defaultMaxSegments = count.coerceIn(1, 16)
    }

    fun hasWifiPausedItems(): Boolean = state.value.items.any { it.pausedByWifiConstraint }

    private fun pauseMatching(forWifi: Boolean, matches: (TrackedDownload) -> Boolean) {
        synchronized(lock) {
            val paused = entries.values.filter {
                it.item.externalProgress == null &&
                    (it.item.status.isActive() || it.item.status == EngineStatus.QUEUED) && matches(it.item)
            }
            for (entry in paused) {
                entry.item = entry.item.stopped(EngineStatus.PAUSED).copy(pausedByWifiConstraint = forWifi)
            }
            publish()
            for (entry in paused) jobs[entry.item.id]?.cancel()
        }
    }

    private fun resumeMatching(
        directory: File,
        includeTerminal: Boolean = false,
        matches: (TrackedDownload) -> Boolean,
    ) {
        synchronized(lock) {
            for (entry in entries.values) {
                val item = entry.item
                val resumable = item.status == EngineStatus.PAUSED ||
                    (includeTerminal && (item.status == EngineStatus.FAILED || item.status == EngineStatus.LINK_EXPIRED))
                if (item.externalProgress != null || !resumable || !matches(item)) continue
                val refresh = item.status != EngineStatus.PAUSED && item.source != null && refreshMedia != null
                entry.request = entry.request?.copy(directory = directory, refresh = refresh)
                    ?: Request(directory, item.fileName.ifBlank { null }, item.segmentCount.takeIf { it > 0 } ?: 8, refresh)
                entry.item = item.stopped(EngineStatus.QUEUED).copy(pausedByWifiConstraint = false)
            }
            publish()
            dispatch()
        }
    }

    private fun dispatch() {
        while (jobs.size < maxParallelLimit && scope.isActive) {
            val entry = entries.values.firstOrNull {
                it.request != null && it.item.status == EngineStatus.QUEUED && it.item.id !in jobs
            }
                ?: return
            val request = checkNotNull(entry.request)
            val id = entry.item.id
            val url = entry.item.url
            val source = entry.item.source
            entry.item = entry.item.copy(status = EngineStatus.PROBING)
            val job = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) { download(entry, id, url, source, request) }
            jobs[id] = job
            publish()
            job.invokeOnCompletion {
                synchronized(lock) {
                    jobs.remove(id)
                    if (entries[id] === entry && entry.item.status.isActive()) {
                        entry.item = entry.item.stopped(EngineStatus.PAUSED)
                        publish()
                    }
                    dispatch()
                }
            }
            job.start()
        }
    }

    private suspend fun download(entry: Entry, id: String, url: String, source: DownloadSource?, request: Request) {
        try {
            val mediaUrl = if (request.refresh && source != null) {
                refreshMedia?.invoke(source, url) ?: throw IOException("Couldn't refresh the original media")
            } else {
                url
            }
            val result = coroutineScope {
                val plan = launch {
                    val record = store.observeDownloads().first { records ->
                        records.any { it.id == id && it.status == EngineStatus.DOWNLOADING }
                    }.first { it.id == id }
                    synchronized(lock) {
                        if (entries[id] === entry && entry.item.status.isActive()) {
                            val item = entry.item
                            entry.item = item.withPlan(record).copy(url = record.url, status = EngineStatus.DOWNLOADING)
                            publish()
                        }
                    }
                }
                try {
                    engine.download(id, mediaUrl, request.directory, request.fileName, request.maxSegments, source, request.refresh) {
                        progress(entry, it)
                    }
                } finally {
                    plan.cancel()
                }
            }
            val completionHook = onDownloadCompleted
            val finalized = if (result.status == EngineStatus.COMPLETED && completionHook != null) {
                try {
                    // The file is complete. A late pause or cancel must not interrupt its publication.
                    withContext(NonCancellable) { completionHook.invoke(result) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    result
                }
            } else {
                result
            }
            finish(entry, id, finalized, finalized.status, finalized.errorMessage)
        } catch (failure: CancellationException) {
            withContext(NonCancellable) {
                finish(entry, id, store.getDownload(id), EngineStatus.PAUSED)
            }
            throw failure
        } catch (failure: Exception) {
            val record = store.getDownload(id)
            if (record != null && record.status != EngineStatus.COMPLETED) {
                store.updateStatus(record.copy(
                    status = EngineStatus.FAILED, errorMessage = failure.message, updatedAtMs = System.currentTimeMillis(),
                ))
            }
            finish(entry, id, record, EngineStatus.FAILED, failure.message)
        }
    }

    private fun finish(
        entry: Entry,
        id: String,
        record: DownloadRecord?,
        status: EngineStatus,
        errorMessage: String? = null,
    ) {
        synchronized(lock) {
            if (entries[id] !== entry) return
            val item = entry.item
            entry.item = when {
                record?.status == EngineStatus.COMPLETED -> record.toTracked()
                item.status == EngineStatus.QUEUED || item.status == EngineStatus.PAUSED ->
                    if (record == null) item else item.withPlan(record).copy(downloadedBytes = record.downloadedBytes)
                else -> (record?.toTracked() ?: item).stopped(status, errorMessage)
            }
            publish()
        }
    }

    private fun progress(entry: Entry, progress: DownloadProgress) {
        if (progress.status != EngineStatus.DOWNLOADING) return
        synchronized(lock) {
            val item = entry.item
            if (entries[item.id] !== entry || !item.status.isActive()) return
            entry.item = item.copy(
                totalBytes = progress.totalBytes,
                downloadedBytes = progress.downloadedBytes,
                speedBytesPerSec = progress.speedBytesPerSec,
                activeSegments = progress.activeSegments,
                status = progress.status,
            )
            val now = System.nanoTime()
            val previous = lastProgressNs
            if (item.status != progress.status || previous == null || now - previous >= 250_000_000L) {
                lastProgressNs = now
                publish()
            }
        }
    }

    private fun publish() {
        val items = entries.values.map { it.item }
        val active = items.filter { it.status.isActive() }
        val queued = items.count { it.status == EngineStatus.QUEUED }
        snapshots.value = QueueSnapshot(
            items = items,
            activeCount = active.size,
            queuedCount = queued,
            pausedCount = items.count { it.status == EngineStatus.PAUSED },
            totalSpeedBytesPerSec = active.sumOf { it.speedBytesPerSec },
            totalSegments = active.sumOf { it.activeSegments },
            isIdle = active.isEmpty() && queued == 0,
        )
    }

    private fun EngineStatus.isActive() = this == EngineStatus.PROBING || this == EngineStatus.DOWNLOADING

    private fun TrackedDownload.stopped(status: EngineStatus, errorMessage: String? = null) =
        copy(status = status, speedBytesPerSec = 0L, activeSegments = 0, errorMessage = errorMessage)

    private fun TrackedDownload.withPlan(record: DownloadRecord) = copy(
        fileName = record.fileName,
        partFilePath = record.partFilePath,
        finalFilePath = record.finalFilePath,
        totalBytes = record.totalBytes,
        segmentCount = record.segmentCount,
    )

    private fun DownloadRecord.toTracked() = TrackedDownload(
        id, url, fileName, partFilePath, finalFilePath, totalBytes, downloadedBytes,
        0L, 0, segmentCount, status, errorMessage,
        publishedFolder = publishedFolder,
        contentUri = contentUri,
        source = source,
    )
}
