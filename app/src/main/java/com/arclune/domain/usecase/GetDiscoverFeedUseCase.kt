package com.arclune.domain.usecase

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.common.Result
import com.arclune.domain.catalog.ConfigurableCatalogProvider
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Playlist
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

enum class DiscoverFeedSectionType {
    TRENDING
}

data class DiscoverFeedSection(
    val type: DiscoverFeedSectionType,
    val title: String,
    val subtitle: String,
    val items: List<DiscoveryItem>
)

data class DiscoverFeedResult(
    val sections: List<DiscoverFeedSection>,
    /** Strictly genuinely curated collections (`Playlist.isCurated == true`). */
    val curatedCollections: List<Playlist>,
    /** Ordinary user-created library playlists (`!Playlist.isCurated && songCount > 0`). */
    val userPlaylists: List<Playlist> = emptyList(),
    val partialFailures: List<String> = emptyList(),
    val fromCache: Boolean = false
)

/**
 * Loads the real, catalogue-led Discover Browse feed with parallel independent sections,
 * bounded concurrency/timeouts, optional-provider gating, and a 20-minute in-memory TTL cache.
 */
@Singleton
class GetDiscoverFeedUseCase @Inject constructor(
    private val providers: List<@JvmSuppressWildcards MusicProvider>,
    private val discoveryRepository: DiscoveryRepository,
    private val musicRepository: MusicRepository,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {
    internal var clockMs: () -> Long = System::currentTimeMillis

    @Volatile
    private var cachedFeed: CachedFeed? = null

    private data class CachedFeed(
        val timestampMs: Long,
        val result: DiscoverFeedResult
    )

    suspend operator fun invoke(forceRefresh: Boolean = false): DiscoverFeedResult = withContext(ioDispatcher) {
        val now = clockMs()
        if (!forceRefresh) {
            cachedFeed?.let { cached ->
                if ((now - cached.timestampMs) < CACHE_TTL_MS) {
                    return@withContext cached.result.copy(fromCache = true)
                }
            }
        }

        val configuredProviders = providers.filter { provider ->
            val canonicalPid = ProviderFormatter.canonicalProviderId(provider.providerId)
            canonicalPid !in LANDING_EXCLUDED_PROVIDERS &&
                (provider !is ConfigurableCatalogProvider || provider.isProviderConfigured())
        }

        val failures = java.util.Collections.synchronizedList(mutableListOf<String>())

        val result = supervisorScope {
            val trendingDeferred = async {
                loadTrendingSection(configuredProviders, failures)
            }
            val playlistsDeferred = async {
                try {
                    withTimeoutOrNull(LOCAL_TIMEOUT_MS) {
                        musicRepository.getPlaylists().first()
                    }.orEmpty()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            }

            val sections = listOfNotNull(
                trendingDeferred.await()
            ).filter { it.items.isNotEmpty() }

            val allPlaylists = playlistsDeferred.await()
            val curated = allPlaylists.filter { it.isCurated }.take(6)
            val userPlaylists = allPlaylists.filter { !it.isCurated && it.songCount > 0 }.take(6)

            DiscoverFeedResult(
                sections = sections,
                curatedCollections = curated,
                userPlaylists = userPlaylists,
                partialFailures = failures.distinct(),
                fromCache = false
            )
        }

        if (result.sections.isNotEmpty() || result.curatedCollections.isNotEmpty() || result.userPlaylists.isNotEmpty()) {
            cachedFeed = CachedFeed(clockMs(), result)
        }
        result
    }

    fun invalidateCache() {
        cachedFeed = null
    }

    private suspend fun loadTrendingSection(
        configuredProviders: List<MusicProvider>,
        failures: MutableList<String>
    ): DiscoverFeedSection? {
        val items = supervisorScope {
            configuredProviders.map { provider ->
                async {
                    try {
                        when (val res = withTimeoutOrNull(SECTION_TIMEOUT_MS) { provider.getTrending(8) }) {
                            is Result.Success -> res.data.map { it.toDiscoveryItem() }
                            is Result.Error -> {
                                failures.add(provider.providerId)
                                emptyList()
                            }
                            else -> emptyList()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failures.add(provider.providerId)
                        emptyList()
                    }
                }
            }.awaitAll().flatten()
        }.distinctBy { "${ProviderFormatter.canonicalProviderId(it.provider)}:${it.providerItemId}" }
            .let(com.arclune.domain.search.SearchPlayabilityFilter::filterPlayable)
            .take(12)

        return if (items.isEmpty()) null else DiscoverFeedSection(
            type = DiscoverFeedSectionType.TRENDING,
            title = "Trending & Charts",
            subtitle = "Live chart and trending tracks from supported sources",
            items = items
        )
    }

    companion object {
        internal val LANDING_EXCLUDED_PROVIDERS = setOf("internet_archive", "musopen")
        private const val CACHE_TTL_MS = 20 * 60 * 1000L
        private const val SECTION_TIMEOUT_MS = 6_000L
        private const val LOCAL_TIMEOUT_MS = 1_500L
    }
}
