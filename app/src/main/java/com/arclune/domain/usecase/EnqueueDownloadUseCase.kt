package com.arclune.domain.usecase

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.repository.DownloadRepository
import javax.inject.Inject

class EnqueueDownloadUseCase @Inject constructor(
    private val downloadRepository: DownloadRepository
) {
    suspend operator fun invoke(item: DiscoveryItem): Long =
        downloadRepository.enqueue(item)
}
