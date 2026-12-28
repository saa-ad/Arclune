package com.arclune.data.discovery

import com.arclune.data.discovery.itunes.ItunesApiService
import com.arclune.data.discovery.ccmixter.CcMixterMusicProvider
import com.arclune.data.discovery.musopen.MusopenMusicProvider
import com.arclune.data.discovery.openverse.OpenverseMusicProvider
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.data.repository.DiscoveryRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import java.util.concurrent.TimeUnit
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.data.discovery.html.HtmlMusicParser
import com.arclune.data.discovery.html.HtmlMusicProvider
import com.arclune.data.discovery.html.HtmlMusicProviderConfig
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import kotlinx.coroutines.CoroutineDispatcher
import okhttp3.HttpUrl.Companion.toHttpUrl

import com.arclune.data.discovery.jiosaavn.JioSaavnNativeProvider
import com.arclune.data.discovery.netease.NetEaseMusicProvider
import com.arclune.data.discovery.kugou.KuGouMusicProvider
import com.arclune.data.discovery.audius.AudiusMusicProvider
import com.arclune.data.discovery.itunes.ItunesCatalogAdapter
import com.arclune.data.discovery.ytm.YouTubeMusicProvider
import com.arclune.domain.catalog.AlbumDetailCapable
import com.arclune.domain.catalog.AlbumSearchCapable
import com.arclune.domain.catalog.ArtistAlbumsCapable
import com.arclune.domain.catalog.ArtistDetailCapable
import com.arclune.domain.catalog.ArtistSearchCapable
import com.arclune.domain.catalog.ArtistTracksCapable
import com.arclune.domain.catalog.RelatedArtistsCapable
import com.arclune.domain.catalog.RelatedTracksCapable
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds


