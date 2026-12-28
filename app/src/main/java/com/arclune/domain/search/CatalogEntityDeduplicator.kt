package com.arclune.domain.search

import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.canonical.CatalogCanonicalFactory
import com.arclune.domain.provider.ProviderFormatter

/**
 * Deduplicates cross-provider [CatalogAlbum] and [CatalogArtist] search results
 * while preserving distinct album editions (Deluxe, Remastered, Live, EP/Single).
 */
object CatalogEntityDeduplicator {

    fun deduplicateAlbums(albums: List<CatalogAlbum>): List<CatalogAlbum> {
        if (albums.size <= 1) return albums
        val result = ArrayList<CatalogAlbum>(albums.size)
        val keys = HashMap<String, Int>(albums.size)

        for (album in albums) {
            val key = albumDedupKey(album)
            val existingIdx = keys[key]
            if (existingIdx == null) {
                keys[key] = result.size
                result.add(album)
            } else {
                val existing = result[existingIdx]
                if (preferAlbum(candidate = album, existing = existing)) {
                    result[existingIdx] = mergeAlbumMetadata(preferred = album, fallback = existing)
                } else {
                    result[existingIdx] = mergeAlbumMetadata(preferred = existing, fallback = album)
                }
            }
        }
        return result
    }

    fun deduplicateArtists(artists: List<CatalogArtist>): List<CatalogArtist> {
        if (artists.size <= 1) return artists
        val result = ArrayList<CatalogArtist>(artists.size)
        val keys = HashMap<String, Int>(artists.size)

        for (artist in artists) {
            val normName = SearchQueryNormalizer.normalizeString(artist.name)
            if (normName.isBlank()) continue
            val existingIdx = keys[normName]
            if (existingIdx == null) {
                keys[normName] = result.size
                result.add(artist)
            } else {
                val existing = result[existingIdx]
                if (preferArtist(candidate = artist, existing = existing)) {
                    result[existingIdx] = mergeArtistMetadata(preferred = artist, fallback = existing)
                } else {
                    result[existingIdx] = mergeArtistMetadata(preferred = existing, fallback = artist)
                }
            }
        }
        return result
    }

    private fun albumDedupKey(album: CatalogAlbum): String {
        val normTitle = SearchQueryNormalizer.normalizeString(album.title)
        val normArtist = SearchQueryNormalizer.normalizeString(
            RecordingVariantClassifier.splitArtistCredits(album.artist).firstOrNull() ?: album.artist
        )
        val edition = CatalogCanonicalFactory.classifyReleaseEdition(album.title, album.collectionType)
        val editionPart = edition.editionTag?.lowercase().orEmpty()
        val typePart = edition.releaseType.name
        return "$normTitle\u0000$normArtist\u0000$typePart\u0000$editionPart"
    }

    private fun preferAlbum(candidate: CatalogAlbum, existing: CatalogAlbum): Boolean {
        val candPrio = SearchDeduplicator.metadataPriority(ProviderFormatter.canonicalProviderId(candidate.providerId))
        val existPrio = SearchDeduplicator.metadataPriority(ProviderFormatter.canonicalProviderId(existing.providerId))
        if (candPrio != existPrio) return candPrio < existPrio
        val candScore = (!candidate.artworkUrl.isNullOrBlank()).toInt() * 2 + (candidate.trackCount > 0).toInt()
        val existScore = (!existing.artworkUrl.isNullOrBlank()).toInt() * 2 + (existing.trackCount > 0).toInt()
        return candScore > existScore
    }

    private fun mergeAlbumMetadata(preferred: CatalogAlbum, fallback: CatalogAlbum): CatalogAlbum {
        return preferred.copy(
            artworkUrl = preferred.artworkUrl ?: fallback.artworkUrl,
            year = if (preferred.year > 0) preferred.year else fallback.year,
            trackCount = if (preferred.trackCount > 0) preferred.trackCount else fallback.trackCount,
            genres = preferred.genres.ifEmpty { fallback.genres },
            releaseDate = preferred.releaseDate ?: fallback.releaseDate,
            collectionType = preferred.collectionType ?: fallback.collectionType
        )
    }

    private fun preferArtist(candidate: CatalogArtist, existing: CatalogArtist): Boolean {
        val candPrio = SearchDeduplicator.metadataPriority(ProviderFormatter.canonicalProviderId(candidate.providerId))
        val existPrio = SearchDeduplicator.metadataPriority(ProviderFormatter.canonicalProviderId(existing.providerId))
        if (candPrio != existPrio) return candPrio < existPrio
        val candScore = (!candidate.artworkUrl.isNullOrBlank()).toInt() * 2 + candidate.genres.size
        val existScore = (!existing.artworkUrl.isNullOrBlank()).toInt() * 2 + existing.genres.size
        return candScore > existScore
    }

    private fun mergeArtistMetadata(preferred: CatalogArtist, fallback: CatalogArtist): CatalogArtist {
        return preferred.copy(
            artworkUrl = preferred.artworkUrl ?: fallback.artworkUrl,
            genres = preferred.genres.ifEmpty { fallback.genres },
            bio = preferred.bio ?: fallback.bio,
            isVerified = preferred.isVerified || fallback.isVerified
        )
    }

    private fun Boolean.toInt(): Int = if (this) 1 else 0
}
