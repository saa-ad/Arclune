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
            addProperty("license", "CC-BY")
            val user = JsonObject().apply {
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
        assertThat(track.durationMs).isEqualTo(215_000L)
        assertThat(track.artworkUrl).isEqualTo("https://creatornode.audius.co/art_480.jpg")
        assertThat(track.streamUri).isEqualTo("https://discoveryprovider.audius.co/v1/tracks/track_xyz/stream?app_name=Arclune")
        assertThat(track.capabilities).contains("STREAM")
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
}
