package com.arclune.data.discovery

import com.arclune.core.common.Result
import com.arclune.data.discovery.itunes.ItunesDiscoveryDataSource
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.provider.MusicProvider
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Composite discovery that still surfaces the existing iTunes catalog while adding
 * searches from every [MusicProvider] (e.g. Jamendo).
 *
 * - iTunes results keep the prior behavior (exceptions propagate so the UI can detect offline).
 * - Provider failures are swallowed (a failed provider should not block the whole search);
 *   successful provider results are merged and deduplicated by `provider:providerItemId`.
 */
@Singleton
class CompositeDiscoveryDataSource @Inject constructor(
    private val itunes: ItunesDiscoveryDataSource,
    private val providers: List<@JvmSuppressWildcards MusicProvider>
) : DiscoveryDataSource {

    override suspend fun search(query: String, limit: Int): List<DiscoveryItem> {
        val itunesResults = try {
            itunes.search(query, limit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw e
        }

        val providerItems = providers
            .map { provider -> provider.search(query, limit) }
            .flatMap { result ->
                when (result) {
                    is Result.Success -> result.data.map { it.toDiscoveryItem() }
                    is Result.Error -> emptyList()
                    is Result.Loading -> emptyList()
                }
            }

        return (itunesResults + providerItems)
            .distinctBy { "${it.provider}:${it.providerItemId}" }
    }
}