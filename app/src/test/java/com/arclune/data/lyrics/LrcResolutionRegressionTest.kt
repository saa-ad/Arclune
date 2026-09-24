package com.arclune.data.lyrics

import android.content.Context
import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.repository.LyricsRepositoryImpl
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito
import java.io.File

/**
 * Regression tests for real per-track LRC resolution:
 * - Test 1: Track A with SongA.lrc produces unique lyric A
 * - Test 2: Track B with SongB.lrc produces completely different lyric B
 * - Test 3: Track A -> Track B: A disappears and B becomes active
 * - Test 4: Track B -> Track C: Track C has no LRC -> empty lyrics
 * - Test 5: Track C -> Track A: Track A loads again correctly
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LrcResolutionRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var mockContext: Context
    private lateinit var lyricsDataSource: LyricsDataSource
    private lateinit var lyricsRepository: LyricsRepositoryImpl
    private val lrcParser = LrcParser()

    private lateinit var musicDir: File
    private lateinit var songAFile: File
    private lateinit var songBFile: File
    private lateinit var songCFile: File

    private val lyricAContent = "[00:01.00]UNIQUE_TRACK_A_LINE\n[00:05.00]TRACK_A_SECOND_LINE"
    private val lyricBContent = "[00:02.00]COMPLETELY_DIFFERENT_LYRIC_B\n[00:06.00]TRACK_B_CHORUS"

    @Before
    fun setUp() {
        mockContext = Mockito.mock(Context::class.java)
        lyricsDataSource = LyricsDataSource(mockContext, testDispatcher)
        // Simulate API 25 environment where direct filesystem sidecars are read
        lyricsDataSource.sdkIntProvider = { 25 }

        lyricsRepository = LyricsRepositoryImpl(lyricsDataSource, lrcParser)

        musicDir = tempFolder.newFolder("Music")
        songAFile = File(musicDir, "SongA.mp3").apply { writeBytes(ByteArray(100)) }
        songBFile = File(musicDir, "SongB.mp3").apply { writeBytes(ByteArray(100)) }
        songCFile = File(musicDir, "SongC.mp3").apply { writeBytes(ByteArray(100)) }

        // Create distinct sidecars for A and B, none for C
        File(musicDir, "SongA.lrc").writeText(lyricAContent)
        File(musicDir, "SongB.lrc").writeText(lyricBContent)
    }

    private fun createSong(file: File, id: String, title: String): Song {
        val mockUri = Mockito.mock(Uri::class.java)
        org.mockito.kotlin.whenever(mockUri.scheme).thenReturn("file")
        org.mockito.kotlin.whenever(mockUri.path).thenReturn(file.absolutePath)
        return Song(
            id = MediaId(id),
            title = title,
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = mockUri,
            displayName = file.name
        )
    }

    @Test
    fun test1_trackA_resolvesUniqueLyricA() = runTest(testDispatcher) {
        val songA = createSong(songAFile, "track_a", "SongA")
        val lyricsA = lyricsRepository.getLyrics(songA)

        assertThat(lyricsA).isNotEmpty()
        assertThat(lyricsA.map { it.text }).containsExactly("UNIQUE_TRACK_A_LINE", "TRACK_A_SECOND_LINE").inOrder()
    }

    @Test
    fun test2_trackB_resolvesCompletelyDifferentLyricB() = runTest(testDispatcher) {
        val songB = createSong(songBFile, "track_b", "SongB")
        val lyricsB = lyricsRepository.getLyrics(songB)

        assertThat(lyricsB).isNotEmpty()
        assertThat(lyricsB.map { it.text }).containsExactly("COMPLETELY_DIFFERENT_LYRIC_B", "TRACK_B_CHORUS").inOrder()
        assertThat(lyricsB.map { it.text }).doesNotContain("UNIQUE_TRACK_A_LINE")
    }

    @Test
    fun test3_trackAToTrackB_switchesCorrectlyWithoutStaleLyrics() = runTest(testDispatcher) {
        val songA = createSong(songAFile, "track_a", "SongA")
        val songB = createSong(songBFile, "track_b", "SongB")

        val lyricsA = lyricsRepository.getLyrics(songA)
        assertThat(lyricsA[0].text).isEqualTo("UNIQUE_TRACK_A_LINE")

        val lyricsB = lyricsRepository.getLyrics(songB)
        assertThat(lyricsB[0].text).isEqualTo("COMPLETELY_DIFFERENT_LYRIC_B")
        assertThat(lyricsB[0].text).isNotEqualTo(lyricsA[0].text)
    }

    @Test
    fun test4_trackBToTrackC_trackCWithoutLrc_returnsEmpty() = runTest(testDispatcher) {
        val songB = createSong(songBFile, "track_b", "SongB")
        val songC = createSong(songCFile, "track_c", "SongC")

        val lyricsB = lyricsRepository.getLyrics(songB)
        assertThat(lyricsB).isNotEmpty()

        val lyricsC = lyricsRepository.getLyrics(songC)
        assertThat(lyricsC).isEmpty()
    }

    @Test
    fun test5_trackCToTrackA_reloadsTrackACorrectly() = runTest(testDispatcher) {
        val songA = createSong(songAFile, "track_a", "SongA")
        val songC = createSong(songCFile, "track_c", "SongC")

        val lyricsC = lyricsRepository.getLyrics(songC)
        assertThat(lyricsC).isEmpty()

        val lyricsA = lyricsRepository.getLyrics(songA)
        assertThat(lyricsA).isNotEmpty()
        assertThat(lyricsA[0].text).isEqualTo("UNIQUE_TRACK_A_LINE")
    }

    @Test
    fun test6_exactBasenameAssociation_doesNotResolveUnrelatedLrcInSameDirectory() = runTest(testDispatcher) {
        val isolatedSongFile = File(musicDir, "IsolatedTrack.mp3").apply { writeBytes(ByteArray(100)) }
        // Create an unrelated LRC file in the same directory
        File(musicDir, "UnrelatedTrack.lrc").writeText("[00:01.00]UNRELATED_LYRICS")

        val isolatedSong = createSong(isolatedSongFile, "isolated_track", "IsolatedTrack")
        val lyrics = lyricsRepository.getLyrics(isolatedSong)

        // Must NOT match UnrelatedTrack.lrc or SongA.lrc or SongB.lrc
        assertThat(lyrics).isEmpty()
    }

    @Test
    fun test7_testFixture_neverReturnedAsUniversalFallback() = runTest(testDispatcher) {
        // Place a test sync LRC in the directory with a generic/fixture name
        File(musicDir, "test_sync.lrc").writeText("[00:00.00] ARCLUNE synchronization test begins\n[00:05.00] Test line")
        val newTrackFile = File(musicDir, "BrandNewTrack.mp3").apply { writeBytes(ByteArray(100)) }

        val newSong = createSong(newTrackFile, "brand_new", "BrandNewTrack")
        val lyrics = lyricsRepository.getLyrics(newSong)

        // Must be empty; never fallback to test_sync.lrc
        assertThat(lyrics).isEmpty()
        assertThat(lyrics.map { it.text }).doesNotContain("ARCLUNE synchronization test begins")
    }

    @Test
    fun test8_explicitUri_isTrackSpecific_andDoesNotContaminateOtherTracks() = runTest(testDispatcher) {
        val explicitUri = Mockito.mock(Uri::class.java)
        org.mockito.kotlin.whenever(explicitUri.scheme).thenReturn("content")
        org.mockito.kotlin.whenever(explicitUri.toString()).thenReturn("content://media/external/file/9999")

        val mockContentResolver = Mockito.mock(android.content.ContentResolver::class.java)
        org.mockito.kotlin.whenever(mockContext.contentResolver).thenReturn(mockContentResolver)
        org.mockito.kotlin.whenever(mockContentResolver.openInputStream(explicitUri)).thenReturn(
            "[00:01.00]EXPLICIT_CUSTOM_LYRIC".byteInputStream()
        )

        val songWithExplicit = Song(
            id = MediaId("song_explicit"),
            title = "ExplicitSong",
            artist = "Artist",
            album = "Album",
            durationMs = 120_000L,
            source = SongSource.DEVICE,
            uri = Mockito.mock(Uri::class.java),
            lyricsUri = explicitUri
        )

        val songWithoutExplicit = createSong(songCFile, "song_no_explicit", "SongC")

        val lyricsExplicit = lyricsRepository.getLyrics(songWithExplicit)
        assertThat(lyricsExplicit).hasSize(1)
        assertThat(lyricsExplicit[0].text).isEqualTo("EXPLICIT_CUSTOM_LYRIC")

        val lyricsNoExplicit = lyricsRepository.getLyrics(songWithoutExplicit)
        assertThat(lyricsNoExplicit).isEmpty()
    }
}
