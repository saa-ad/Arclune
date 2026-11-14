package com.arclune.data.lyrics

import com.arclune.domain.model.LyricsState
import com.google.common.truth.Truth.assertThat
import com.arclune.data.repository.LyricsRepositoryImpl
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.atomic.AtomicInteger

/**
 * Phase 1.4 follow-up coverage for the exact-ID provider gating fix.
 *
 * Lives outside the scoped Phase 1.4 commit because it exercises provider
 * pipeline code that is itself still uncommitted owner work; it runs green
 * in the worktree and pins the "garbage device ids never query lyrics APIs"
 * invariant:
 *  - null/foreign providers never reach the network;
 *  - genuine provider ids still resolve.
 */
@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class LyricsProviderIdentityHardeningTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val gson = Gson()

    private fun cannedClient(responseBody: String, requests: AtomicInteger): OkHttpClient =
        OkHttpClient.Builder()
            .addInterceptor { chain ->
                requests.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseBody.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

    private fun metadata(trackId: String?, provider: String?) = LyricsTrackMetadata.from(
        title = "Title",
        artist = "Artist",
        durationMs = 180000L,
        provider = provider,
        providerTrackId = trackId
    )

    @Test
    fun jioSaavnSearch_nullProvider_neverQueriesApi() = runTest {
        val requests = AtomicInteger()
        val provider = JioSaavnLyricsProvider(
            cannedClient("""{"lyrics":"wrong song lyrics"}""", requests),
            gson,
            testDispatcher
        )

        val result = provider.search(metadata("12345", null))

        assertThat(result).isEmpty()
        assertThat(requests.get()).isEqualTo(0)
    }

    @Test
    fun jioSaavnSearch_foreignProvider_neverQueriesApi() = runTest {
        val requests = AtomicInteger()
        val provider = JioSaavnLyricsProvider(
            cannedClient("""{"lyrics":"wrong song lyrics"}""", requests),
            gson,
            testDispatcher
        )

        val result = provider.search(metadata("12345", "jamendo"))

        assertThat(result).isEmpty()
        assertThat(requests.get()).isEqualTo(0)
    }

    @Test
    fun jioSaavnSearch_ownProvider_resolvesCandidate() = runTest {
        val requests = AtomicInteger()
        val provider = JioSaavnLyricsProvider(
            cannedClient("""{"lyrics":"line one\nline two"}""", requests),
            gson,
            testDispatcher
        )

        val result = provider.search(metadata("abc123", "jiosaavn"))

        assertThat(result).hasSize(1)
        assertThat(result.first().providerTrackId).isEqualTo("abc123")
        assertThat(requests.get()).isGreaterThan(0)
    }

    @Test
    fun jamendoSearch_nullProvider_neverQueriesApi() = runTest {
        val requests = AtomicInteger()
        val provider = JamendoLyricsProvider(
            cannedClient("""{"results":[{"id":"9","lyrics":"wrong song"}]}""", requests),
            gson,
            testDispatcher
        )

        val result = provider.search(metadata("42", null))

        assertThat(result).isEmpty()
        assertThat(requests.get()).isEqualTo(0)
    }

    @Test
    fun jamendoSearch_ownProvider_resolvesCandidate() = runTest {
        val requests = AtomicInteger()
        val provider = JamendoLyricsProvider(
            cannedClient("""{"results":[{"id":"42","lyrics":"right song"}]}""", requests),
            gson,
            testDispatcher
        )

        val result = provider.search(metadata("42", "jamendo"))

        assertThat(result).hasSize(1)
        assertThat(result.first().providerTrackId).isEqualTo("42")
    }

    private class CannedSyncLibProvider : LrcLibLyricsProvider() {
        override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
            listOf(
                LyricsCandidate(
                    providerId = "lrclib",
                    providerTrackId = "k1",
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    rawLyrics = "[00:10.00] Hello\n[00:20.00] World\n",
                    format = LyricsCandidateFormat.SYNCED_LINE
                )
            )
    }

    private class EmptyJioProvider : JioSaavnLyricsProvider() {
        override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
            emptyList()
    }

    private class EmptyJamendoProvider : JamendoLyricsProvider() {
        override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
            emptyList()
    }

    @Test
    fun setOffset_staleKey_neverMutatesDisplayedState() = runTest(testDispatcher) {
        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = CannedSyncLibProvider(),
            jioSaavnLyricsProvider = EmptyJioProvider(),
            jamendoLyricsProvider = EmptyJamendoProvider(),
            lyricsDao = null,
            gson = gson,
            ioDispatcher = testDispatcher
        )
        val state = repo.resolveLyrics(
            trackId = "K1-track",
            title = "Title",
            artist = "Artist",
            durationMs = 180000L
        )
        assertThat(state).isInstanceOf(LyricsState.Synced::class.java)

        // A stale persist (another track's key) records for later but cannot
        // rewrite the currently displayed track's offset.
        repo.setLyricsOffsetMs("OTHER-track", 99L)
        val displayed = repo.lyricsState.first()
        assertThat(displayed).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((displayed as LyricsState.Synced).offsetMs).isEqualTo(0L)

        // The current track's own key still applies.
        repo.setLyricsOffsetMs("K1-track", 50L)
        val updated = repo.lyricsState.first()
        assertThat((updated as LyricsState.Synced).offsetMs).isEqualTo(50L)
    }
}
