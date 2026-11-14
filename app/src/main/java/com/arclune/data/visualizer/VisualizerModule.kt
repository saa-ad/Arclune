package com.arclune.data.visualizer

import androidx.media3.common.util.UnstableApi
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
    @UnstableApi
    abstract fun bindVisualizerController(
        impl: PcmVisualizerController
    ): VisualizerController
}
