package com.arclune.phase11

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.model.MediaId
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.lyrics.LrcParser
import com.arclune.data.lyrics.LyricsJsonParser
import com.arclune.data.repository.LyricsRepositoryImpl
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.SetPlaylistCoverUseCase
import com.arclune.ui.library.LibraryViewModel
import com.arclune.ui.library.SongSortOption
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Phase 1.1 (Threading & ANR hardening) regression tests.
 *
 * The hardening pass moves file I/O, parsing, and O(n²)/sort work off the
 * Main thread without changing observable behavior. These tests pin the
 * behavior side of that contract for the touched pure functions and the two
 * refactored suspend paths (cover copy, lyrics parse) so a dispatcher or
 * restructuring mistake fails loudly here instead of in production.
 */
@RunWith(RobolectricTestRunner::class)
class ThreadingHardeningRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun song(
        id: String,
        title: String,
        artist: String,
        source: SongSource = SongSource.DEVICE
    ): Song = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = "Album",
        durationMs = 180_000L,
        source = source,
        uri = Uri.parse("file:///music/$id.mp3")
    )

    @Test
    fun deduplicateLibrarySongs_mergesDeviceAndDownloadRepresentatives() {
        val device = song("device_1", "Barsaat (Official Video)", "Artist")
        val download = song("download_7", "Barsaat", "Artist", SongSource.ARCLUNE_DOWNLOAD)
        val other = song("device_2", "Unrelated Track", "Someone Else")

        val result = DownloadedMediaDataSource.deduplicateLibrarySongs(listOf(device, download, other))

        // Duplicates collapse, preferring the download representative; unrelated stays.
        assertThat(result).hasSize(2)
        assertThat(result.map { it.id.value }).containsExactly("download_7", "device_2")
    }

    @Test
    fun sortSongs_ordersByEveryOption() {
        val songs = listOf(
            song("1", "Charlie", "Bravo").copy(durationMs = 100L, dateAdded = 3L),
            song("2", "alpha", "Charlie").copy(durationMs = 300L, dateAdded = 1L),
            song("3", "Bravo", "alpha").copy(durationMs = 200L, dateAdded = 2L)
        )

        assertThat(
            LibraryViewModel.sortSongs(songs, SongSortOption.TITLE).map { it.title }
        ).containsExactly("alpha", "Bravo", "Charlie").inOrder()

        assertThat(
            LibraryViewModel.sortSongs(songs, SongSortOption.DURATION).map { it.id.value }
        ).containsExactly("2", "3", "1").inOrder()

        assertThat(
            LibraryViewModel.sortSongs(songs, SongSortOption.DATE_ADDED).map { it.id.value }
        ).containsExactly("1", "3", "2").inOrder()
    }

    @Test
    fun setPlaylistCoverUseCase_copiesBytesAndRecordsPath_fromAnyCallerThread() = runTest {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val source = tempFolder.newFile("cover_src.jpg").apply { writeBytes(ByteArray(8192) { it.toByte() }) }
        var recordedPath: String? = null
        val musicRepository = mock<MusicRepository> {
            onBlocking { updatePlaylistCover(any(), any()) }.thenAnswer {
                recordedPath = it.getArgument(1)
                Unit
            }
        }

        // Called from the test (Main) dispatcher on purpose: the use case must
        // self-dispatch to IO, so the caller thread must never matter.
        val useCase = SetPlaylistCoverUseCase(context, musicRepository)
        val result = useCase(42L, Uri.fromFile(source))

        assertThat(result).isNotNull()
        assertThat(recordedPath).isEqualTo(result)
        val target = File(result!!)
        assertThat(target.exists()).isTrue()
        assertThat(target.readBytes()).isEqualTo(source.readBytes())
    }

    @Test
    fun getLyrics_parsesLrcSidecar_afterIoConfinement() = runTest {
        val lrc = "[00:10.00] First line\n[00:20.00] Second line\n"
        val repo = LyricsRepositoryImpl(
            lrcContentProvider = { lrc },
            jsonContentProvider = { null },
            lrcParser = LrcParser(),
            jsonParser = LyricsJsonParser()
        )

        val lines = repo.getLyrics(song("device_9", "Title", "Artist"))

        assertThat(lines).hasSize(2)
        assertThat(lines[0].timestampMs).isEqualTo(10_000L)
        assertThat(lines[0].text).isEqualTo("First line")
        assertThat(lines[1].timestampMs).isEqualTo(20_000L)

        // Second call serves the in-memory cache with identical content.
        assertThat(repo.getLyrics(song("device_9", "Title", "Artist"))).isEqualTo(lines)
    }
}
