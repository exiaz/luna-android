package com.luna.android.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Upsert
    suspend fun upsertDownload(entity: DownloadEntity)

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getDownload(id: String): DownloadEntity?

    @Query("SELECT * FROM downloads ORDER BY createdAtMs DESC")
    fun observeDownloads(): Flow<List<DownloadEntity>>

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteDownload(id: String)

    @Insert
    suspend fun insertSegments(segments: List<DownloadSegmentEntity>)

    @Query("SELECT * FROM download_segments WHERE downloadId = :downloadId ORDER BY segmentIndex")
    suspend fun getSegments(downloadId: String): List<DownloadSegmentEntity>

    @Query(
        """
        UPDATE download_segments SET currentOffset = :currentOffset, completed = :completed
        WHERE downloadId = :downloadId AND segmentIndex = :segmentIndex
        """,
    )
    suspend fun updateSegmentProgress(
        downloadId: String,
        segmentIndex: Int,
        currentOffset: Long,
        completed: Boolean,
    )

    @Query("DELETE FROM download_segments WHERE downloadId = :downloadId")
    suspend fun deleteSegments(downloadId: String)

    @Query(
        """
        UPDATE downloads
        SET status = :status, downloadedBytes = :downloadedBytes, errorMessage = :errorMessage,
            updatedAtMs = :updatedAtMs
        WHERE id = :id
        """,
    )
    suspend fun updateStatus(
        id: String,
        status: String,
        downloadedBytes: Long,
        errorMessage: String?,
        updatedAtMs: Long,
    )

    @Upsert
    suspend fun insertHistory(history: DownloadHistoryEntity)

    @Query("SELECT * FROM history ORDER BY completedAtMs DESC")
    fun observeHistory(): Flow<List<DownloadHistoryEntity>>

    @Transaction
    suspend fun savePlan(download: DownloadEntity, segments: List<DownloadSegmentEntity>) {
        upsertDownload(download)
        deleteSegments(download.id)
        insertSegments(segments)
    }

    @Transaction
    suspend fun complete(download: DownloadEntity, history: DownloadHistoryEntity) {
        upsertDownload(download)
        insertHistory(history)
    }
}
