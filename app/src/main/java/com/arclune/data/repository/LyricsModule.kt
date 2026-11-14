package com.arclune.data.repository

import com.arclune.data.lyrics.LyricsProviderPreferenceStore
import com.arclune.data.lyrics.SharedPrefsLyricsProviderPreferenceStore
import com.arclune.domain.repository.LyricsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class LyricsModule {

    @Binds
    @Singleton
    abstract fun bindLyricsRepository(impl: LyricsRepositoryImpl): LyricsRepository

    @Binds
    @Singleton
    abstract fun bindLyricsProviderPreferenceStore(
        impl: SharedPrefsLyricsProviderPreferenceStore
    ): LyricsProviderPreferenceStore
}
