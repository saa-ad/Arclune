package com.arclune.data.sources

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.data.db.SavedProviderTrackDao
import com.arclune.domain.provider.MusicProvider
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.Provides
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SourcesModule {

    @Provides
    @Singleton
    fun provideSavedProviderTrackDataSource(
        dao: SavedProviderTrackDao,
        providers: List<@JvmSuppressWildcards MusicProvider>,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher
    ): SavedProviderTrackDataSource = SavedProviderTrackDataSource(dao, providers, ioDispatcher)
}