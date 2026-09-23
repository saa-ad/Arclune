package com.arclune.domain.repository

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability

interface PlaybackCapabilityRepository {
    suspend fun getPlaybackCapability(item: DiscoveryItem): PlaybackCapability
}