@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideGson(): Gson = GsonBuilder().create()

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .apply {
                if (com.arclune.BuildConfig.DEBUG) {
                    addInterceptor(
                        HttpLoggingInterceptor().apply {
                            level = HttpLoggingInterceptor.Level.BASIC
                        }
                    )
                }
            }
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient, gson: Gson): Retrofit {
        return Retrofit.Builder()
            .baseUrl("https://itunes.apple.com/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }

    @Provides
    @Singleton
    fun provideItunesApiService(retrofit: Retrofit): ItunesApiService =
        retrofit.create(ItunesApiService::class.java)

    @Provides
    @Singleton
    fun provideMp3PmMusicProvider(
        okHttpClient: OkHttpClient,
        parser: HtmlMusicParser,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher
    ): HtmlMusicProvider {
        val config = HtmlMusicProviderConfig(
            providerId = "mp3pm",
            providerName = "MP3.pm",
            searchUrl = "https://mp3.pm/search".toHttpUrl(),
            queryParameterName = "q",
            defaultQueryParams = mapOf("a" to "redirect"),
            resultSelector = ".cplayer-sound-item",
            trackIdAttribute = "data-sound-id",
            titleSelector = ".cplayer-data-sound-title",
            artistSelector = ".cplayer-data-sound-author",
            durationSelector = ".cplayer-data-sound-time",
            resourceUrlAttribute = "data-sound-url",
            detailUrlSelector = ".mp3list-btn-download",
            detailUrlAttribute = "href",
            baseUrl = "https://mp3.pm/".toHttpUrl(),
            allowStreaming = true,
            allowDownloading = false
        )
        return HtmlMusicProvider(config, okHttpClient, parser, ioDispatcher)
    }

    /**
     * Exposes the concrete [MusicProvider] implementations as an injectable list
     * for composite routing (SongResolver, playback/download adapters, discovery).
     * Add new providers here as they are implemented.
     */
    @Provides
    @Singleton
    fun provideMusicProviderList(
        musopen: MusopenMusicProvider,
        ccMixter: CcMixterMusicProvider,
        openverse: OpenverseMusicProvider,
        mp3pm: HtmlMusicProvider,
        jiosaavn: JioSaavnNativeProvider,
        netease: NetEaseMusicProvider,
        kugou: KuGouMusicProvider,
        audius: AudiusMusicProvider,
        ytm: YouTubeMusicProvider
    ): List<MusicProvider> {
        val normalProviders = listOf(
            musopen,
            ccMixter,
            openverse,
            mp3pm,
            jiosaavn,
            netease,
            kugou,
            audius,
            ytm
        )
        return if (MP3_PM_ONLY_TEST_MODE) {
            normalProviders.filter { it.providerId == "mp3pm" }
        } else {
            normalProviders
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DiscoveryModule {

    @Binds
    @Singleton
    abstract fun bindCompositeDiscoveryDataSource(
        impl: CompositeDiscoveryDataSource
    ): DiscoveryDataSource

    @Binds
    @Singleton
    abstract fun bindDiscoveryRepository(
        impl: DiscoveryRepositoryImpl
    ): DiscoveryRepository
}

@Module
@InstallIn(SingletonComponent::class)
abstract class CatalogCapabilitiesModule {

    @Binds @IntoSet
    abstract fun bindItunesAlbumSearch(impl: ItunesCatalogAdapter): AlbumSearchCapable
    @Binds @IntoSet
    abstract fun bindAudiusAlbumSearch(impl: AudiusMusicProvider): AlbumSearchCapable
    @Binds @IntoSet
    abstract fun bindYtmAlbumSearch(impl: YouTubeMusicProvider): AlbumSearchCapable

    @Binds @IntoSet
    abstract fun bindItunesAlbumDetail(impl: ItunesCatalogAdapter): AlbumDetailCapable
    @Binds @IntoSet
    abstract fun bindAudiusAlbumDetail(impl: AudiusMusicProvider): AlbumDetailCapable
    @Binds @IntoSet
    abstract fun bindYtmAlbumDetail(impl: YouTubeMusicProvider): AlbumDetailCapable

    @Binds @IntoSet
    abstract fun bindItunesArtistSearch(impl: ItunesCatalogAdapter): ArtistSearchCapable
    @Binds @IntoSet
    abstract fun bindAudiusArtistSearch(impl: AudiusMusicProvider): ArtistSearchCapable
    @Binds @IntoSet
    abstract fun bindYtmArtistSearch(impl: YouTubeMusicProvider): ArtistSearchCapable

    @Binds @IntoSet
    abstract fun bindItunesArtistDetail(impl: ItunesCatalogAdapter): ArtistDetailCapable
    @Binds @IntoSet
    abstract fun bindAudiusArtistDetail(impl: AudiusMusicProvider): ArtistDetailCapable
    @Binds @IntoSet
    abstract fun bindYtmArtistDetail(impl: YouTubeMusicProvider): ArtistDetailCapable

    @Binds @IntoSet
    abstract fun bindItunesArtistAlbums(impl: ItunesCatalogAdapter): ArtistAlbumsCapable
    @Binds @IntoSet
    abstract fun bindAudiusArtistAlbums(impl: AudiusMusicProvider): ArtistAlbumsCapable
    @Binds @IntoSet
    abstract fun bindYtmArtistAlbums(impl: YouTubeMusicProvider): ArtistAlbumsCapable

    @Binds @IntoSet
    abstract fun bindItunesArtistTracks(impl: ItunesCatalogAdapter): ArtistTracksCapable
    @Binds @IntoSet
    abstract fun bindAudiusArtistTracks(impl: AudiusMusicProvider): ArtistTracksCapable
    @Binds @IntoSet
    abstract fun bindYtmArtistTracks(impl: YouTubeMusicProvider): ArtistTracksCapable

    @Multibinds
    abstract fun bindRelatedTracksCapabilities(): Set<RelatedTracksCapable>

    @Multibinds
    abstract fun bindRelatedArtistsCapabilities(): Set<RelatedArtistsCapable>
}
