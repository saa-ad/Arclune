package com.arclune.data.repository

import com.arclune.data.recommendation.CatalogPlaylistRecommendationCandidateSource
import com.arclune.domain.recommendation.PlaylistRecommendationCandidateSource
import com.arclune.domain.repository.ActivityStatsRepository
import com.arclune.domain.repository.BookmarksRepository
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.CollectionLibraryRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SettingsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindMusicRepository(
        impl: MusicRepositoryImpl
    ): MusicRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(
        impl: SettingsRepositoryImpl
    ): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindActivityStatsRepository(
        impl: ActivityStatsRepositoryImpl
    ): ActivityStatsRepository

    @Binds
    @Singleton
    abstract fun bindCatalogRepository(
        impl: CatalogRepositoryImpl
    ): CatalogRepository

    @Binds
    @Singleton
    abstract fun bindPlaylistRecommendationCandidateSource(
        impl: CatalogPlaylistRecommendationCandidateSource
    ): PlaylistRecommendationCandidateSource

    @Binds
    @Singleton
    abstract fun bindCollectionLibraryRepository(
        impl: CollectionLibraryRepositoryImpl
    ): CollectionLibraryRepository

    @Binds
    @Singleton
    abstract fun bindBookmarksRepository(
        impl: BookmarksRepositoryImpl
    ): BookmarksRepository
}
