package com.arclune.data.discovery.jamendo

import com.arclune.BuildConfig
import com.arclune.data.discovery.jamendo.JamendoApiService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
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
object JamendoModule {

    @Provides
    @Singleton
    @Named("jamendo")
    fun provideJamendoGson(): Gson = GsonBuilder().create()

    @Provides
    @Singleton
    @Named("jamendo")
    fun provideJamendoOkHttpClient(): OkHttpClient {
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
    @Named("jamendo")
    fun provideJamendoRetrofit(
        @Named("jamendo") okHttpClient: OkHttpClient,
        @Named("jamendo") gson: Gson
    ): Retrofit {
        return Retrofit.Builder()
            .baseUrl("https://api.jamendo.com/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
    }

    @Provides
    @Singleton
    fun provideJamendoApiService(
        @Named("jamendo") retrofit: Retrofit
    ): JamendoApiService =
        retrofit.create(JamendoApiService::class.java)

    @Provides
    @Singleton
    fun provideJamendoClientId(): String = BuildConfig.JAMENDO_CLIENT_ID
}