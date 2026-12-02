package com.luna.android.engine

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

data class DownloadProgress(
    val downloadId: String,
    val status: EngineStatus,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val activeSegments: Int,
    val errorMessage: String? = null,
)

class SegDownloadEngine(
    private val client: OkHttpClient,
    private val store: DownloadStore,
    private val probe: HttpProbe = HttpProbe(client),
    private val bufferSizeBytes: Int = 256 * 1024,
    private val rateLimiter: TokenBucketRateLimiter? = null,
    private val maxRetries: Int = 5,
    private val retryBaseDelayMs: Long = 1_000L,
    private val minSplitBytes: Long = 1024L * 1024L,
    private val safeZoneBytes: Long = 512L * 1024L,
) {
    private val effectiveBufferSize = bufferSizeBytes.coerceIn(64 * 1024, 512 * 1024)

    private class NonRetryableDownloadException(message: String) : IOException(message)
    private class RangeIgnoredException : IOException("Server ignored download range")

    private class MutableSegment(
        val segmentIndex: Int,
        val startByte: Long,
        @Volatile var endByte: Long,
        @Volatile var currentOffset: Long,
        @Volatile var safeZone: Long,
        @Volatile var completed: Boolean,
    ) {
        fun toRecord(downloadId: String) = SegmentRecord(
            downloadId = downloadId,
            segmentIndex = segmentIndex,
            startByte = startByte,
            endByte = endByte,
            currentOffset = currentOffset,
            completed = completed,
        )
    }

    suspend fun download(
        id: String,
        url: String,
        destinationDir: File,
        fileName: String? = null,
        maxSegments: Int = 8,
        source: DownloadSource? = null,
        refreshed: Boolean = false,
        onProgress: (DownloadProgress) -> Unit = {},
    ): DownloadRecord = withContext(Dispatchers.IO) {
        val existing = store.getDownload(id)
        val existingSegments = store.getSegments(id)
        val now = System.currentTimeMillis()
        if (existing == null && source != null) {
            store.savePlan(
                DownloadRecord(id, url, fileName.orEmpty(), "", "", -1L, 0L, false, 0,
                    null, null, EngineStatus.PROBING, null, now, now, source = source),
                emptyList(),
            )
        }
        val result = probe.probe(url)
        val urlFileName = result.finalUrl.toHttpUrl().pathSegments.lastOrNull()?.takeIf(String::isNotBlank)
        val targetName = fileName ?: existing?.fileName?.takeIf { it.isNotBlank() }
            ?: result.suggestedFileName ?: urlFileName ?: "download.bin"
        if (result.contentType?.contains("text/html", ignoreCase = true) == true &&
            targetName.substringAfterLast('.', "").lowercase() in MEDIA_EXTENSIONS
        ) {
            throw NonRetryableDownloadException("Link expired or login required (HTML response)")
        }

        val record: DownloadRecord
        val segments: List<SegmentRecord>
        var validateFirstRange = true

        if (existing != null && File(existing.partFilePath).exists() && existingSegments.isNotEmpty()) {
            val etagChanged = existing.etag != null && result.etag != null && existing.etag != result.etag
            val modifiedChanged = existing.etag == null && existing.lastModified != null &&
                result.lastModified != null && existing.lastModified != result.lastModified
            val sizeChanged = existing.totalBytes > 0L && result.totalBytes > 0L &&
                existing.totalBytes != result.totalBytes
            if (!refreshed && (etagChanged || modifiedChanged || sizeChanged)) {
                val expired = existing.copy(
                    status = EngineStatus.LINK_EXPIRED, errorMessage = "Link expired", updatedAtMs = now,
                )
                store.updateStatus(expired)
                onProgress(expired.toProgress())
                return@withContext expired
            }

            val matchingRepresentation = existing.etag?.let { etag ->
                !etag.startsWith("W/", ignoreCase = true) && etag.startsWith('"') && etag == result.etag
            } == true && existing.totalBytes > 0L && existing.totalBytes == result.totalBytes
            if (refreshed && (!matchingRepresentation || !result.supportsRange)) {
                segments = SegmentPlanner.planSegments(result.totalBytes, result.supportsRange, maxSegments)
                    .map { SegmentRecord(id, it.index, it.start, it.end) }
                record = existing.copy(
                    url = url, totalBytes = result.totalBytes, downloadedBytes = 0L,
                    supportsRange = result.supportsRange, segmentCount = segments.size,
                    etag = result.etag, lastModified = result.lastModified,
                    status = EngineStatus.DOWNLOADING, errorMessage = null, updatedAtMs = now,
                )
            } else {
                validateFirstRange = false
                segments = existingSegments.map { segment ->
                    if (existing.supportsRange || segment.completed) segment
                    else segment.copy(currentOffset = segment.startByte)
                }
                record = existing.copy(
                    url = url, downloadedBytes = segments.sumOf { it.currentOffset - it.startByte },
                    status = EngineStatus.DOWNLOADING, errorMessage = null, updatedAtMs = now,
                )
            }
            if (refreshed || existing.url != url) store.savePlan(record, segments) else store.updateStatus(record)
        } else {
            if (!destinationDir.mkdirs() && !destinationDir.isDirectory) {
                throw IOException("Cannot create download directory")
            }
            val finalFile = uniqueFile(destinationDir, targetName)
            val partFile = File(destinationDir, "${finalFile.name}.lpart")
            segments = SegmentPlanner.planSegments(result.totalBytes, result.supportsRange, maxSegments).map {
                SegmentRecord(id, it.index, it.start, it.end)
            }
            record = DownloadRecord(
                id, url, finalFile.name, partFile.absolutePath, finalFile.absolutePath,
                result.totalBytes, 0L, result.supportsRange, segments.size, result.etag,
                result.lastModified, EngineStatus.DOWNLOADING, null, existing?.createdAtMs ?: now, now,
                source = source ?: existing?.source,
            )
            store.savePlan(record, segments)
        }

        try {
            downloadPlan(record, segments, result.finalUrl, maxSegments, validateFirstRange, onProgress)
        } catch (_: RangeIgnoredException) {
            currentCoroutineContext().ensureActive()
            val fullDownload = record.copy(downloadedBytes = 0L, supportsRange = false, segmentCount = 1)
            val fullPlan = listOf(SegmentRecord(id, 0, 0L, (record.totalBytes - 1L).coerceAtLeast(-1L)))
            store.savePlan(fullDownload, fullPlan)
            onProgress(fullDownload.toProgress())
            downloadPlan(fullDownload, fullPlan, result.finalUrl, maxSegments, false, onProgress)
        }
    }

    private suspend fun downloadPlan(
        record: DownloadRecord,
        segments: List<SegmentRecord>,
        finalUrl: String,
        maxSegments: Int,
        validateFirstRange: Boolean,
        onProgress: (DownloadProgress) -> Unit,
    ): DownloadRecord {
        val partFile = File(record.partFilePath)
        val downloaded = AtomicLong(record.downloadedBytes)
        val active = AtomicInteger()
        val startedAt = System.nanoTime()
        val lastEmit = AtomicLong(startedAt)
        val splitLock = Any()
        val persistenceMutex = Mutex()
        val mutableSegments = segments.map {
            MutableSegment(
                segmentIndex = it.segmentIndex,
                startByte = it.startByte,
                endByte = it.endByte,
                currentOffset = it.currentOffset,
                safeZone = it.currentOffset - 1L,
                completed = it.completed,
            )
        }.toMutableList()
        val nextSegmentIndex = AtomicInteger((mutableSegments.maxOfOrNull { it.segmentIndex } ?: -1) + 1)
        val totalSegmentsCount = AtomicInteger(mutableSegments.size)
        val maxTotalSegments = if (record.supportsRange) maxOf(mutableSegments.size, maxSegments * 2) else mutableSegments.size

        try {
            RandomAccessFile(partFile, "rw").use { raf ->
                raf.channel.use { channel ->
                    if (record.totalBytes > 0L && raf.length() != record.totalBytes) {
                        raf.setLength(record.totalBytes)
                    } else if (!record.supportsRange && record.totalBytes <= 0L && segments.any { !it.completed }) {
                        raf.setLength(0L)
                    }
                    coroutineScope {
                        val initialPending = synchronized(splitLock) { mutableSegments.filterNot { it.completed } }
                        val firstRangeReady = if (validateFirstRange && initialPending.size > 1) {
                            CompletableDeferred<Unit>()
                        } else {
                            null
                        }
                        initialPending.mapIndexed { index, initialSegment ->
                            async {
                                if (index > 0) firstRangeReady?.await()
                                val onResponseReady: (() -> Unit)? = if (index == 0 && firstRangeReady != null) {
                                    { firstRangeReady.complete(Unit) }
                                } else {
                                    null
                                }
                                var currentSeg: MutableSegment? = initialSegment
                                while (currentSeg != null) {
                                    active.incrementAndGet()
                                    try {
                                        transfer(
                                            record, finalUrl, currentSeg, channel, downloaded,
                                            splitLock, persistenceMutex,
                                            onResponseReady,
                                        ) {
                                            val time = System.nanoTime()
                                            val previous = lastEmit.get()
                                            if (time - previous >= 250_000_000 && lastEmit.compareAndSet(previous, time)) {
                                                val bytes = downloaded.get()
                                                val speed = ((bytes - record.downloadedBytes) * 1e9 / (time - startedAt)).toLong()
                                                onProgress(record.toProgress(bytes, speed, active.get(), totalSegmentsCount.get()))
                                            }
                                        }
                                    } finally {
                                        active.decrementAndGet()
                                    }
                                    currentSeg = tryStealWork(
                                        record,
                                        mutableSegments,
                                        splitLock,
                                        persistenceMutex,
                                        totalSegmentsCount,
                                        maxTotalSegments,
                                        nextSegmentIndex,
                                    )
                                }
                            }
                        }.awaitAll()
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            Files.move(partFile.toPath(), File(record.finalFilePath).toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (failure: Exception) {
            val paused = failure is CancellationException || !currentCoroutineContext().isActive
            if (failure is RangeIgnoredException && !paused) throw failure
            val stopped = record.copy(
                downloadedBytes = downloaded.get(),
                segmentCount = totalSegmentsCount.get(),
                status = if (paused) EngineStatus.PAUSED else EngineStatus.FAILED,
                errorMessage = if (paused) null else failure.message,
                updatedAtMs = System.currentTimeMillis(),
            )
            withContext(NonCancellable) {
                store.updateStatus(stopped)
                onProgress(stopped.toProgress())
            }
            if (paused) currentCoroutineContext().ensureActive()
            throw failure
        }

        val completed = record.copy(
            downloadedBytes = downloaded.get(),
            segmentCount = totalSegmentsCount.get(),
            status = EngineStatus.COMPLETED,
            updatedAtMs = System.currentTimeMillis(),
        )
        withContext(NonCancellable) {
            store.complete(completed)
            onProgress(completed.toProgress())
        }
        return completed
    }

    private suspend fun tryStealWork(
        record: DownloadRecord,
        mutableSegments: MutableList<MutableSegment>,
        splitLock: Any,
        persistenceMutex: Mutex,
        totalSegmentsCount: AtomicInteger,
        maxTotalSegments: Int,
        nextSegmentIndex: AtomicInteger,
    ): MutableSegment? {
        if (!record.supportsRange || totalSegmentsCount.get() >= maxTotalSegments) return null
        return persistenceMutex.withLock {
            var candidateRef: MutableSegment? = null
            var oldEnd = 0L
            val pair = synchronized(splitLock) {
                if (totalSegmentsCount.get() >= maxTotalSegments) return@synchronized null
                val candidate = mutableSegments
                    .filter { !it.completed && it.endByte > 0L }
                    .maxByOrNull { seg ->
                        val baseSafe = maxOf(seg.safeZone, seg.currentOffset - 1L)
                        seg.endByte - baseSafe
                    } ?: return@synchronized null
                val baseSafe = maxOf(candidate.safeZone, candidate.currentOffset - 1L)
                val delta = candidate.endByte - baseSafe
                val half = delta / 2L
                if (half < minSplitBytes) return@synchronized null
                val newEnd = baseSafe + half
                if (newEnd + 1L > candidate.endByte) return@synchronized null
                oldEnd = candidate.endByte
                candidateRef = candidate
                candidate.endByte = newEnd
                val stolen = MutableSegment(
                    segmentIndex = nextSegmentIndex.getAndIncrement(),
                    startByte = newEnd + 1L,
                    endByte = oldEnd,
                    currentOffset = newEnd + 1L,
                    safeZone = newEnd,
                    completed = false,
                )
                mutableSegments.add(stolen)
                totalSegmentsCount.incrementAndGet()
                Triple(candidate.toRecord(record.id), stolen.toRecord(record.id), stolen)
            } ?: return@withLock null

            try {
                store.upsertSegments(listOf(pair.first, pair.second))
            } catch (failure: Throwable) {
                synchronized(splitLock) {
                    candidateRef?.endByte = oldEnd
                    mutableSegments.remove(pair.third)
                    totalSegmentsCount.decrementAndGet()
                }
                throw failure
            }
            pair.third
        }
    }

    private suspend fun transfer(
        record: DownloadRecord,
        url: String,
        segment: MutableSegment,
        channel: FileChannel,
        downloaded: AtomicLong,
        splitLock: Any,
        persistenceMutex: Mutex,
        onResponseReady: (() -> Unit)?,
        emitProgress: () -> Unit,
    ) {
        var writePos = if (record.supportsRange) segment.currentOffset else 0L
        val buffer = ByteArray(effectiveBufferSize)
        val bytes = ByteBuffer.wrap(buffer)
        var buffered = 0
        var finished = false

        suspend fun checkpoint(completed: Boolean = false) {
            if (buffered > 0) {
                val start = writePos
                bytes.clear()
                bytes.limit(buffered)
                while (bytes.hasRemaining()) {
                    writePos += channel.write(bytes, writePos)
                }
                buffered = 0
                downloaded.addAndGet(writePos - start)
            }
            persistenceMutex.withLock {
                val segRecord = synchronized(splitLock) {
                    segment.currentOffset = writePos
                    if (completed) segment.completed = true
                    segment.toRecord(record.id)
                }
                store.updateSegmentProgress(segRecord)
            }
        }

        val initialSegEnd = synchronized(splitLock) { segment.endByte }
        if (record.supportsRange && writePos > initialSegEnd) {
            synchronized(splitLock) {
                segment.completed = true
                segment.currentOffset = writePos
            }
            store.updateSegmentProgress(segment.toRecord(record.id))
            return
        }
        if (!record.supportsRange) {
            store.updateSegmentProgress(segment.toRecord(record.id))
        }

        val attempts = maxRetries.coerceAtLeast(1)
        for (attempt in 1..attempts) {
            currentCoroutineContext().ensureActive()
            val segEnd = synchronized(splitLock) { segment.endByte }
            val ranged = record.supportsRange && segEnd >= writePos
            if (record.supportsRange && writePos > segEnd) {
                synchronized(splitLock) {
                    segment.completed = true
                    segment.currentOffset = writePos
                }
                store.updateSegmentProgress(segment.toRecord(record.id))
                return
            }
            if (!ranged && writePos != 0L) {
                // Non-ranged retry restarts from byte 0; discard what the failed attempt counted.
                downloaded.addAndGet(-writePos)
                writePos = 0L
                buffered = 0
                bytes.clear()
                synchronized(splitLock) { segment.currentOffset = 0L }
            }

            val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
            if (ranged) {
                request.header("Range", "bytes=$writePos-$segEnd")
                val ifRange = record.etag?.takeIf { it.isNotBlank() } ?: record.lastModified?.takeIf { it.isNotBlank() }
                if (ifRange != null) {
                    request.header("If-Range", ifRange)
                }
            }

            try {
                client.newCall(request.build()).useResponse { response ->
                    if (ranged && response.code == 200) throw RangeIgnoredException()
                    val expectedCode = if (ranged) 206 else 200
                    if (response.code != expectedCode) {
                        val msg = "Unexpected HTTP ${response.code}, expected $expectedCode"
                        if (response.code in NON_RETRYABLE_HTTP_CODES) {
                            throw NonRetryableDownloadException(msg)
                        }
                        throw IOException(msg)
                    }
                    val responseEtag = response.header("ETag")
                    val responseModified = response.header("Last-Modified")
                    if (record.etag != null && responseEtag != null && record.etag != responseEtag) {
                        throw NonRetryableDownloadException("Download ETag changed during transfer")
                    }
                    if (record.etag == null && record.lastModified != null && responseModified != null &&
                        record.lastModified != responseModified
                    ) {
                        throw NonRetryableDownloadException("Download Last-Modified changed during transfer")
                    }
                    if (ranged) {
                        val parsed = parseContentRange(response.header("Content-Range"))
                        if (parsed == null || parsed.start != writePos || parsed.end < writePos) {
                            throw NonRetryableDownloadException("Invalid download Content-Range start")
                        }
                        if (record.totalBytes > 0L && parsed.total != null && parsed.total != record.totalBytes) {
                            throw NonRetryableDownloadException("Invalid download Content-Range total")
                        }
                    }
                    if (response.header("Content-Type")?.contains("text/html", ignoreCase = true) == true &&
                        record.fileName.substringAfterLast('.', "").lowercase() in MEDIA_EXTENSIONS
                    ) {
                        throw NonRetryableDownloadException("Link expired or login required (HTML response)")
                    }

                    val body = response.body ?: throw IOException("Missing download body")
                    val length = body.contentLength()
                    if (!ranged && record.totalBytes >= 0L && length > record.totalBytes) {
                        throw NonRetryableDownloadException("Download length changed during transfer")
                    }
                    val source = body.source()
                    onResponseReady?.invoke()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val currentEndExclusive = synchronized(splitLock) {
                            val end = segment.endByte
                            if (ranged && end >= 0L) {
                                val targetSafe = minOf(end, writePos + buffered + safeZoneBytes)
                                if (targetSafe > segment.safeZone) segment.safeZone = targetSafe
                                end + 1L
                            } else {
                                record.totalBytes
                            }
                        }
                        val remainingAllowed = if (currentEndExclusive >= 0L) {
                            (currentEndExclusive - (writePos + buffered)).coerceAtLeast(0L)
                        } else {
                            Long.MAX_VALUE
                        }
                        if (remainingAllowed == 0L) break

                        val maxToRead = minOf((buffer.size - buffered).toLong(), remainingAllowed).toInt()
                        val read = source.read(buffer, buffered, maxToRead)
                        if (read == -1) break
                        if (read > 0) rateLimiter?.acquire(read)
                        buffered += read
                        if (buffered == buffer.size) {
                            checkpoint()
                            emitProgress()
                        }
                    }

                    val finalEndExclusive = synchronized(splitLock) {
                        if (ranged && segment.endByte >= 0L) {
                            segment.endByte + 1L
                        } else {
                            record.totalBytes
                        }
                    }
                    if (finalEndExclusive >= 0L && writePos + buffered < finalEndExclusive) {
                        checkpoint()
                        throw IOException("Download ended before expected length")
                    }
                    if (!ranged && finalEndExclusive >= 0L && !source.exhausted()) {
                        throw NonRetryableDownloadException("Download exceeded expected length")
                    }
                    finished = true
                    checkpoint(completed = true)
                    emitProgress()
                }
                return
            } catch (failure: Exception) {
                if (failure is RangeIgnoredException) throw failure
                if (failure is CancellationException || !currentCoroutineContext().isActive) {
                    withContext(NonCancellable) { checkpoint(completed = finished) }
                    currentCoroutineContext().ensureActive()
                    throw failure
                }
                if (failure is NonRetryableDownloadException || attempt >= attempts) {
                    withContext(NonCancellable) { checkpoint(completed = finished) }
                    throw failure
                }
                withContext(NonCancellable) { checkpoint(completed = false) }
                val delayMs = minOf(retryBaseDelayMs shl (attempt - 1), 10_000L)
                delay(delayMs)
            }
        }
    }

    private fun uniqueFile(directory: File, requestedName: String): File {
        val leaf = requestedName.substringAfterLast('/').substringAfterLast('\\')
        val sanitized = leaf.replace(Regex("""[\p{Cntrl}<>:"/\\|?*]"""), "_").trim().trimEnd('.')
            .ifBlank { "download.bin" }
        val reserved = Regex("""(?i)^(CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³])$""")
        val name = if (reserved.matches(sanitized.substringBefore('.').trimEnd())) "_$sanitized" else sanitized
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        var candidate = File(directory, name)
        var suffix = 1
        // createNewFile on the .lpart reserves the name atomically.
        while (candidate.exists() || !File(directory, "${candidate.name}.lpart").createNewFile()) {
            candidate = File(directory, "${name.substring(0, dot)} (${suffix++})${name.substring(dot)}")
        }
        return candidate
    }

    private fun DownloadRecord.toProgress(
        bytes: Long = downloadedBytes,
        speed: Long = 0L,
        active: Int = 0,
        segments: Int = segmentCount,
    ) = DownloadProgress(id, status, bytes, totalBytes, speed, active, errorMessage)

    private companion object {
        val MEDIA_EXTENSIONS = setOf("mp4", "jpg", "jpeg", "png", "webp", "webm", "m4v", "mov", "mp3", "m4a")
        val NON_RETRYABLE_HTTP_CODES = setOf(401, 403, 404, 410, 416)
    }
}
