package com.arclune.domain.usecase

import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.db.FavoriteEntity
import com.arclune.data.db.HistoryEntity
import com.arclune.data.db.PlaylistSongEntity
import com.arclune.data.db.SongPlaybackSignal
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.MusicRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GetHomeRecommendationsUseCaseTest {

    private lateinit var musicRepository: MusicRepository

    @Before
    fun setUp() {
        musicRepository = mock(MusicRepository::class.java)
    }

    private fun localSong(
        id: String,
        title: String = "Track $id",
        artist: String = "Artist $id",
        album: String = "Album $id",
        genre: String? = null,
        genres: List<String> = emptyList(),
        durationMs: Long = 200_000L,
        year: Int = 2024,
        dateAdded: Long = 1_000L,
        artworkUri: Uri? = Uri.parse("https://example.com/$id.jpg"),
        source: SongSource = SongSource.DEVICE,
        uri: Uri = Uri.parse("file:///music/$id.mp3"),
        providerId: String? = null,
        providerTrackId: String? = null
    ): Song = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        source = source,
        uri = uri,
        artworkUri = artworkUri,
        year = year,
        dateAdded = dateAdded,
        providerId = providerId,
        providerTrackId = providerTrackId,
        genre = genre,
        genres = genres
    )

    private fun fakeFullProvider(id: String): MusicProvider = object : MusicProvider {
        override val providerId: String = id
        override val providerName: String = id
        override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> = Result.Success(emptyList())
        override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> = Result.Success(null)
        override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability =
            PlaybackCapability.NotPlayable
        override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability =
            DownloadCapability.NotDownloadable
        override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> = Result.Success(null)
        override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> = Result.Success(null)
    }

    @Test
    fun determinism_identicalInputsProduceIdenticalRankingsAcrossInstances() = runTest {
        val fav = localSong("f1", artist = "Aric", genre = "Indie Pop", year = 2025)
        val recent = localSong("r1", artist = "Aric", genre = "Lo-Fi", year = 2024)
        val candidates = (1..12).map { i ->
            localSong(
                id = "c$i",
                title = "Song $i",
                artist = if (i % 2 == 0) "Artist $i" else "Aric",
                album = "Album $i",
                genre = if (i % 3 == 0) "Indie Pop" else "Lo-Fi",
                dateAdded = i * 100L
            )
        }
        val pool = listOf(fav, recent) + candidates

        val useCaseA = GetHomeRecommendationsUseCase(musicRepository, providers = emptyList())
        val useCaseB = GetHomeRecommendationsUseCase(musicRepository, providers = emptyList())

        val first = useCaseA.generate(pool, listOf(recent), setOf(fav.id))
        val second = useCaseB.generate(pool, listOf(recent), setOf(fav.id))

        assertThat(first.songs.map { it.id.value })
            .containsExactlyElementsIn(second.songs.map { it.id.value })
            .inOrder()
        assertThat(first.isColdStart).isFalse()
    }

    @Test
    fun coldStart_emptyHistoryAndFavoritesStillProducesDeterministicLocalRecommendations() = runTest {
        val playlistSong = localSong("p1", artist = "Kaavish", genre = "Ghazal", dateAdded = 100L)
        val matchingArtist = localSong("c1", artist = "Kaavish", genre = "Acoustic", dateAdded = 200L)
        val olderTrack = localSong("c2", artist = "Other", genre = "Ambient", dateAdded = 50L)

        val useCase = GetHomeRecommendationsUseCase(musicRepository, providers = emptyList())
        val result = useCase.generate(
            librarySongs = listOf(olderTrack, playlistSong, matchingArtist),
            recentlyPlayed = emptyList(),
            favoriteIds = emptySet(),
            signals = GetHomeRecommendationsUseCase.PersistedSignals(
                playlistMemberships = listOf(PlaylistSongEntity(playlistId = 1L, songId = "p1", position = 0))
            )
        )

        assertThat(result.isColdStart).isTrue()
        assertThat(result.songs.map { it.id.value }).containsExactly("p1", "c1", "c2").inOrder()
    }

    @Test
    fun coldStart_emptyCandidatePoolReturnsEmptyResult() = runTest {
        val useCase = GetHomeRecommendationsUseCase(musicRepository, providers = emptyList())
        val result = useCase.generate(
            librarySongs = emptyList(),
            recentlyPlayed = emptyList(),
            favoriteIds = emptySet()
        )
        assertThat(result.songs).isEmpty()
    }

    @Test
    fun exclusions_favoritesBeyondTenAndHistoryBeyondTenAreExcluded() = runTest {
        val favs = (1..14).map { i ->
            localSong("fav_$i", artist = "FavArtist $i", genre = "Indie")
        }
        val recents = (1..14).map { i ->
            localSong("rec_$i", artist = "RecArtist $i", genre = "Indie")
        }
        val fresh = localSong("fresh_1", artist = "FreshArtist", genre = "Indie")
        val allSongs = favs + recents + fresh

        val useCase = GetHomeRecommendationsUseCase(musicRepository, providers = emptyList())
        val result = useCase.generate(
            librarySongs = allSongs,
            recentlyPlayed = recents,
            favoriteIds = favs.map { it.id }.toCollection(linkedSetOf())
        )

        assertThat(result.songs.map { it.id.value }).containsExactly("fresh_1")
        // UI favorites preserve addedAt DESC order from favoriteIds
        assertThat(result.resolvedFavorites.map { it.id.value }).containsExactlyElementsIn(favs.map { it.id.value }).inOrder()
    }

    @Test
    fun savedToDownloadedTransition_recognizedAndExcludedViaCanonicalIdentity() = runTest {
        val savedFavoriteId = MediaId("saved_42")
        whenever(musicRepository.getEquivalentSongIds(savedFavoriteId))
            .thenReturn(setOf("saved_42", "jamendo:jam_42", "download_9"))

        val downloadedRep = localSong(
            id = "download_9",
            title = "Echoes",
            artist = "Synth Band",
            genre = "Electronic",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("file:///downloads/echoes.mp3"),
            providerId = "jamendo",
            providerTrackId = "jam_42"
        )
        val unrelatedSameGenre = localSong(
            id = "local_2",
            title = "Midnight",
            artist = "Synth Band",
            genre = "Electronic"
        )

        val useCase = GetHomeRecommendationsUseCase(musicRepository, providers = emptyList())
        val result = useCase.generate(
            librarySongs = listOf(downloadedRep, unrelatedSameGenre),
            recentlyPlayed = emptyList(),
            favoriteIds = setOf(savedFavoriteId)
        )

        assertThat(result.resolvedFavorites.map { it.id.value }).containsExactly("download_9")
        assertThat(result.songs.map { it.id.value }).containsExactly("local_2")
    }

    @Test
    fun distinctRecordingsWithSimilarTitles_notMistakenlyExcludedOrMerged() {
        val studio = localSong(
            id = "1",
            title = "Yesterday",
            artist = "Beatles",
            album = "Help!",
            durationMs = 125_000L
        )
        val liveVersion = localSong(
            id = "2",
            title = "Yesterday (Live)",
            artist = "Beatles",
            album = "Live at Budokan",
            durationMs = 185_000L
        )
        val coverArtist = localSong(
            id = "3",
            title = "Yesterday",
            artist = "Different Singer",
            album = "Covers",
            durationMs = 125_000L
        )

        assertThat(GetHomeRecommendationsUseCase.areSameRecording(studio, liveVersion)).isFalse()
        assertThat(GetHomeRecommendationsUseCase.areSameRecording(studio, coverArtist)).isFalse()
    }

    @Test
    fun availabilityAndItunesFiltering_allowsResolvableMetadataAndRejectsPreviewsAndBrokenUris() = runTest {
        val seed = localSong("seed", artist = "Seed", genre = "Pop")
        val previewSong = localSong(
            id = "prev_1",
            artist = "Seed",
            genre = "Pop",
            source = SongSource.PREVIEW,
            uri = Uri.parse("https://audio-ssl.itunes.apple.com/preview.m4a"),
            providerId = "itunes",
            providerTrackId = "it1"
        )
        val disguisedItunesPreview = localSong(
            id = "saved_it_prev",
            artist = "Seed",
            genre = "Pop",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("https://audio-ssl.itunes.apple.com/30s.m4a"),
            providerId = "iTunes",
            providerTrackId = "it2"
        )
        val unresolvedInvalid = localSong(
            id = "broken_1",
            artist = "Seed",
            genre = "Pop",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = null,
            providerTrackId = null
        )
        val unresolvedNoProviderItunes = localSong(
            id = "saved_it_unavail",
            artist = "Seed",
            genre = "Pop",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "itunes",
            providerTrackId = "it3"
        )
        val awaitingJioSaavn = localSong(
            id = "saved_js_1",
            artist = "Seed",
            genre = "Pop",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jiosaavn",
            providerTrackId = "js_99"
        )

        val useCase = GetHomeRecommendationsUseCase(
            musicRepository = musicRepository,
            providers = listOf(fakeFullProvider("jiosaavn"))
        )
        val result = useCase.generate(
            librarySongs = listOf(
                seed,
                previewSong,
                disguisedItunesPreview,
                unresolvedInvalid,
                unresolvedNoProviderItunes,
                awaitingJioSaavn
            ),
            recentlyPlayed = emptyList(),
            favoriteIds = setOf(seed.id)
        )

        assertThat(result.songs.map { it.id.value }).containsExactly("saved_js_1")
    }

    @Test
    fun collaborationAndMultiGenre_matchingSurfacesGenreDiscoveryWithoutOverRewardingUnknownMetadata() = runTest {
        val seed = localSong(
            id = "seed",
            title = "Qawwali Night",
            artist = "Arijit Singh feat. Shreya Ghoshal",
            album = "Soulful",
            genre = "Sufi",
            genres = listOf("Sufi", "Acoustic")
        )
        val discoveryGenreMatch = localSong(
            id = "disc_1",
            title = "Quiet Echo",
            artist = "Kaavish",
            album = "Gunkali",
            genre = "Acoustic",
            genres = listOf("Acoustic")
        )
        val collabMatch = localSong(
            id = "collab_1",
            title = "Duet",
            artist = "Arijit Singh",
            album = "Other Album",
            genre = "Pop"
        )
        val unknownMeta = localSong(
            id = "unk_1",
            title = "01_track.mp3",
            artist = "Unknown Artist",
            album = "Unknown Album",
            genre = null,
            artworkUri = null,
            durationMs = 0L,
            year = 0
        )

        val useCase = GetHomeRecommendationsUseCase(musicRepository, providers = emptyList())
        val result = useCase.generate(
            librarySongs = listOf(seed, unknownMeta, collabMatch, discoveryGenreMatch),
            recentlyPlayed = emptyList(),
            favoriteIds = setOf(seed.id)
        )

        assertThat(result.songs.take(2).map { it.id.value }).containsExactly("disc_1", "collab_1")
        assertThat(result.songs.last().id.value).isEqualTo("unk_1")
    }

    @Test
    fun diversityConstraints_capSameArtistAlbumAndUnknownArtistsWithoutDuplication() = runTest {
        val seed = localSong("seed", artist = "Seed", genre = "Electronic")
        val sameArtistSameAlbum = (1..4).map { i ->
            localSong("sa_$i", artist = "Daft Punk", album = "Discovery", genre = "Electronic")
        }
        val unknownArtists = (1..4).map { i ->
            localSong("ua_$i", artist = "Unknown Artist", album = "Unknown Album", genre = "Electronic")
        }
        val varied = (1..4).map { i ->
            localSong("v_$i", artist = "Artist $i", album = "Album $i", genre = "Electronic")
        }

        val useCase = GetHomeRecommendationsUseCase(musicRepository, providers = emptyList())
        val result = useCase.generate(
            librarySongs = listOf(seed) + sameArtistSameAlbum + unknownArtists + varied,
            recentlyPlayed = emptyList(),
            favoriteIds = setOf(seed.id),
            limit = 8
        )

        assertThat(result.songs).hasSize(8)
        assertThat(result.songs.map { it.id.value }.distinct()).hasSize(8)
        assertThat(result.songs.count { it.artist == "Daft Punk" }).isAtMost(2)
        assertThat(result.songs.count { it.artist == "Unknown Artist" }).isAtMost(2)
    }

    @Test
    fun qualifyingListeningAndRecency_outweighQuickSkipsInScoring() = runTest {
        val recentQuickSkip = localSong("skip_seed", artist = "SkipArtist", genre = "Metal")
        val qualifyingPlaySong = localSong("qual_seed", artist = "QualArtist", genre = "Jazz")

        val metalCandidate = localSong("cand_metal", artist = "SkipArtist", genre = "Metal")
        val jazzCandidate = localSong("cand_jazz", artist = "New Jazz Band", genre = "Jazz")

        val now = 10_000_000L
        val signals = GetHomeRecommendationsUseCase.PersistedSignals(
            historyEntries = listOf(
                HistoryEntity(songId = "skip_seed", playedAt = now),
                HistoryEntity(songId = "qual_seed", playedAt = now - 3_600_000L)
            ),
            playbackSignals = listOf(
                SongPlaybackSignal(
                    songId = "skip_seed",
                    artist = "SkipArtist",
                    playCount = 1,
                    qualifyingPlayCount = 0,
                    totalListenedMs = 3_000L,
                    lastPlayedAt = now
                ),
                SongPlaybackSignal(
                    songId = "qual_seed",
                    artist = "QualArtist",
                    playCount = 4,
                    qualifyingPlayCount = 4,
                    totalListenedMs = 720_000L,
                    lastPlayedAt = now - 3_600_000L
                )
            )
        )

        val useCase = GetHomeRecommendationsUseCase(musicRepository, providers = emptyList())
        val result = useCase.generate(
            librarySongs = listOf(recentQuickSkip, qualifyingPlaySong, metalCandidate, jazzCandidate),
            recentlyPlayed = listOf(recentQuickSkip, qualifyingPlaySong),
            favoriteIds = emptySet(),
            signals = signals
        )

        assertThat(result.songs.first().id.value).isEqualTo("cand_jazz")
    }
}
