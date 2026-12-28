package com.arclune.data.sources

import android.content.Context
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.platform.PermissionManager
import com.arclune.data.db.SavedProviderTrackDao
import com.arclune.data.media.MediaStoreContentObserver
import com.arclune.data.media.MediaStoreObserver
import com.arclune.domain.provider.MusicProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SourcesModule {

    @Provides
    @Singleton
    fun provideMediaStoreObserver(
        @ApplicationContext context: Context,
        permissionManager: PermissionManager
    ): MediaStoreObserver = MediaStoreContentObserver(context, permissionManager)

    @Provides
    @Singleton
    fun provideSavedProviderTrackDataSource(
        dao: SavedProviderTrackDao,
        providers: List<@JvmSuppressWildcards MusicProvider>,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher
    ): SavedProviderTrackDataSource = SavedProviderTrackDataSource(dao, providers, ioDispatcher)
}