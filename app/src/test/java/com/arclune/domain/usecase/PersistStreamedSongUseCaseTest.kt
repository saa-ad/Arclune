package com.arclune.domain.usecase

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.MusicRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.argThat
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

/**
 * Streamed playback persists metadata/identity — never audio.
 *
 * - Transient streams (`full:`/`preview:` ids + provider identity) are
 *   ensured as saved provider tracks and recorded under the stable
 *   `saved_<id>`.
 * - Library songs (device/download/saved) record under their own id.
 * - Persistence is idempotent: [SavedProviderTrackDataSource.saveTrack]
 *   returns the existing row for replays, so no duplicate records appear.
 */
@RunWith(RobolectricTestRunner::class)
class PersistStreamedSongUseCaseTest {

    private fun stubRepo(): MusicRepository {
        val repo = Mockito.mock(MusicRepository::class.java)
        whenever(repo.getSongs()).thenReturn(flowOf(emptyList()))
        whenever(repo.getAlbums()).thenReturn(flowOf(emptyList()))
        whenever(repo.getArtists()).thenReturn(flowOf(emptyList()))
        whenever(repo.getPlaylists()).thenReturn(flowOf(emptyList()))
        whenever(repo.getPlaylistsWithCounts()).thenReturn(flowOf(emptyList()))
        whenever(repo.getFavoriteSongIds()).thenReturn(flowOf(emptySet()))
        whenever(repo.getRecentlyPlayedSongs()).thenReturn(flowOf(emptyList()))
        whenever(repo.searchSongs(org.mockito.kotlin.any())).thenReturn(flowOf(emptyList()))
        whenever(repo.getPlaylistSongs(org.mockito.kotlin.any())).thenReturn(flowOf(emptyList()))
        return repo
    }

    private fun streamSong() = Song(
        id = MediaId("full:jamendo:j1"),
        title = "Jam Track",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = Uri.parse("https://example.com/stream.mp3"),
        artworkUri = Uri.parse("https://example.com/art.jpg"),
        providerId = "jamendo",
        providerTrackId = "j1"
    )

    private fun deviceSong() = Song(
        id = MediaId("42"),
        title = "Local Track",
        artist = "Artist",
        album = "Album",
        durationMs = 200_000L,
        source = SongSource.DEVICE,
        uri = Uri.parse("file:///music/local.mp3")
    )

    @Test
    fun transientStream_persistsMetadataAndRecordsSavedId() = runTest {
        val recorded = mutableListOf<String>()
        val repo = stubRepo()
        val saved = Mockito.mock(SavedProviderTrackDataSource::class.java)
        whenever(saved.saveTrack(any())).thenReturn(7L)
        val useCase = PersistStreamedSongUseCase(saved, object : MusicRepository by repo {
            override suspend fun recordRecentlyPlayed(songId: MediaId) {
                recorded.add(songId.value)
            }
        })

        val historyId = useCase(streamSong())

        assertThat(historyId).isEqualTo(MediaId("saved_7"))
        assertThat(recorded).containsExactly("saved_7")
        verify(saved).saveTrack(argThat<ProviderTrack> {
            providerId == "jamendo" && providerTrackId == "j1" &&
                title == "Jam Track" && artist == "Artist"
        })
    }

    @Test
    fun librarySong_recordsOwnIdWithoutPersisting() = runTest {
        val recorded = mutableListOf<String>()
        val repo = stubRepo()
        val saved = Mockito.mock(SavedProviderTrackDataSource::class.java)
        val useCase = PersistStreamedSongUseCase(saved, object : MusicRepository by repo {
            override suspend fun recordRecentlyPlayed(songId: MediaId) {
                recorded.add(songId.value)
            }
        })

        val historyId = useCase(deviceSong())

        assertThat(historyId).isEqualTo(MediaId("42"))
        assertThat(recorded).containsExactly("42")
        verify(saved, never()).saveTrack(any())
    }

    @Test
    fun replayedStream_reusesExistingSavedRow() = runTest {
        val recorded = mutableListOf<String>()
        val repo = stubRepo()
        val saved = Mockito.mock(SavedProviderTrackDataSource::class.java)
        // Idempotent per provider identity: same row for every replay.
        whenever(saved.saveTrack(any())).thenReturn(7L)
        val useCase = PersistStreamedSongUseCase(saved, object : MusicRepository by repo {
            override suspend fun recordRecentlyPlayed(songId: MediaId) {
                recorded.add(songId.value)
            }
        })

        useCase(streamSong())
        useCase(streamSong())

        assertThat(recorded).containsExactly("saved_7", "saved_7")
    }

    @Test
    fun transientDetection() {
        assertThat(streamSong().isTransientStream).isTrue()
        assertThat(deviceSong().isTransientStream).isFalse()
        // Saved library rows are not transient even with provider identity.
        assertThat(deviceSong().copy(id = MediaId("saved_7")).isTransientStream).isFalse()
        // Provider identity alone is not enough without a transient id.
        assertThat(
            deviceSong().copy(providerId = "jamendo", providerTrackId = "j1").isTransientStream
        ).isFalse()
    }

    @Test
    fun providerTrackMapping_carriesMetadataAndStreamFallback() {
        val track = streamSong().toProviderTrack()
        assertThat(track.providerId).isEqualTo("jamendo")
        assertThat(track.providerTrackId).isEqualTo("j1")
        assertThat(track.title).isEqualTo("Jam Track")
        assertThat(track.streamUri).isEqualTo("https://example.com/stream.mp3")
        assertThat(track.extra["streamUri"]).isEqualTo("https://example.com/stream.mp3")
    }
}
