package com.arclune.domain.repository

import com.arclune.data.db.AppUsageSessionEntity
import com.arclune.data.db.PlaybackSessionEntity
import com.arclune.domain.model.ActivityPeriod
import com.arclune.domain.model.ListeningInsights
import kotlinx.coroutines.flow.Flow

interface ActivityStatsRepository {
    fun observeInsights(period: ActivityPeriod): Flow<ListeningInsights>
    suspend fun recordPlaybackSession(session: PlaybackSessionEntity): Long
    suspend fun recordAppUsageSession(session: AppUsageSessionEntity): Long
}
