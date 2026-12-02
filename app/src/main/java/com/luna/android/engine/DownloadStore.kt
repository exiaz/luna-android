package com.luna.android.engine

import com.luna.android.data.db.DownloadDao
import com.luna.android.data.db.DownloadEntity
import com.luna.android.data.db.DownloadHistoryEntity
import com.luna.android.data.db.DownloadSegmentEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map

enum class EngineStatus { QUEUED, PROBING, DOWNLOADING, PAUSED, COMPLETED, LINK_EXPIRED, FAILED }

data class DownloadSource(
    val postUrl: String,
    val videoWidth: Int? = null,
    val videoHeight: Int? = null,
    val isVideo: Boolean? = null,
)

data class DownloadRecord(
    val id: String,
    val url: String,
    val fileName: String,
    val partFilePath: String,
    val finalFilePath: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val supportsRange: Boolean,
    val segmentCount: Int,
    val etag: String?,
    val lastModified: String?,
    val status: EngineStatus,
    val errorMessage: String?,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val publishedFolder: String? = null,
    val contentUri: String? = null,
    val source: DownloadSource? = null,
)

data class SegmentRecord(
    val downloadId: String,
    val segmentIndex: Int,
    val startByte: Long,
    val endByte: Long,
    val currentOffset: Long = startByte,
    val completed: Boolean = false,
)

interface DownloadStore {
    fun observeDownloads(): Flow<List<DownloadRecord>>
    suspend fun deleteDownload(id: String)
    suspend fun getDownload(id: String): DownloadRecord?
    suspend fun getSegments(downloadId: String): List<SegmentRecord>
    suspend fun savePlan(download: DownloadRecord, segments: List<SegmentRecord>)
    suspend fun upsertSegments(segments: List<SegmentRecord>)
    suspend fun updateSegmentProgress(segment: SegmentRecord)
    suspend fun updateStatus(download: DownloadRecord)
    suspend fun complete(download: DownloadRecord)
}

class RoomDownloadStore(private val dao: DownloadDao) : DownloadStore {
    override fun observeDownloads(): Flow<List<DownloadRecord>> =
        dao.observeDownloads().map { downloads -> downloads.map { it.toRecord() } }

    override suspend fun deleteDownload(id: String) = dao.deleteDownload(id)

    override suspend fun getDownload(id: String): DownloadRecord? = dao.getDownload(id)?.toRecord()

    override suspend fun getSegments(downloadId: String): List<SegmentRecord> =
        dao.getSegments(downloadId).map {
            SegmentRecord(
                it.downloadId, it.segmentIndex, it.startByte, it.endByte, it.currentOffset, it.completed,
            )
        }

    override suspend fun savePlan(download: DownloadRecord, segments: List<SegmentRecord>) {
        dao.savePlan(download.toEntity(), segments.map {
            DownloadSegmentEntity(
                downloadId = it.downloadId,
                segmentIndex = it.segmentIndex,
                startByte = it.startByte,
                endByte = it.endByte,
                currentOffset = it.currentOffset,
                completed = it.completed,
            )
        })
    }

    override suspend fun updateSegmentProgress(segment: SegmentRecord) {
        dao.updateSegmentProgress(
            segment.downloadId, segment.segmentIndex, segment.currentOffset, segment.completed,
        )
    }

    override suspend fun upsertSegments(segments: List<SegmentRecord>) {
        if (segments.isEmpty()) return
        dao.upsertSegments(segments.map {
            DownloadSegmentEntity(
                downloadId = it.downloadId,
                segmentIndex = it.segmentIndex,
                startByte = it.startByte,
                endByte = it.endByte,
                currentOffset = it.currentOffset,
                completed = it.completed,
            )
        })
    }

    override suspend fun updateStatus(download: DownloadRecord) {
        dao.updateStatus(
            download.id, download.status.name, download.downloadedBytes,
            download.errorMessage, download.updatedAtMs,
        )
    }

    override suspend fun complete(download: DownloadRecord) {
        dao.complete(download.toEntity(), download.run {
            DownloadHistoryEntity(id, url, fileName, finalFilePath, downloadedBytes, updatedAtMs)
        })
    }

    private fun DownloadEntity.toRecord() = DownloadRecord(
        id, url, fileName, partFilePath, finalFilePath, totalBytes, downloadedBytes,
        supportsRange, segmentCount, etag, lastModified, EngineStatus.valueOf(status),
        errorMessage, createdAtMs, updatedAtMs, publishedFolder, contentUri, source,
    )

    private fun DownloadRecord.toEntity() = DownloadEntity(
        id, url, fileName, partFilePath, finalFilePath, totalBytes, downloadedBytes,
        supportsRange, segmentCount, etag, lastModified, status.name, errorMessage, createdAtMs, updatedAtMs,
        publishedFolder, contentUri, source,
    )
}

class InMemoryDownloadStore : DownloadStore {
    private data class Entry(val download: DownloadRecord, val segments: List<SegmentRecord>)

    private val lock = Any()
    private val downloads = mutableMapOf<String, Entry>()
    private val history = mutableMapOf<String, DownloadRecord>()
    private val observedDownloads = MutableStateFlow<List<DownloadRecord>>(emptyList())

    override fun observeDownloads(): Flow<List<DownloadRecord>> = observedDownloads.asStateFlow()

    override suspend fun deleteDownload(id: String) {
        synchronized(lock) {
            downloads.remove(id)
            publishDownloads()
        }
    }

    override suspend fun getDownload(id: String): DownloadRecord? =
        synchronized(lock) { downloads[id]?.download }

    override suspend fun getSegments(downloadId: String): List<SegmentRecord> =
        synchronized(lock) { downloads[downloadId]?.segments.orEmpty() }

    override suspend fun savePlan(download: DownloadRecord, segments: List<SegmentRecord>) {
        synchronized(lock) {
            downloads[download.id] = Entry(download, segments.sortedBy { it.segmentIndex })
            publishDownloads()
        }
    }

    override suspend fun updateSegmentProgress(segment: SegmentRecord) {
        synchronized(lock) {
            downloads.computeIfPresent(segment.downloadId) { _, entry ->
                entry.copy(segments = entry.segments.map {
                    if (it.segmentIndex == segment.segmentIndex) segment else it
                })
            }
        }
    }

    override suspend fun upsertSegments(segments: List<SegmentRecord>) {
        if (segments.isEmpty()) return
        synchronized(lock) {
            val downloadId = segments.first().downloadId
            downloads.computeIfPresent(downloadId) { _, entry ->
                val byIndex = entry.segments.associateBy { it.segmentIndex }.toMutableMap()
                for (seg in segments) {
                    byIndex[seg.segmentIndex] = seg
                }
                entry.copy(segments = byIndex.values.sortedBy { it.segmentIndex })
            }
        }
    }

    override suspend fun updateStatus(download: DownloadRecord) {
        synchronized(lock) {
            if (downloads.replaceDownload(download)) publishDownloads()
        }
    }

    override suspend fun complete(download: DownloadRecord) {
        synchronized(lock) {
            history[download.id] = download
            if (downloads.replaceDownload(download)) publishDownloads()
        }
    }

    fun getHistory(id: String): DownloadRecord? = synchronized(lock) { history[id] }

    private fun MutableMap<String, Entry>.replaceDownload(download: DownloadRecord): Boolean {
        val entry = this[download.id] ?: return false
        this[download.id] = entry.copy(download = download)
        return true
    }

    private fun publishDownloads() {
        observedDownloads.value = downloads.values.map { it.download }.sortedByDescending { it.createdAtMs }
    }
}
