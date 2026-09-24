package com.arclune.data.discovery.openverse

import com.arclune.BuildConfig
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
object OpenverseModule {

    @Provides
    @Singleton
    @Named("openverse")
    fun provideOpenverseBaseRetrofit(
        okHttpClient: OkHttpClient,
        gson: Gson
    ): Retrofit {
        return Retrofit.Builder()
            .baseUrl("https://api.openverse.org/v1/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }

    @Provides
    @Singleton
    fun provideOpenverseAuthService(
        @Named("openverse") baseRetrofit: Retrofit
    ): OpenverseAuthService =
        baseRetrofit.create(OpenverseAuthService::class.java)

    @Provides
    @Singleton
    fun provideOpenverseClientProvider(
        okHttpClient: OkHttpClient,
        authService: OpenverseAuthService
    ): OpenverseOkHttpClientProvider {
        return OpenverseOkHttpClientProvider(
            baseClient = okHttpClient,
            authService = authService,
            clientId = BuildConfig.OPENVERSE_CLIENT_ID,
            clientSecret = BuildConfig.OPENVERSE_CLIENT_SECRET
        )
    }

    @Provides
    @Singleton
    fun provideOpenverseApiService(
        gson: Gson,
        clientProvider: OpenverseOkHttpClientProvider
    ): OpenverseApiService {
        val retrofit = Retrofit.Builder()
            .baseUrl("https://api.openverse.org/v1/")
            .client(clientProvider.client())
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
        return retrofit.create(OpenverseApiService::class.java)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class OpenverseProvidersModule {

    @Binds
    @Singleton
    abstract fun bindOpenverseMusicProvider(impl: OpenverseMusicProvider): MusicProvider
}