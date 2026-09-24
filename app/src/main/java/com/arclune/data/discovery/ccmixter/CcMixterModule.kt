package com.arclune.data.discovery.ccmixter

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.arclune.domain.provider.MusicProvider
import javax.inject.Named
import javax.inject.Singleton
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import okhttp3.OkHttpClient
import com.google.gson.Gson

@Module
@InstallIn(SingletonComponent::class)
object CcMixterModule {

    @Provides
    @Singleton
    @Named("ccmixter")
    fun provideCcMixterRetrofit(
        okHttpClient: OkHttpClient,
        gson: Gson
    ): Retrofit {
        return Retrofit.Builder()
            .baseUrl("https://ccmixter.org/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }

    @Provides
    @Singleton
    fun provideCcMixterApiService(
        @Named("ccmixter") retrofit: Retrofit
    ): CcMixterApiService =
        retrofit.create(CcMixterApiService::class.java)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class CcMixterProvidersModule {

    @Binds
    @Singleton
    abstract fun bindCcMixterMusicProvider(impl: CcMixterMusicProvider): MusicProvider
}