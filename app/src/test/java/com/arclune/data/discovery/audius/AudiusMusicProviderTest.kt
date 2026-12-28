package com.arclune.data.discovery.audius

import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AudiusMusicProviderTest {

    private lateinit var provider: AudiusMusicProvider
    private val testDispatcher = UnconfinedTestDispatcher()
    private val gson = Gson()

    @Before
    fun setUp() {
        provider = AudiusMusicProvider(
            okHttpClient = OkHttpClient(),
            gson = gson,
            ioDispatcher = testDispatcher
        )
    }

    @Test
    fun mapToProviderTrack_extractsAllCoreFieldsCorrectly() {
        val json = JsonObject().apply {
            addProperty("id", "track_xyz")
            addProperty("title", "Sunset Horizon")
            addProperty("duration", 215)
            addProperty("is_downloadable", true)
            addProperty("genre", "Ambient")
            addProperty("release_date", "2024-05-12T00:00:00Z")
            addProperty("track_number", 4)
            addProperty("license", "CC-BY")
            val user = JsonObject().apply {
                addProperty("id", "artist_789")
                addProperty("name", "Solar Waves")
                addProperty("handle", "solarwaves")
            }
            add("user", user)
            val artwork = JsonObject().apply {
                addProperty("480x480", "https://creatornode.audius.co/art_480.jpg")
                addProperty("1000x1000", "https://creatornode.audius.co/art_1000.jpg")
            }
            add("artwork", artwork)
        }

        val track = provider.mapToProviderTrack(json)
        assertThat(track).isNotNull()
        track!!

        assertThat(track.providerId).isEqualTo("audius")
        assertThat(track.providerTrackId).isEqualTo("track_xyz")
        assertThat(track.title).isEqualTo("Sunset Horizon")
        assertThat(track.artist).isEqualTo("Solar Waves")
        assertThat(track.providerArtistId).isEqualTo("artist_789")
        assertThat(track.album).isNull()
        assertThat(track.genres).containsExactly("Ambient")
        assertThat(track.releaseDate).isEqualTo("2024-05-12T00:00:00Z")
        assertThat(track.trackNumber).isEqualTo(4)
        assertThat(track.durationMs).isEqualTo(215_000L)
        assertThat(track.artworkUrl).isEqualTo("https://creatornode.audius.co/art_1000.jpg")
        assertThat(track.streamUri).isEqualTo("https://discoveryprovider.audius.co/v1/tracks/track_xyz/stream?app_name=Arclune")
        assertThat(track.capabilities).contains("STREAM")
        assertThat(track.extra["genre"]).isEqualTo("Ambient")
        assertThat(track.extra["artist_id"]).isEqualTo("artist_789")
    }

    @Test
    fun mapToProviderTrack_artworkFallsBackWhenHighResMissingOrBlank() {
        val json = JsonObject().apply {
            addProperty("id", "track_fallback")
            addProperty("title", "Fallback Art")
            val artwork = JsonObject().apply {
                addProperty("1000x1000", "   ")
                addProperty("480x480", "https://creatornode.audius.co/art_480.jpg")
                addProperty("150x150", "https://creatornode.audius.co/art_150.jpg")
            }
            add("artwork", artwork)
        }

        val track = provider.mapToProviderTrack(json)!!
        assertThat(track.artworkUrl).isEqualTo("https://creatornode.audius.co/art_480.jpg")
    }

    @Test
    fun getPlaybackCapability_returnsFullPlayback() = runTest {
        val json = JsonObject().apply {
            addProperty("id", "audius_99")
            addProperty("title", "Deep Ocean")
        }
        val track = provider.mapToProviderTrack(json)!!

        val cap = provider.getPlaybackCapability(track)
        assertThat(cap).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        cap as PlaybackCapability.FullPlayback
        assertThat(cap.streamUrl).contains("audius_99/stream")
    }

    @Test
    fun getDownloadCapability_downloadable_returnsDownloadable() = runTest {
        val json = JsonObject().apply {
            addProperty("id", "audius_101")
            addProperty("title", "Cybernetic Pulse")
            addProperty("is_downloadable", true)
            val user = JsonObject().apply {
                addProperty("name", "Glitch")
            }
            add("user", user)
        }
        val track = provider.mapToProviderTrack(json)!!

        val cap = provider.getDownloadCapability(track)
        assertThat(cap).isInstanceOf(DownloadCapability.Downloadable::class.java)
        cap as DownloadCapability.Downloadable
        assertThat(cap.fileName).isEqualTo("Glitch - Cybernetic Pulse.mp3")
        assertThat(cap.sourceUrl).contains("audius_101/stream")
    }

    @Test
    fun getDownloadCapability_gatedOrDisallowed_returnsNotDownloadable() = runTest {
        val json = JsonObject().apply {
            addProperty("id", "audius_gated")
            addProperty("title", "Locked Track")
            addProperty("is_downloadable", false)
        }
        val track = provider.mapToProviderTrack(json)!!

        val cap = provider.getDownloadCapability(track)
        assertThat(cap).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun searchAlbums_strictlyFiltersIsAlbum_andAppliesPagination() = runTest {
        val server = okhttp3.mockwebserver.MockWebServer()
        server.start()
        try {
            provider.baseApiUrl = server.url("/v1").toString().trimEnd('/')
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "data": [
                        {
                          "id": "pl_ignored",
                          "playlist_name": "Workout Mix",
                          "is_album": false,
                          "user": { "id": "u1", "name": "Curator" }
                        },
                        {
                          "id": "alb_1",
                          "playlist_name": "Echoes",
                          "is_album": true,
                          "release_date": "2023-09-01",
                          "track_count": 10,
                          "user": { "id": "u2", "name": "Lunar", "handle": "lunar" },
                          "artwork": { "1000x1000": "https://art.audius/1000.jpg" }
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )

            val res = provider.searchAlbums("Echoes", limit = 15, offset = 30)
                as com.arclune.domain.catalog.CatalogResult.Success
            assertThat(res.data).hasSize(1)
            val album = res.data.single()
            assertThat(album.providerAlbumId).isEqualTo("alb_1")
            assertThat(album.title).isEqualTo("Echoes")
            assertThat(album.providerArtistId).isEqualTo("u2")
            assertThat(album.artworkUrl).isEqualTo("https://art.audius/1000.jpg")
            assertThat(album.collectionType).isEqualTo("album")

            val req = server.takeRequest()
            assertThat(req.path).contains("/v1/playlists/search")
            assertThat(req.path).contains("limit=15")
            assertThat(req.path).contains("offset=30")
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun getAlbum_fetchesTracksFallbackWhenHeaderOmitsTracks_andRespectsStrictStreamableFlag() = runTest {
        val server = okhttp3.mockwebserver.MockWebServer()
        server.start()
        try {
            provider.baseApiUrl = server.url("/v1").toString().trimEnd('/')
            // Header response wrapped in array (Audius API v1 shape), without embedded tracks
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "data": [
                        {
                          "id": "alb_9",
                          "playlist_name": "Night Lights",
                          "is_album": true,
                          "release_date": "2024-01-15",
                          "user": { "id": "u9", "name": "Neon Band" },
                          "artwork": { "480x480": "https://art.audius/480.jpg" }
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "data": [
                        {
                          "id": "t1",
                          "title": "Streamable Cut",
                          "duration": 200,
                          "is_streamable": true,
                          "is_downloadable": true,
                          "genre": "Electronic",
                          "user": { "id": "u9", "name": "Neon Band" }
                        },
                        {
                          "id": "t2",
                          "title": "Gated Cut",
                          "duration": 180,
                          "is_streamable": false,
                          "user": { "id": "u9", "name": "Neon Band" }
                        },
                        {
                          "id": "t3",
                          "title": "Ambiguous Cut",
                          "duration": 150,
                          "user": { "id": "u9", "name": "Neon Band" }
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )

            val res = provider.getAlbum("alb_9") as com.arclune.domain.catalog.CatalogResult.Success
            assertThat(res.data.title).isEqualTo("Night Lights")
            assertThat(res.data.trackCount).isEqualTo(3)
            assertThat(res.data.tracks.map { it.trackNumber }).containsExactly(1, 2, 3).inOrder()
            assertThat(res.data.tracks[0].availability)
                .isEqualTo(com.arclune.domain.catalog.TrackAvailability.Streamable(true))
            assertThat(res.data.tracks[0].downloadSupported).isTrue()
            // is_streamable == false OR missing must NOT assume Streamable
            assertThat(res.data.tracks[1].availability)
                .isEqualTo(com.arclune.domain.catalog.TrackAvailability.MetadataOnly)
            assertThat(res.data.tracks[2].availability)
                .isEqualTo(com.arclune.domain.catalog.TrackAvailability.MetadataOnly)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun artistEndpoints_andErrorHandling_workAndPropagateUnsupportedRelated() = runTest {
        val server = okhttp3.mockwebserver.MockWebServer()
        server.start()
        try {
            provider.baseApiUrl = server.url("/v1").toString().trimEnd('/')
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "data": [
                        {
                          "id": "u_42",
                          "name": "Solar Waves",
                          "handle": "solarwaves",
                          "profile_picture": { "1000x1000": "https://art.audius/u1000.jpg" }
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "data": {
                        "id": "u_42",
                        "name": "Solar Waves",
                        "profile_picture": { "480x480": "https://art.audius/u480.jpg" }
                      }
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "data": [
                        {
                          "id": "alb_77",
                          "playlist_name": "Solar Album",
                          "is_album": true,
                          "user": { "id": "u_42", "name": "Solar Waves" }
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "data": [
                        {
                          "id": "tr_42",
                          "title": "Orbit",
                          "duration": 140,
                          "is_streamable": true,
                          "user": { "id": "u_42", "name": "Solar Waves" }
                        }
                      ]
                    }
                    """.trimIndent()
                )
            )
            server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(404))
            server.enqueue(okhttp3.mockwebserver.MockResponse().setResponseCode(500))

            val searched = provider.searchArtists("Solar", limit = 10, offset = 5)
                as com.arclune.domain.catalog.CatalogResult.Success
            assertThat(searched.data.single().providerArtistId).isEqualTo("u_42")
            assertThat(searched.data.single().artworkUrl).isEqualTo("https://art.audius/u1000.jpg")

            val detail = provider.getArtist("u_42") as com.arclune.domain.catalog.CatalogResult.Success
            assertThat(detail.data.name).isEqualTo("Solar Waves")

            val albums = provider.getArtistAlbums("u_42", limit = 10, offset = 0)
                as com.arclune.domain.catalog.CatalogResult.Success
            assertThat(albums.data.single().providerAlbumId).isEqualTo("alb_77")

            val tracks = provider.getArtistTracks("u_42", limit = 10, offset = 0)
                as com.arclune.domain.catalog.CatalogResult.Success
            assertThat(tracks.data.single().providerArtistId).isEqualTo("u_42")
            assertThat(tracks.data.single().availability)
                .isEqualTo(com.arclune.domain.catalog.TrackAvailability.Streamable(true))

            assertThat(provider.getArtist("missing"))
                .isEqualTo(com.arclune.domain.catalog.CatalogResult.NotFound("audius", "missing"))
            assertThat(provider.getArtist("broken"))
                .isInstanceOf(com.arclune.domain.catalog.CatalogResult.Error::class.java)
            assertThat(
                com.arclune.domain.catalog.CatalogCapabilitySupport.getRelatedTracksOrUnsupported(
                    provider, "audius", "tr_42"
                )
            ).isEqualTo(com.arclune.domain.catalog.CatalogResult.Unsupported("audius", "getRelatedTracks"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun pagedSearchAndAlbumTracks_passLimitOffset_andUseRawPreFilterCountsForHasMore() = runTest {
        val server = okhttp3.mockwebserver.MockWebServer()
        server.start()
        try {
            provider.baseApiUrl = server.url("/v1").toString().trimEnd('/')
            // 1. Track search page 1 (2 items == limit 2 -> hasMore = true, next Offset(2))
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "data": [
                        { "id": "t1", "title": "First", "user": { "id": "u1", "name": "A" } },
                        { "id": "t2", "title": "Second", "user": { "id": "u1", "name": "A" } }
                      ]
                    }
                    """.trimIndent()
                )
            )
            // 2. Track search page 2 (1 item < limit 2 -> hasMore = false)
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "data": [
                        { "id": "t3", "title": "Third", "user": { "id": "u1", "name": "A" } }
                      ]
                    }
                    """.trimIndent()
                )
            )
            // 3. Album search page 1: 2 raw items (1 playlist filtered out, 1 album kept) -> still hasMore = true!
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "data": [
                        { "id": "pl_1", "playlist_name": "Mixtape", "is_album": false, "user": { "id": "u1", "name": "A" } },
                        { "id": "alb_1", "playlist_name": "LP One", "is_album": true, "user": { "id": "u1", "name": "A" } }
                      ]
                    }
                    """.trimIndent()
                )
            )
            // 4. Album tracks page with offset = 2
            server.enqueue(
                okhttp3.mockwebserver.MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "data": [
                        { "id": "at3", "title": "Album Track 3", "duration": 180, "is_streamable": true, "user": { "id": "u1", "name": "A" } }
                      ]
                    }
                    """.trimIndent()
                )
            )

            val trackPage1 = (provider.searchTracksPage("ambient", limit = 2, cursor = null)
                as com.arclune.domain.catalog.CatalogResult.Success).data
            assertThat(trackPage1.items.map { it.providerTrackId }).containsExactly("t1", "t2").inOrder()
            assertThat(trackPage1.hasMore).isTrue()
            assertThat(trackPage1.nextCursor).isEqualTo(com.arclune.domain.catalog.CatalogCursor.Offset(2))

            val trackPage2 = (provider.searchTracksPage("ambient", limit = 2, cursor = trackPage1.nextCursor)
                as com.arclune.domain.catalog.CatalogResult.Success).data
            assertThat(trackPage2.items.map { it.providerTrackId }).containsExactly("t3")
            assertThat(trackPage2.hasMore).isFalse()
            assertThat(trackPage2.nextCursor).isNull()

            val albumPage1 = (provider.searchAlbumsPage("lp", limit = 2, cursor = null)
                as com.arclune.domain.catalog.CatalogResult.Success).data
            assertThat(albumPage1.items.map { it.providerAlbumId }).containsExactly("alb_1")
            assertThat(albumPage1.hasMore).isTrue()
            assertThat(albumPage1.nextCursor).isEqualTo(com.arclune.domain.catalog.CatalogCursor.Offset(2))

            val albumTracksPage = (provider.getAlbumTracksPage("alb_1", limit = 2, cursor = com.arclune.domain.catalog.CatalogCursor.Offset(2))
                as com.arclune.domain.catalog.CatalogResult.Success).data
            assertThat(albumTracksPage.items.single().providerTrackId).isEqualTo("at3")
            assertThat(albumTracksPage.items.single().trackNumber).isEqualTo(3)
            assertThat(albumTracksPage.hasMore).isFalse()

            val req1 = server.takeRequest()
            assertThat(req1.path).contains("/v1/tracks/search")
            assertThat(req1.path).contains("limit=2")
            assertThat(req1.path).contains("offset=0")
            val req2 = server.takeRequest()
            assertThat(req2.path).contains("offset=2")
            server.takeRequest()
            val req4 = server.takeRequest()
            assertThat(req4.path).contains("/v1/playlists/alb_1/tracks")
            assertThat(req4.path).contains("limit=2")
            assertThat(req4.path).contains("offset=2")
        } finally {
            server.shutdown()
        }
    }
}
