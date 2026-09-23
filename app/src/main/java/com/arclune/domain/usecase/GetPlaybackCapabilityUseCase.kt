package com.arclune.domain.usecase

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.repository.PlaybackCapabilityRepository
import javax.inject.Inject

class GetPlaybackCapabilityUseCase @Inject constructor(
    private val playbackCapabilityRepository: PlaybackCapabilityRepository
) {
    suspend operator fun invoke(item: DiscoveryItem): PlaybackCapability =
        playbackCapabilityRepository.getPlaybackCapability(item)
}