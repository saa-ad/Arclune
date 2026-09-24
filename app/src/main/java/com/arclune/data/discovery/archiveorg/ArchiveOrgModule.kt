package com.arclune.data.discovery.archiveorg

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.arclune.data.discovery.musopen.MusopenMusicProvider
import com.arclune.domain.provider.MusicProvider
import javax.inject.Named
import javax.inject.Singleton
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import okhttp3.OkHttpClient
import com.google.gson.Gson

@Module
@InstallIn(SingletonComponent::class)
object ArchiveOrgModule {

    @Provides
    @Singleton
    @Named("archive_org")
    fun provideArchiveOrgRetrofit(
        okHttpClient: OkHttpClient,
        gson: Gson
    ): Retrofit {
        return Retrofit.Builder()
            .baseUrl("https://archive.org/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }

    @Provides
    @Singleton
    fun provideArchiveOrgApiService(
        @Named("archive_org") retrofit: Retrofit
    ): ArchiveOrgApiService =
        retrofit.create(ArchiveOrgApiService::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ArchiveOrgProvidersModule {

    @Binds
    @Singleton
    abstract fun bindArchiveOrgMusicProvider(impl: ArchiveOrgMusicProvider): MusicProvider

    @Binds
    @Singleton
    abstract fun bindMusopenMusicProvider(impl: MusopenMusicProvider): MusicProvider
}