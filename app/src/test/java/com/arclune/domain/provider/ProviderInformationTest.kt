package com.arclune.domain.provider

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.components.resolveSongProviderLabel
import com.arclune.ui.components.resolveSongSourceLabel
import com.arclune.ui.discover.resolveDiscoveryItemProviderLabel
import com.arclune.ui.discover.resolveDiscoveryItemSourceLabel
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProviderInformationTest {

    @Test
    fun providerFormatter_formatsJioSaavnCorrectly() {
        assertThat(ProviderFormatter.format("jiosaavn")).isEqualTo("JioSaavn")
        assertThat(ProviderFormatter.format("JIOSAAVN")).isEqualTo("JioSaavn")
        assertThat(ProviderFormatter.format(" JioSaavn ")).isEqualTo("JioSaavn")
    }

    @Test
    fun providerFormatter_formatsAppleMusicCorrectly() {
        assertThat(ProviderFormatter.format("itunes")).isEqualTo("Apple Music")
        assertThat(ProviderFormatter.format("ITUNES")).isEqualTo("Apple Music")
        assertThat(ProviderFormatter.format("apple")).isEqualTo("Apple Music")
        assertThat(ProviderFormatter.format("applemusic")).isEqualTo("Apple Music")
        assertThat(ProviderFormatter.format("apple_music")).isEqualTo("Apple Music")
    }

    @Test
    fun providerFormatter_formatsNetEaseCorrectly() {
        assertThat(ProviderFormatter.format("netease")).isEqualTo("NetEase")
        assertThat(ProviderFormatter.format("163")).isEqualTo("NetEase")
    }

    @Test
    fun providerFormatter_formatsKuGouCorrectly() {
        assertThat(ProviderFormatter.format("kugou")).isEqualTo("KuGou")
        assertThat(ProviderFormatter.format("KUGOU")).isEqualTo("KuGou")
    }

    @Test
    fun providerFormatter_formatsJamendoCorrectly() {
        assertThat(ProviderFormatter.format("jamendo")).isEqualTo("Jamendo")
    }

    @Test
    fun providerFormatter_formatsCcMixterCorrectly() {
        assertThat(ProviderFormatter.format("ccmixter")).isEqualTo("ccMixter")
    }

    @Test
    fun providerFormatter_formatsInternetArchiveCorrectly() {
        assertThat(ProviderFormatter.format("archive")).isEqualTo("Internet Archive")
        assertThat(ProviderFormatter.format("archiveorg")).isEqualTo("Internet Archive")
        assertThat(ProviderFormatter.format("internet_archive")).isEqualTo("Internet Archive")
        assertThat(ProviderFormatter.format("internetarchive")).isEqualTo("Internet Archive")
    }

    @Test
    fun providerFormatter_formatsMusopenAndOpenverseAndMp3PmCorrectly() {
        assertThat(ProviderFormatter.format("musopen")).isEqualTo("Musopen")
        assertThat(ProviderFormatter.format("openverse")).isEqualTo("Openverse")
        assertThat(ProviderFormatter.format("mp3pm")).isEqualTo("MP3.pm")
    }

    @Test
    fun providerFormatter_formatsArbitraryProviderWithoutHardcoding() {
        assertThat(ProviderFormatter.format("bandcamp")).isEqualTo("Bandcamp")
        assertThat(ProviderFormatter.format("SPOTIFY")).isEqualTo("Spotify")
        assertThat(ProviderFormatter.format("SoundCloud")).isEqualTo("SoundCloud")
    }

    @Test
    fun providerFormatter_handlesMissingOrUnknownProviderGracefully() {
        assertThat(ProviderFormatter.format(null)).isEqualTo("Unknown")
        assertThat(ProviderFormatter.format("")).isEqualTo("Unknown")
        assertThat(ProviderFormatter.format("   ")).isEqualTo("Unknown")
    }

    @Test
    fun songDetails_sourceDisplaysPreview_whenSongHasPreviewSource() {
        val song = createTestSong(
            providerId = "jiosaavn",
            providerTrackId = "track_123",
            source = SongSource.PREVIEW
        )
        assertThat(resolveSongSourceLabel(song)).isEqualTo("30s Preview")
        assertThat(resolveSongProviderLabel(song)).isEqualTo("JioSaavn")
    }

    @Test
    fun songDetails_sourceDisplaysPreview_whenSongIsPreviewSource() {
        val song = createTestSong(
            providerId = null,
            providerTrackId = null,
            source = SongSource.PREVIEW
        )
        assertThat(resolveSongSourceLabel(song)).isEqualTo("30s Preview")
        assertThat(resolveSongProviderLabel(song)).isEqualTo("Unknown")
    }

    @Test
    fun songDetails_sourceDisplaysDeviceStorage_whenSongIsDeviceSource() {
        val song = createTestSong(
            providerId = null,
            providerTrackId = null,
            source = SongSource.DEVICE
        )
        assertThat(resolveSongSourceLabel(song)).isEqualTo("Device Storage (Local)")
        assertThat(resolveSongProviderLabel(song)).isEqualTo("Unknown")
    }

    @Test
    fun songDetails_sourceDisplaysOfflineDownloadOnlyForLocalFileUri() {
        val localDownload = createTestSong(
            providerId = "jiosaavn",
            providerTrackId = "jio_456",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("file:///downloads/track.mp3")
        )
        val savedOnline = createTestSong(
            providerId = "jiosaavn",
            providerTrackId = "jio_456",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY
        )
        assertThat(resolveSongSourceLabel(localDownload)).isEqualTo("Offline Download (Local)")
        assertThat(resolveSongSourceLabel(savedOnline)).isEqualTo("Saved Online Track")
        assertThat(resolveSongProviderLabel(localDownload)).isEqualTo("JioSaavn")
    }

    @Test
    fun songDetails_providerDisplaysCatalogProvider_independentOfPlaybackServiceOrStreamUrl() {
        val song = createTestSong(
            providerId = "jiosaavn",
            providerTrackId = "jio_999",
            source = SongSource.PREVIEW,
            uri = Uri.parse("https://fallback-cdn.example.com/audio/proxy.mp3")
        )

        assertThat(resolveSongSourceLabel(song)).isEqualTo("30s Preview")
        assertThat(resolveSongProviderLabel(song)).isEqualTo("JioSaavn")
    }

    @Test
    fun discoveryItemDetails_sourceDisplaysOnlineTrack_andProviderDisplaysCatalogProvider() {
        val item = DiscoveryItem(
            provider = "netease",
            providerItemId = "ne_123",
            title = "Test Song",
            artist = "Test Artist"
        )

        assertThat(resolveDiscoveryItemSourceLabel(item)).isEqualTo("Online Track")
        assertThat(resolveDiscoveryItemProviderLabel(item)).isEqualTo("NetEase")
    }

    @Test
    fun missingProviderMetadata_displaysUnknownWithoutMisleadingLabels() {
        val songWithNoProvider = createTestSong(
            providerId = null,
            providerTrackId = null,
            source = SongSource.DEVICE
        )

        // Must display "Unknown" and never guess or mislead the user by claiming a provider like Apple Music or JioSaavn
        assertThat(resolveSongProviderLabel(songWithNoProvider)).isEqualTo("Unknown")
    }

    private fun createTestSong(
        providerId: String?,
        providerTrackId: String?,
        source: SongSource,
        uri: Uri = Uri.EMPTY
    ): Song = Song(
        id = MediaId("song_test_${providerTrackId ?: "local"}"),
        title = "Test Title",
        artist = "Test Artist",
        album = "Test Album",
        durationMs = 180_000L,
        source = source,
        uri = uri,
        providerId = providerId,
        providerTrackId = providerTrackId
    )
}
