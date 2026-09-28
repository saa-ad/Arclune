package com.arclune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    fun observeById(id: Long): Flow<DownloadEntity?>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE provider = :provider AND providerItemId = :providerItemId LIMIT 1")
    suspend fun findByProviderItem(provider: String, providerItemId: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: DownloadEntity): Long

    @Upsert
    suspend fun upsert(entity: DownloadEntity): Long

    @Query("UPDATE downloads SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, updatedAt: Long)

    @Query("UPDATE downloads SET status = :status, progress = :progress, downloadedBytes = :downloadedBytes, totalBytes = :totalBytes, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateProgress(id: Long, status: String, progress: Int, downloadedBytes: Long, totalBytes: Long?, updatedAt: Long)

    @Query("UPDATE downloads SET status = :status, errorMessage = :error, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateFailed(id: Long, status: String, error: String?, updatedAt: Long)

    @Query("UPDATE downloads SET status = :status, destinationPath = :path, localAudioUri = :localAudioUri, localArtworkUri = :localArtworkUri, isDownloaded = :isDownloaded, progress = 100, downloadedBytes = :totalBytes, totalBytes = :totalBytes, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateCompleted(
        id: Long,
        status: String,
        path: String?,
        localAudioUri: String?,
        localArtworkUri: String?,
        isDownloaded: Boolean,
        totalBytes: Long?,
        updatedAt: Long
    )

    suspend fun updateCompleted(id: Long, status: String, path: String?, totalBytes: Long?, updatedAt: Long) {
        val audioUri = path?.let { "file://$it" }
        updateCompleted(
            id = id,
            status = status,
            path = path,
            localAudioUri = audioUri,
            localArtworkUri = null,
            isDownloaded = true,
            totalBytes = totalBytes,
            updatedAt = updatedAt
        )
    }

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM downloads")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM downloads")
    suspend fun count(): Int

    @Query("SELECT * FROM downloads WHERE status IN (:statuses) ORDER BY createdAt ASC")
    suspend fun getByStatuses(statuses: List<String>): List<DownloadEntity>
}
