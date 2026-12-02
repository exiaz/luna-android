package com.luna.android.data.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.luna.android.engine.DownloadSource

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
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
    val status: String,
    val errorMessage: String?,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val publishedFolder: String? = null,
    val contentUri: String? = null,
    @Embedded(prefix = "source_") val source: DownloadSource? = null,
)

@Entity(
    tableName = "download_segments",
    foreignKeys = [
        ForeignKey(
            entity = DownloadEntity::class,
            parentColumns = ["id"],
            childColumns = ["downloadId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("downloadId")],
)
data class DownloadSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val downloadId: String,
    val segmentIndex: Int,
    val startByte: Long,
    val endByte: Long,
    val currentOffset: Long,
    val completed: Boolean,
)

@Entity(tableName = "history")
data class DownloadHistoryEntity(
    @PrimaryKey val id: String,
    val url: String,
    val fileName: String,
    val finalFilePath: String,
    val totalBytes: Long,
    val completedAtMs: Long,
)
