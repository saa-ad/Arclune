package com.arclune.domain.repository

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadCapability
import kotlinx.coroutines.flow.Flow

interface DownloadRepository {
    fun observeDownloads(): Flow<List<Download>>
    fun observeDownload(id: Long): Flow<Download?>
    suspend fun getDownloadCapability(item: DiscoveryItem): DownloadCapability
    suspend fun enqueue(item: DiscoveryItem): Long
    suspend fun pause(id: Long)
    suspend fun cancel(id: Long)
    suspend fun retry(id: Long)
    suspend fun remove(id: Long)
    suspend fun clearCompleted()
}
