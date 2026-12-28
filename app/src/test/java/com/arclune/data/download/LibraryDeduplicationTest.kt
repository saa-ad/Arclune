package com.arclune.data.download

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LibraryDeduplicationTest {

    private fun makeSong(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        durationMs: Long = 180_000L,
        source: SongSource = SongSource.DEVICE,
        uri: Uri = Uri.parse("file:///music/$id.mp3"),
        artworkUri: Uri? = null,
        providerId: String? = null,
        providerTrackId: String? = null
    ) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        source = source,
        uri = uri,
        artworkUri = artworkUri,
        providerId = providerId,
        providerTrackId = providerTrackId
    )

    @Test
    fun shortTitlePrefix_doesNotCollide_runVsRunaway() {
        val run = makeSong("1", "Run", "BTS")
        val runaway = makeSong("2", "Runaway", "BTS")
        val love = makeSong("3", "Love", "Keyshia Cole")
        val lovely = makeSong("4", "Lovely", "Keyshia Cole")
        val one = makeSong("5", "One", "U2")
        val oneMoreTime = makeSong("6", "One More Time", "U2")

        val result = DownloadedMediaDataSource.deduplicateLibrarySongs(
            listOf(run, runaway, love, lovely, one, oneMoreTime)
        )

        assertThat(result.map { it.title }).containsExactly(
            "Run",
            "Runaway",
            "Love",
            "Lovely",
            "One",
            "One More Time"
        ).inOrder()
    }

    @Test
    fun punctuationOnlyTitles_doNotCollapse() {
        val q = makeSong("1", "???", "Artist")
        val bang = makeSong("2", "!!!", "Artist")

        val result = DownloadedMediaDataSource.deduplicateLibrarySongs(listOf(q, bang))

        assertThat(result.map { it.id.value }).containsExactly("1", "2").inOrder()
    }

    @Test
    fun legitimateNoiseTagsAndNormalization_deduplicateCorrectly() {
        val device = makeSong("1", "  Barsaat (Official Video) ", "Arijit Singh")
        val download = makeSong(
            id = "download_9",
            title = "Barsaat",
            artist = "arijit singh",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("file:///downloads/barsaat.mp3")
        )
        val diacriticDevice = makeSong("2", "Déjà Vu [Lyrics]", "Olivia Rodrigo")
        val cleanSaved = makeSong(
            id = "saved_3",
            title = "Deja Vu - Official Audio",
            artist = "Olivia Rodrigo",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jamendo",
            providerTrackId = "3"
        )

        val result = DownloadedMediaDataSource.deduplicateLibrarySongs(
            listOf(device, download, diacriticDevice, cleanSaved)
        )

        assertThat(result.map { it.id.value }).containsExactly("download_9", "saved_3").inOrder()
    }

    @Test
    fun distinctEditionsAndDistinctArtists_remainSeparate() {
        val original = makeSong("1", "Dawn", "Artist A")
        val remix = makeSong("2", "Dawn (Remix)", "Artist A")
        val acoustic = makeSong("3", "Dawn (Acoustic)", "Artist A")
        val otherArtist = makeSong("4", "Dawn", "Artist B")

        val result = DownloadedMediaDataSource.deduplicateLibrarySongs(
            listOf(original, remix, acoustic, otherArtist)
        )

        assertThat(result.map { it.id.value }).containsExactly("1", "2", "3", "4").inOrder()
    }

    @Test
    fun sourcePriority_downloadedFileBeatsSavedAndDevice_regardlessOfOrder() {
        val downloadFirst = makeSong(
            id = "download_1",
            title = "Midnight",
            artist = "Artist",
            durationMs = 0L,
            artworkUri = null,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("file:///downloads/midnight.mp3"),
            providerId = "jamendo",
            providerTrackId = "p1"
        )
        val saved = makeSong(
            id = "saved_5",
            title = "Midnight (Official)",
            artist = "Artist",
            durationMs = 200_000L,
            artworkUri = Uri.parse("https://example.com/art.jpg"),
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jamendo",
            providerTrackId = "p1"
        )
        val deviceWithArt = makeSong(
            id = "99",
            title = "Midnight",
            artist = "Artist",
            durationMs = 200_000L,
            artworkUri = Uri.parse("content://media/external/audio/albumart/1"),
            source = SongSource.DEVICE
        )

        val result = DownloadedMediaDataSource.deduplicateLibrarySongs(
            listOf(downloadFirst, saved, deviceWithArt)
        )

        assertThat(result).hasSize(1)
        assertThat(result.single().id).isEqualTo(MediaId("download_1"))
    }

    @Test
    fun missingArtist_mergesWithSameTitleAndDoesNotMergeDifferentNamedArtists() {
        val unknown = makeSong("1", "Echo", "Unknown Artist", source = SongSource.DEVICE)
        val named = makeSong(
            id = "download_2",
            title = "Echo",
            artist = "Bonobo",
            source = SongSource.ARCLUNE_DOWNLOAD
        )
        val anotherArtistSameTitle = makeSong("3", "Echo", "Moderat", source = SongSource.DEVICE)

        val result = DownloadedMediaDataSource.deduplicateLibrarySongs(
            listOf(unknown, named, anotherArtistSameTitle)
        )

        assertThat(result.map { it.id.value }).containsExactly("download_2", "3").inOrder()
    }

    @Test
    fun collabArtist_matchesSolo_butDifferentCollabsStayDistinct() {
        val solo = makeSong("1", "Starlight", "Artist A", source = SongSource.DEVICE)
        val collabB = makeSong(
            id = "download_1",
            title = "Starlight",
            artist = "Artist A feat. Artist B",
            source = SongSource.ARCLUNE_DOWNLOAD
        )
        val otherTrackWithCollab = makeSong("2", "Nightfall", "Artist X feat. Artist Y")
        val differentCollab = makeSong("3", "Nightfall", "Artist X feat. Artist Z")

        val result = DownloadedMediaDataSource.deduplicateLibrarySongs(
            listOf(solo, collabB, otherTrackWithCollab, differentCollab)
        )

        assertThat(result.map { it.id.value }).containsExactly("download_1", "2", "3").inOrder()
    }

    @Test
    fun providerIdentity_deduplicatesEvenWithDifferentlyFormattedTitles() {
        val saved = makeSong(
            id = "saved_42",
            title = "Skyline (Radio Mix)",
            artist = "Kiasmos",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jamendo",
            providerTrackId = "j_42"
        )
        val downloaded = makeSong(
            id = "download_7",
            title = "Skyline",
            artist = "Kiasmos",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("file:///downloads/skyline.mp3"),
            providerId = "Jamendo",
            providerTrackId = "j_42"
        )

        val result = DownloadedMediaDataSource.deduplicateLibrarySongs(listOf(saved, downloaded))

        assertThat(result.map { it.id.value }).containsExactly("download_7")
    }

    @Test
    fun largeLibrary_completesLinearTimeWithoutFalseMerges() {
        // Worst-case stress: 5,000 shared-title tracks with distinct artists + 5,000 prefix titles.
        val songs = ArrayList<Song>(10_000)
        for (i in 0 until 5_000) {
            songs.add(makeSong("same_$i", "Untitled", "Artist $i"))
            songs.add(makeSong("prefix_$i", "Song ${"a".repeat((i % 8) + 1)} $i", "Artist $i"))
        }

        val startNs = System.nanoTime()
        val result = DownloadedMediaDataSource.deduplicateLibrarySongs(songs)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertThat(result).hasSize(10_000)
        assertThat(elapsedMs).isLessThan(2_000L)
    }

    @Test
    fun sameProviderWinner_mergesMissingMetadataFromSavedDuplicate() {
        val sparseDownload = makeSong(
            id = "download_10",
            title = "Horizon",
            artist = "Tycho",
            album = "Unknown Album",
            durationMs = 0L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("file:///downloads/horizon.mp3"),
            providerId = "jiosaavn",
            providerTrackId = "js_10"
        )
        val richSaved = makeSong(
            id = "saved_5",
            title = "Horizon",
            artist = "Tycho",
            album = "Dive",
            durationMs = 230_000L,
            artworkUri = Uri.parse("https://img.example/dive.jpg"),
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jiosaavn",
            providerTrackId = "js_10"
        ).copy(
            trackNumber = 3,
            discNumber = 1,
            year = 2011,
            genre = "Ambient",
            genres = listOf("Ambient", "IDM"),
            language = "instrumental",
            providerAlbumId = "alb_dive",
            providerArtistId = "art_tycho"
        )

        val result = DownloadedMediaDataSource.deduplicateLibrarySongs(listOf(sparseDownload, richSaved))
        assertThat(result).hasSize(1)
        val winner = result.single()
        assertThat(winner.id).isEqualTo(MediaId("download_10"))
        assertThat(winner.album).isEqualTo("Dive")
        assertThat(winner.durationMs).isEqualTo(230_000L)
        assertThat(winner.trackNumber).isEqualTo(3)
        assertThat(winner.discNumber).isEqualTo(1)
        assertThat(winner.year).isEqualTo(2011)
        assertThat(winner.genres).containsExactly("Ambient", "IDM").inOrder()
        assertThat(winner.language).isEqualTo("instrumental")
        assertThat(winner.providerAlbumId).isEqualTo("alb_dive")
        assertThat(winner.providerArtistId).isEqualTo("art_tycho")
    }

    @Test
    fun crossProviderAndDeviceIsolation_neverCopiesProviderIdentityFields() {
        val jioDownload = makeSong(
            id = "download_20",
            title = "Echoes",
            artist = "Artist One",
            album = "Unknown Album",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("file:///downloads/echoes.mp3"),
            providerId = "jiosaavn",
            providerTrackId = "js_20"
        )
        val jamendoSaved = makeSong(
            id = "saved_21",
            title = "Echoes",
            artist = "Artist One",
            album = "Jamendo Album",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jamendo",
            providerTrackId = "jam_21"
        ).copy(
            year = 2020,
            providerAlbumId = "foreign_jam_alb",
            providerArtistId = "foreign_jam_art"
        )

        val crossMerged = DownloadedMediaDataSource.deduplicateLibrarySongs(listOf(jioDownload, jamendoSaved)).single()
        assertThat(crossMerged.id).isEqualTo(MediaId("download_20"))
        assertThat(crossMerged.album).isEqualTo("Jamendo Album")
        assertThat(crossMerged.year).isEqualTo(2020)
        assertThat(crossMerged.providerId).isEqualTo("jiosaavn")
        assertThat(crossMerged.providerAlbumId).isNull()
        assertThat(crossMerged.providerArtistId).isNull()

        // Device winner (against another DEVICE entry or unmatched provider id tie check):
        val deviceTrack = makeSong(
            id = "100",
            title = "Local Only",
            artist = "Local Artist",
            source = SongSource.DEVICE
        )
        val previewOrOther = makeSong(
            id = "other_1",
            title = "Local Only",
            artist = "Local Artist",
            source = SongSource.PREVIEW,
            providerId = "itunes",
            providerTrackId = "it_1"
        ).copy(providerAlbumId = "it_alb", providerArtistId = "it_art")

        val deviceWinner = DownloadedMediaDataSource.deduplicateLibrarySongs(listOf(deviceTrack, previewOrOther)).single()
        assertThat(deviceWinner.source).isEqualTo(SongSource.DEVICE)
        assertThat(deviceWinner.providerId).isNull()
        assertThat(deviceWinner.providerTrackId).isNull()
        assertThat(deviceWinner.providerAlbumId).isNull()
        assertThat(deviceWinner.providerArtistId).isNull()
    }
}
