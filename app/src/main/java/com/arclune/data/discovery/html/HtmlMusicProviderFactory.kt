package com.arclune.data.discovery.html

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import kotlinx.coroutines.CoroutineDispatcher
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Factory for creating [HtmlMusicProvider] instances with specific [HtmlMusicProviderConfig]s.
 * Ensures all providers reuse the shared [OkHttpClient], [HtmlMusicParser], and IO dispatcher.
 */
@Singleton
class HtmlMusicProviderFactory @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val parser: HtmlMusicParser,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {

    fun create(config: HtmlMusicProviderConfig): HtmlMusicProvider {
        return HtmlMusicProvider(
            config = config,
            okHttpClient = okHttpClient,
            parser = parser,
            ioDispatcher = ioDispatcher
        )
    }
}
