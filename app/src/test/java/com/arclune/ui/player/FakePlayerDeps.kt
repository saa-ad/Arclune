package com.arclune.ui.player

import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PersistStreamedSongUseCase
import com.arclune.ui.downloads.SongDownloadHelper
import kotlinx.coroutines.flow.flowOf
import org.mockito.Mockito
import org.mockito.kotlin.whenever

/**
 * Shared lightweight fakes for [MainPlayerViewModel]'s non-lyrics
 * dependencies. History assertions keep working because device/download
 * songs record under their own id; streamed persistence is covered by
 * dedicated [PersistStreamedSongUseCase] tests with stubbed data sources.
 */
fun fakePersistStreamedSongUseCase(
    musicRepository: MusicRepository,
    savedTracks: SavedProviderTrackDataSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
): PersistStreamedSongUseCase = PersistStreamedSongUseCase(savedTracks, musicRepository)

fun fakeSongDownloadHelper(): SongDownloadHelper {
    val downloads = Mockito.mock(DownloadRepository::class.java)
    whenever(downloads.observeDownloads()).thenReturn(flowOf(emptyList()))
    return SongDownloadHelper(ObserveDownloadsUseCase(downloads), EnqueueDownloadUseCase(downloads))
}
