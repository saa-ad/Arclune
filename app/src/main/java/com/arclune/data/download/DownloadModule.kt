package com.arclune.data.download

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.data.db.DownloadDao
import com.arclune.data.repository.DownloadRepositoryImpl
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.repository.DownloadRepository
import android.content.Context
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.Provides
import kotlinx.coroutines.CoroutineDispatcher
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DownloadModule {

    @Provides
    @Singleton
    fun provideAuthorizedDownloadSource(
        demoSource: DemoAuthorizedDownloadSource,
        providerSource: ProviderDownloadSource
    ): AuthorizedDownloadSource =
        DefaultAuthorizedDownloadSource(demoSource, providerSource)

    @Provides
    @Singleton
    fun provideDownloadRepository(
        downloadDao: DownloadDao,
        authorizedDownloadSource: AuthorizedDownloadSource,
        @ApplicationContext context: Context,
        workManager: WorkManager,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher
    ): DownloadRepository =
        DownloadRepositoryImpl(
            downloadDao,
            authorizedDownloadSource,
            context,
            workManager,
            ioDispatcher
        )

    @Provides
    @Singleton
    fun provideDemoAuthorizedDownloadSource(): DemoAuthorizedDownloadSource =
        DemoAuthorizedDownloadSource()

    @Provides
    @Singleton
    fun provideAuthorizedDownloadFallbackResolver(
        providers: List<@JvmSuppressWildcards MusicProvider>,
        recordingIdentityMatcher: com.arclune.domain.playback.RecordingIdentityMatcher
    ): AuthorizedDownloadFallbackResolver =
        AuthorizedDownloadFallbackResolver(providers, recordingIdentityMatcher)

    @Provides
    @Singleton
    fun provideProviderDownloadSource(
        providers: List<@JvmSuppressWildcards MusicProvider>,
        bundledLyricsResolver: com.arclune.data.lyrics.BundledLyricsResolver,
        fallbackResolver: AuthorizedDownloadFallbackResolver
    ): ProviderDownloadSource =
        ProviderDownloadSource(providers, bundledLyricsResolver, fallbackResolver)
}
