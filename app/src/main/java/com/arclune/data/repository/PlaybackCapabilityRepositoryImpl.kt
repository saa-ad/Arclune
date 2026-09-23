package com.arclune.data.repository

import android.content.Context
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.data.playback.AuthorizedPlaybackSource
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.repository.PlaybackCapabilityRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaybackCapabilityRepositoryImpl @Inject constructor(
    private val authorizedPlaybackSource: AuthorizedPlaybackSource,
    @ApplicationContext private val context: Context,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : PlaybackCapabilityRepository {

    override suspend fun getPlaybackCapability(item: DiscoveryItem): PlaybackCapability =
        withContext(ioDispatcher) {
            authorizedPlaybackSource.getCapability(item)
        }
}