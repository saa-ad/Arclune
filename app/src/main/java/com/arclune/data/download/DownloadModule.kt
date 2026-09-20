package com.arclune.data.download

import com.arclune.domain.repository.DownloadRepository
import com.arclune.data.repository.DownloadRepositoryImpl
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DownloadModule {

    @Binds
    @Singleton
    abstract fun bindAuthorizedDownloadSource(
        impl: DefaultAuthorizedDownloadSource
    ): AuthorizedDownloadSource

    @Binds
    @Singleton
    abstract fun bindDownloadRepository(
        impl: DownloadRepositoryImpl
    ): DownloadRepository
}
