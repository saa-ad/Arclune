package com.arclune.data.discovery

import com.arclune.data.discovery.itunes.ItunesApiService
import com.arclune.data.discovery.jamendo.JamendoMusicProvider
import com.arclune.data.discovery.archiveorg.ArchiveOrgMusicProvider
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
import com.google.gson.Gson
import com.google.gson.GsonBuilder

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    @Provides
    @Singleton
    fun provideGson(): Gson = GsonBuilder().create()

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        return OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(logging)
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

    /**
     * Exposes the concrete [MusicProvider] implementations as an injectable list
     * for composite routing (SongResolver, playback/download adapters, discovery).
     * Add new providers here as they are implemented.
     */
    @Provides
    @Singleton
    fun provideMusicProviderList(
        jamendo: JamendoMusicProvider,
        internetArchive: ArchiveOrgMusicProvider,
        musopen: MusopenMusicProvider,
        ccMixter: CcMixterMusicProvider,
        openverse: OpenverseMusicProvider
    ): List<MusicProvider> = listOf(jamendo, internetArchive, musopen, ccMixter, openverse)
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
    abstract fun bindJamendoMusicProvider(
        impl: JamendoMusicProvider
    ): MusicProvider

    @Binds
    @Singleton
    abstract fun bindDiscoveryRepository(
        impl: DiscoveryRepositoryImpl
    ): DiscoveryRepository
}
