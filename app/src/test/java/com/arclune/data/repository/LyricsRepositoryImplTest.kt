package com.arclune.data.repository

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.lyrics.LrcParser
import com.arclune.data.lyrics.LyricsJsonParser
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito

/**
 * Unit tests for [LyricsRepositoryImpl].
 *
 * Uses the internal test constructor that accepts a [suspend (Song) -> String?] lambda
 * to control file-read behaviour without any Android or filesystem dependency.
 * The real [LrcParser] is used end-to-end to verify correct parsing integration.
 */
class LyricsRepositoryImplTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private val song = Song(
        id = MediaId("song_1"),
        title = "Test Song",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    /** Builds a repository with a fixed content string (or null for "not found"). */
    private fun repoWith(content: String?): LyricsRepositoryImpl {
        return LyricsRepositoryImpl(
            contentProvider = { content },
            lrcParser = LrcParser()
        )
    }

    /** Builds a repository whose content provider always throws. */
    private fun repoThatThrows(): LyricsRepositoryImpl {
        return LyricsRepositoryImpl(
            contentProvider = { throw RuntimeException("Simulated I/O failure") },
            lrcParser = LrcParser()
        )
    }

    // ── Lyrics found ──────────────────────────────────────────────────────────

    @Test
    fun getLyrics_whenLrcFound_returnsParsedLines() = runTest {
        val repo = repoWith("[00:01.00]Line one\n[00:02.00]Line two")

        val result = repo.getLyrics(song)

        assertThat(result).hasSize(2)
        assertThat(result[0].text).isEqualTo("Line one")
        assertThat(result[0].timestampMs).isEqualTo(1_000L)
        assertThat(result[1].text).isEqualTo("Line two")
        assertThat(result[1].timestampMs).isEqualTo(2_000L)
    }

    @Test
    fun getLyrics_whenJsonSidecarPresent_prioritizesJsonOverLrc() = runTest {
        val jsonContent = """
            {
              "title": "Test Song",
              "lines": [
                {
                  "text": "Word line",
                  "startMs": 1000,
                  "words": [{ "text": "Word", "startMs": 1000, "endMs": 1500 }]
                }
              ]
            }
        """.trimIndent()
        val repo = LyricsRepositoryImpl(
            lrcContentProvider = { "[00:01.00]Lrc line" },
            jsonContentProvider = { jsonContent },
            lrcParser = LrcParser(),
            jsonParser = LyricsJsonParser()
        )

        val result = repo.getLyrics(song)

        assertThat(result).hasSize(1)
        assertThat(result[0].text).isEqualTo("Word line")
        assertThat(result[0].words).hasSize(1)
        assertThat(result[0].words[0].text).isEqualTo("Word")
    }

    @Test
    fun getLyrics_whenLrcHasMetadataAndBlanks_filtersCorrectly() = runTest {
        val repo = repoWith("""
            [ar:Artist]
            [ti:Title]

            [00:05.00]Real lyric
        """.trimIndent())

        val result = repo.getLyrics(song)
        assertThat(result).hasSize(1)
        assertThat(result[0].text).isEqualTo("Real lyric")
    }

    // ── Lyrics missing ────────────────────────────────────────────────────────

    @Test
    fun getLyrics_whenNoLrcFound_returnsEmptyList() = runTest {
        val repo = repoWith(null)

        val result = repo.getLyrics(song)
        assertThat(result).isEmpty()
    }

    // ── Malformed lyrics ──────────────────────────────────────────────────────

    @Test
    fun getLyrics_whenEntireFileIsMalformed_returnsEmptyList() = runTest {
        val repo = repoWith("This is not a valid LRC file whatsoever")

        val result = repo.getLyrics(song)
        assertThat(result).isEmpty()
    }

    @Test
    fun getLyrics_whenLrcHasMixedValidAndMalformed_returnsOnlyValidLines() = runTest {
        val repo = repoWith("""
            broken line here
            [00:01.00]Good line
            another broken line
            [00:02.00]Also good
        """.trimIndent())

        val result = repo.getLyrics(song)
        assertThat(result).hasSize(2)
        assertThat(result[0].text).isEqualTo("Good line")
        assertThat(result[1].text).isEqualTo("Also good")
    }

    // ── I/O failure ───────────────────────────────────────────────────────────

    @Test
    fun getLyrics_whenContentProviderThrowsException_propagatesException() = runTest {
        val repo = repoThatThrows()

        var threw = false
        try {
            repo.getLyrics(song)
        } catch (_: Exception) {
            threw = true
        }
        // Repository propagates I/O exceptions so the ViewModel can show Error state
        assertThat(threw).isTrue()
    }

    // ── Caching ───────────────────────────────────────────────────────────────

    @Test
    fun getLyrics_secondCallForSameSong_usesCache() = runTest {
        var callCount = 0
        val repo = LyricsRepositoryImpl(
            contentProvider = { callCount++; "[00:01.00]Cached line" },
            lrcParser = LrcParser()
        )

        repo.getLyrics(song)
        repo.getLyrics(song)

        assertThat(callCount).isEqualTo(1)
    }

    @Test
    fun getLyrics_differentSongs_eachReadFromContentProvider() = runTest {
        val song2 = song.copy(id = MediaId("song_2"))
        var callCount = 0
        val repo = LyricsRepositoryImpl(
            contentProvider = { callCount++; "[00:01.00]Some lyric" },
            lrcParser = LrcParser()
        )

        repo.getLyrics(song)
        repo.getLyrics(song2)

        assertThat(callCount).isEqualTo(2)
    }

    // ── Offset persistence ────────────────────────────────────────────────────

    @Test
    fun getLyricsOffsetMs_defaultsToZero() = runTest {
        val repo = repoWith(null)
        assertThat(repo.getLyricsOffsetMs("song_1")).isEqualTo(0L)
    }

    @Test
    fun setAndGetLyricsOffsetMs_roundtripsCorrectly() = runTest {
        val repo = repoWith(null)
        repo.setLyricsOffsetMs("song_1", 750L)
        assertThat(repo.getLyricsOffsetMs("song_1")).isEqualTo(750L)
    }

    @Test
    fun setLyricsOffsetMs_differentSongs_areIndependent() = runTest {
        val repo = repoWith(null)
        repo.setLyricsOffsetMs("song_1", 100L)
        repo.setLyricsOffsetMs("song_2", 200L)

        assertThat(repo.getLyricsOffsetMs("song_1")).isEqualTo(100L)
        assertThat(repo.getLyricsOffsetMs("song_2")).isEqualTo(200L)
    }
}
