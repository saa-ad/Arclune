package com.arclune.domain.usecase

import com.arclune.data.curated.CuratedPlaylistDataSource
import com.arclune.domain.model.Song
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

class GetFavoriteSongsUseCase @Inject constructor(
    private val musicRepository: MusicRepository,
    private val curatedSource: CuratedPlaylistDataSource = CuratedPlaylistDataSource.empty()
) {
    operator fun invoke(): Flow<List<Song>> =
        combine(
            musicRepository.getFavoriteSongIds(),
            musicRepository.getSongs()
        ) { favIds, librarySongs ->
            if (favIds.isEmpty()) emptyList()
            else {
                val favIdStrings = favIds.map { it.value }
                val libraryById = librarySongs.associateBy { it.id.value }
                val libraryByComposite = librarySongs.filter { it.providerId != null && it.providerTrackId != null }
                    .associateBy { "${it.providerId!!.lowercase()}:${it.providerTrackId}" }
                val libraryByTrackId = librarySongs.filter { it.providerTrackId != null }
                    .associateBy { it.providerTrackId!! }
                val curatedTracks = curatedSource.getAllCuratedTracks()
                val curatedById = curatedTracks.associateBy { it.id.value }
                val curatedByComposite = curatedTracks.filter { it.providerId != null && it.providerTrackId != null }
                    .associateBy { "${it.providerId!!.lowercase()}:${it.providerTrackId}" }
                favIdStrings.mapNotNull { favId ->
                    val canonicalFavKey = if (favId.contains(":") && !favId.startsWith("file:") && !favId.startsWith("content:")) {
                        "${favId.substringBefore(":").lowercase()}:${favId.substringAfter(":")}"
                    } else favId
                    libraryById[favId]
                        ?: libraryByComposite[canonicalFavKey]
                        ?: libraryByTrackId[favId]
                        ?: curatedById[favId]
                        ?: curatedByComposite[canonicalFavKey]
                        ?: curatedSource.findCuratedTrack(favId)
                }.distinctBy {
                    if (it.providerId != null && it.providerTrackId != null) {
                        "${it.providerId!!.lowercase()}:${it.providerTrackId}"
                    } else {
                        it.id.value
                    }
                }
            }
        }
}
