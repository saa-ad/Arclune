package com.arclune.domain.usecase

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.repository.DownloadRepository
import javax.inject.Inject

class GetDownloadCapabilityUseCase @Inject constructor(
    private val downloadRepository: DownloadRepository
) {
    suspend operator fun invoke(item: DiscoveryItem): DownloadCapability =
        downloadRepository.getDownloadCapability(item)
}
