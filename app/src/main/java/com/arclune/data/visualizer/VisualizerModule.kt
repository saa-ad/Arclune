package com.arclune.data.visualizer

import com.arclune.domain.visualizer.VisualizerController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class VisualizerModule {

    @Binds
    @Singleton
    abstract fun bindVisualizerController(
        impl: AndroidVisualizerController
    ): VisualizerController
}
