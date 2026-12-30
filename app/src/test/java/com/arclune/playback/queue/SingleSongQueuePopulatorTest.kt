package com.arclune.playback.queue

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.recommendation.PlaylistRecommendationCandidateSource
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.recommendation.RecommendationCandidateBatch
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.usecase.GetPlaylistRecommendationCandidatesUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class SingleSongQueuePopulatorTest {

    private class FakeSettings(enabled: Boolean = true) : SettingsRepository {
        private val autoQueue = MutableStateFlow(enabled)
        override val themeMode: Flow<String> = MutableStateFlow("crimson")
        override val isDarkTheme: Flow<Boolean> = MutableStateFlow(true)
        override val isVisualizerEnabled: Flow<Boolean> = MutableStateFlow(true)
        override val visualizerModeIndex: Flow<Int> = MutableStateFlow(0)
        override val visualizerSensitivity: Flow<Float> = MutableStateFlow(1.0f)
        override val autoQueueSimilarEnabled: Flow<Boolean> = autoQueue
        override suspend fun setThemeMode(mode: String) {}
        override suspend fun setDarkTheme(isDark: Boolean) {}
        override suspend fun setVisualizerEnabled(enabled: Boolean) {}
        override suspend fun setVisualizerModeIndex(index: Int) {}
        override suspend fun setVisualizerSensitivity(sensitivity: Float) {}
        override suspend fun setAutoQueueSimilarEnabled(enabled: Boolean) { autoQueue.value = enabled }
    }

    private fun song(
        id: String,
        title: String,
        artist: String,
        album: String = "Album",
        genre: String? = "Synthwave",
        isPreview: Boolean = false,
        providerId: String? = null,
        providerTrackId: String? = null
    ) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = if (isPreview) 30_000L else 210_000L,
        source = if (isPreview) SongSource.PREVIEW else SongSource.DEVICE,
        uri = Mockito.mock(Uri::class.java),
        genre = genre,
        providerId = providerId,
        providerTrackId = providerTrackId
    )

    @Test
    fun populateSimilarTracks_returnsSimilarTracks_excludesSeedDuplicatesUnrelatedAndPreviews() = runTest {
        val seed = song("seed", "Night Drive", "Synth Artist", genre = "Synthwave")
        val similar1 = song("s1", "Midnight Pulse", "Synth Artist", genre = "Synthwave")
        val similar2 = song("s2", "Neon Road", "Wave Maker", genre = "Synthwave")
        val duplicateOfSimilar1 = song(
            "s1_dup", "Midnight Pulse", "Synth Artist",
            genre = "Synthwave", providerId = "jiosaavn", providerTrackId = "js_1"
        )
        val previewCandidate = song("p1", "Preview Only Song", "Synth Artist", genre = "Synthwave", isPreview = true)
        val unrelated = song("u1", "Baroque Fugue", "Classical Composer", album = "Symphonies", genre = "Classical")

        val musicRepo = Mockito.mock(MusicRepository::class.java)
        whenever(musicRepo.getSongs()).thenReturn(
            flowOf(listOf(seed, similar1, duplicateOfSimilar1, similar2, previewCandidate, unrelated))
        )
        whenever(musicRepo.getRecentlyPlayedSongs()).thenReturn(flowOf(emptyList()))

        val populator = SingleSongQueuePopulator(
            recommendationEngine = PlaylistRecommendationEngine(),
            getRecommendationCandidatesUseCase = GetPlaylistRecommendationCandidatesUseCase(
                PlaylistRecommendationCandidateSource.None
            ),
            musicRepository = musicRepo,
            settingsRepository = FakeSettings(enabled = true)
        )

        val result = populator.populateSimilarTracks(seed, limit = 10)
        val ids = result.map { it.id.value }

        assertThat(ids).doesNotContain("seed")
        assertThat(ids).doesNotContain("p1")
        assertThat(ids).doesNotContain("u1")
        assertThat(result.map { it.title }).containsExactly("Midnight Pulse", "Neon Road")
        // Canonical duplicate (same title/artist) must not appear twice
        assertThat(result.map { it.title.lowercase() }.distinct().size).isEqualTo(result.size)
    }

    @Test
    fun populateSimilarTracks_avoidsRecentlyPlayedWhenEnoughNonRecentExist() = runTest {
        val seed = song("seed", "Seed", "Artist A", genre = "Rock")
        val recent = song("r1", "Recent One", "Artist A", genre = "Rock")
        val fresh1 = song("f1", "Fresh One", "Artist A", genre = "Rock")
        val fresh2 = song("f2", "Fresh Two", "Artist A", genre = "Rock")
        val fresh3 = song("f3", "Fresh Three", "Artist A", genre = "Rock")

        val musicRepo = Mockito.mock(MusicRepository::class.java)
        whenever(musicRepo.getSongs()).thenReturn(flowOf(listOf(seed, recent, fresh1, fresh2, fresh3)))
        whenever(musicRepo.getRecentlyPlayedSongs()).thenReturn(flowOf(listOf(recent)))

        val populator = SingleSongQueuePopulator(
            recommendationEngine = PlaylistRecommendationEngine(),
            getRecommendationCandidatesUseCase = GetPlaylistRecommendationCandidatesUseCase(
                PlaylistRecommendationCandidateSource.None
            ),
            musicRepository = musicRepo,
            settingsRepository = FakeSettings(enabled = true)
        )

        val result = populator.populateSimilarTracks(seed, limit = 3)
        assertThat(result.map { it.id.value }).containsExactly("f1", "f2", "f3")
    }

    @Test
    fun populateSimilarTracks_handlesFailuresAndDisabledPreferenceGracefully() = runTest {
        val seed = song("seed", "Seed", "Artist A", genre = "Pop")
        val musicRepo = Mockito.mock(MusicRepository::class.java)
        whenever(musicRepo.getSongs()).thenThrow(RuntimeException("DB read failed"))
        whenever(musicRepo.getRecentlyPlayedSongs()).thenThrow(RuntimeException("History failed"))

        val failingSource = object : PlaylistRecommendationCandidateSource {
            override suspend fun retrieveCandidates(
                request: com.arclune.domain.recommendation.RecommendationCandidateRequest
            ): RecommendationCandidateBatch {
                throw RuntimeException("Network offline")
            }
        }

        val populator = SingleSongQueuePopulator(
            recommendationEngine = PlaylistRecommendationEngine(),
            getRecommendationCandidatesUseCase = GetPlaylistRecommendationCandidatesUseCase(failingSource),
            musicRepository = musicRepo,
            settingsRepository = FakeSettings(enabled = true)
        )
        assertThat(populator.populateSimilarTracks(seed)).isEmpty()

        val disabledPopulator = SingleSongQueuePopulator(
            recommendationEngine = PlaylistRecommendationEngine(),
            getRecommendationCandidatesUseCase = GetPlaylistRecommendationCandidatesUseCase(
                PlaylistRecommendationCandidateSource.None
            ),
            musicRepository = musicRepo,
            settingsRepository = FakeSettings(enabled = false)
        )
        assertThat(disabledPopulator.populateSimilarTracks(seed)).isEmpty()
    }
}
