package com.arclune.data.playback

import android.content.Context
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.repository.PlaybackCapabilityRepository
import com.arclune.data.repository.PlaybackCapabilityRepositoryImpl
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.Provides
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PlaybackModule {

    @Provides
    @Singleton
    fun provideAuthorizedPlaybackSource(
        demoSource: DemoAuthorizedPlaybackSource,
        itunesSource: ItunesAuthorizedPlaybackSource,
        providerSource: ProviderPlaybackSource
    ): AuthorizedPlaybackSource =
        DefaultAuthorizedPlaybackSource(demoSource, itunesSource, providerSource)

    @Provides
    @Singleton
    fun providePlaybackCapabilityRepository(
        authorizedPlaybackSource: AuthorizedPlaybackSource,
        @ApplicationContext context: Context,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher
    ): PlaybackCapabilityRepository =
        PlaybackCapabilityRepositoryImpl(authorizedPlaybackSource, context, ioDispatcher)

    @Provides
    @Singleton
    fun provideDemoAuthorizedPlaybackSource(): DemoAuthorizedPlaybackSource =
        DemoAuthorizedPlaybackSource()

    @Provides
    @Singleton
    fun provideItunesAuthorizedPlaybackSource(): ItunesAuthorizedPlaybackSource =
        ItunesAuthorizedPlaybackSource()

    @Provides
    @Singleton
    fun provideProviderPlaybackSource(
        providers: List<@JvmSuppressWildcards MusicProvider>
    ): ProviderPlaybackSource = ProviderPlaybackSource(providers)
}