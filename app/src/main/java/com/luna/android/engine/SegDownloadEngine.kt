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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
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
) {
    private val effectiveBufferSize = bufferSizeBytes.coerceIn(64 * 1024, 512 * 1024)

    suspend fun download(
        id: String,
        url: String,
        destinationDir: File,
        fileName: String? = null,
        maxSegments: Int = 8,
        onProgress: (DownloadProgress) -> Unit = {},
    ): DownloadRecord = withContext(Dispatchers.IO) {
        val existing = store.getDownload(id)
        val existingSegments = store.getSegments(id)
        val result = probe.probe(url)
        val now = System.currentTimeMillis()
        val record: DownloadRecord
        val segments: List<SegmentRecord>

        if (existing != null && File(existing.partFilePath).exists() && existingSegments.isNotEmpty()) {
            val etagChanged = existing.etag != null && result.etag != null && existing.etag != result.etag
            val modifiedChanged = existing.etag == null && existing.lastModified != null &&
                result.lastModified != null && existing.lastModified != result.lastModified
            if (etagChanged || modifiedChanged) {
                val expired = existing.copy(
                    status = EngineStatus.LINK_EXPIRED, errorMessage = "Link expired", updatedAtMs = now,
                )
                store.updateStatus(expired)
                onProgress(expired.toProgress())
                return@withContext expired
            }

            segments = existingSegments.map { segment ->
                if (existing.supportsRange || segment.completed) segment
                else segment.copy(currentOffset = segment.startByte)
            }
            record = existing.copy(
                url = url,
                downloadedBytes = segments.sumOf { it.currentOffset - it.startByte },
                status = EngineStatus.DOWNLOADING,
                errorMessage = null,
                updatedAtMs = now,
            )
            store.updateStatus(record)
        } else {
            if (!destinationDir.mkdirs() && !destinationDir.isDirectory) {
                throw IOException("Cannot create download directory")
            }
            val urlFileName = result.finalUrl.toHttpUrl().pathSegments.lastOrNull()?.takeIf(String::isNotBlank)
            val finalFile = uniqueFile(destinationDir, fileName ?: result.suggestedFileName ?: urlFileName ?: "download.bin")
            val partFile = File(destinationDir, "${finalFile.name}.lpart")
            segments = SegmentPlanner.planSegments(result.totalBytes, result.supportsRange, maxSegments).map {
                SegmentRecord(id, it.index, it.start, it.end)
            }
            record = DownloadRecord(
                id, url, finalFile.name, partFile.absolutePath, finalFile.absolutePath,
                result.totalBytes, 0L, result.supportsRange, segments.size, result.etag,
                result.lastModified, EngineStatus.DOWNLOADING, null, now, now,
            )
            store.savePlan(record, segments)
        }

        val partFile = File(record.partFilePath)
        val downloaded = AtomicLong(record.downloadedBytes)
        val active = AtomicInteger()
        val startedAt = System.nanoTime()
        val lastEmit = AtomicLong(startedAt)
        try {
            RandomAccessFile(partFile, "rw").use { raf ->
                raf.channel.use { channel ->
                    if (record.totalBytes > 0L && raf.length() != record.totalBytes) {
                        raf.setLength(record.totalBytes)
                    } else if (!record.supportsRange && record.totalBytes <= 0L && segments.any { !it.completed }) {
                        raf.setLength(0L)
                    }
                    coroutineScope {
                        segments.filterNot { it.completed }.map { segment ->
                            async {
                                active.incrementAndGet()
                                try {
                                    transfer(record, result.finalUrl, segment, channel, downloaded) {
                                        val time = System.nanoTime()
                                        val previous = lastEmit.get()
                                        if (time - previous >= 250_000_000 && lastEmit.compareAndSet(previous, time)) {
                                            val bytes = downloaded.get()
                                            val speed = ((bytes - record.downloadedBytes) * 1e9 / (time - startedAt)).toLong()
                                            onProgress(record.toProgress(bytes, speed, active.get()))
                                        }
                                    }
                                } finally {
                                    active.decrementAndGet()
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
            val stopped = record.copy(
                downloadedBytes = downloaded.get(),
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
            status = EngineStatus.COMPLETED,
            updatedAtMs = System.currentTimeMillis(),
        )
        withContext(NonCancellable) {
            store.complete(completed)
            onProgress(completed.toProgress())
        }
        completed
    }

    private suspend fun transfer(
        record: DownloadRecord,
        url: String,
        segment: SegmentRecord,
        channel: FileChannel,
        downloaded: AtomicLong,
        emitProgress: () -> Unit,
    ) {
        val ranged = record.supportsRange && segment.endByte >= segment.currentOffset
        if (record.supportsRange && !ranged) {
            store.updateSegmentProgress(segment.copy(completed = true))
            return
        }
        var writePos = if (ranged) segment.currentOffset else 0L
        val endExclusive = if (ranged) segment.endByte + 1L else record.totalBytes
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
            store.updateSegmentProgress(segment.copy(currentOffset = writePos, completed = completed))
        }

        if (!ranged) store.updateSegmentProgress(segment.copy(currentOffset = writePos))
        val request = Request.Builder().url(url).header("Accept-Encoding", "identity")
        if (ranged) request.header("Range", "bytes=$writePos-${segment.endByte}")
        try {
            client.newCall(request.build()).useResponse { response ->
                val expectedCode = if (ranged) 206 else 200
                if (response.code != expectedCode) throw IOException("Unexpected HTTP ${response.code}, expected $expectedCode")
                if (ranged) {
                    val range = CONTENT_RANGE.matchEntire(response.header("Content-Range").orEmpty())
                    if (range?.groupValues?.get(1)?.toLongOrNull() != writePos) {
                        throw IOException("Invalid download Content-Range start")
                    }
                }
                val source = response.body?.source() ?: throw IOException("Missing download body")
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = source.read(buffer, buffered, buffer.size - buffered)
                    if (read == -1) break
                    if (read > 0) rateLimiter?.acquire(read)
                    if (endExclusive >= 0L && buffered.toLong() + read > endExclusive - writePos) {
                        throw IOException("Download exceeded expected length")
                    }
                    buffered += read
                    if (buffered == buffer.size) {
                        checkpoint()
                        emitProgress()
                    }
                }
                if (endExclusive >= 0L && writePos + buffered != endExclusive) {
                    checkpoint()
                    throw IOException("Download ended before expected length")
                }
                finished = true
                checkpoint(completed = true)
                emitProgress()
            }
        } catch (failure: Exception) {
            if (failure is CancellationException || !currentCoroutineContext().isActive) {
                withContext(NonCancellable) { checkpoint(completed = finished) }
                currentCoroutineContext().ensureActive()
            }
            throw failure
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
        while (candidate.exists() || File(directory, "${candidate.name}.lpart").exists()) {
            candidate = File(directory, "${name.substring(0, dot)} (${suffix++})${name.substring(dot)}")
        }
        return candidate
    }

    private fun DownloadRecord.toProgress(
        bytes: Long = downloadedBytes,
        speed: Long = 0L,
        active: Int = 0,
    ) = DownloadProgress(id, status, bytes, totalBytes, speed, active, errorMessage)
}
