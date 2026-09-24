package com.arclune.data.lyrics

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.MediaStore
import com.arclune.core.model.MediaId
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
import org.mockito.ArgumentCaptor
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.io.File

/**
 * Regression test verifying strict API version guarding:
 * - On API 25 (Android 7.1.2), RELATIVE_PATH must NEVER be passed to ContentResolver queries.
 * - On API 25, DATA column is queried instead to locate the sidecar file on the filesystem.
 * - On API 29+ (Android 10+), RELATIVE_PATH is queried for scoped storage.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Api25MediaStoreRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var mockContext: Context
    private lateinit var mockContentResolver: ContentResolver
    private lateinit var mockCursor: Cursor
    private lateinit var lyricsDataSource: LyricsDataSource

    private lateinit var musicDir: File
    private lateinit var mp3File: File
    private lateinit var lrcFile: File
    private lateinit var songUri: Uri

    @Before
    fun setUp() {
        mockContext = Mockito.mock(Context::class.java)
        mockContentResolver = Mockito.mock(ContentResolver::class.java)
        mockCursor = Mockito.mock(Cursor::class.java)
        whenever(mockContext.contentResolver).thenReturn(mockContentResolver)

        musicDir = tempFolder.newFolder("Music")
        mp3File = File(musicDir, "TestSong.mp3").apply { writeBytes(ByteArray(100)) }
        lrcFile = File(musicDir, "TestSong.lrc").apply { writeText("[00:01.00]Api 25 lyrics text") }

        songUri = Mockito.mock(Uri::class.java)
        whenever(songUri.scheme).thenReturn("content")
        whenever(songUri.authority).thenReturn("media")
        whenever(songUri.path).thenReturn("/external/audio/media/555")

        val dummyFilesBaseUri = Mockito.mock(Uri::class.java)
        val dummyLrcContentUri = Mockito.mock(Uri::class.java)

        lyricsDataSource = LyricsDataSource(mockContext, testDispatcher)
        lyricsDataSource.filesUriProvider = { dummyFilesBaseUri }
        lyricsDataSource.contentUriBuilder = { _, _ -> dummyLrcContentUri }
    }

    @Test
    fun api25_neverQueriesRelativePath_andResolvesViaDataColumn() = runTest(testDispatcher) {
        // Enforce API 25 environment (e.g. Samsung SM-T285)
        lyricsDataSource.sdkIntProvider = { 25 }

        // Mock cursor returning real filesystem DATA path
        whenever(mockContentResolver.query(eq(songUri), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenReturn(mockCursor)
        whenever(mockCursor.moveToFirst()).thenReturn(true)
        @Suppress("DEPRECATION")
        whenever(mockCursor.getColumnIndex(MediaStore.Audio.Media.DATA)).thenReturn(0)
        whenever(mockCursor.getString(0)).thenReturn(mp3File.absolutePath)

        val song = Song(
            id = MediaId("555"),
            title = "TestSong",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = songUri,
            displayName = "TestSong.mp3"
        )

        val result = lyricsDataSource.readLrcContent(song)

        // Must successfully resolve and read the sidecar LRC from filesystem
        assertThat(result).isEqualTo("[00:01.00]Api 25 lyrics text")

        // Capture all projection arguments passed to ContentResolver.query
        val projectionCaptor = ArgumentCaptor.forClass(Array<String>::class.java)
        verify(mockContentResolver).query(eq(songUri), projectionCaptor.capture(), anyOrNull(), anyOrNull(), anyOrNull())

        val queriedColumns = projectionCaptor.value.toList()
        // VERIFY: RELATIVE_PATH was NEVER queried!
        assertThat(queriedColumns).doesNotContain("relative_path")
        @Suppress("DEPRECATION")
        assertThat(queriedColumns).contains(MediaStore.Audio.Media.DATA)
    }

    @Test
    fun api29_queriesRelativePathForScopedStorage() = runTest(testDispatcher) {
        // Enforce API 29+ environment
        lyricsDataSource.sdkIntProvider = { 29 }

        whenever(mockContentResolver.query(eq(songUri), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenReturn(mockCursor)
        whenever(mockCursor.moveToFirst()).thenReturn(true)
        whenever(mockCursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(mockCursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)).thenReturn(1)
        whenever(mockCursor.getString(0)).thenReturn("TestSong.mp3")
        whenever(mockCursor.getString(1)).thenReturn("Music/")

        val song = Song(
            id = MediaId("555"),
            title = "TestSong",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = songUri,
            displayName = "TestSong.mp3"
        )

        lyricsDataSource.readLrcContent(song)

        val projectionCaptor = ArgumentCaptor.forClass(Array<String>::class.java)
        verify(mockContentResolver, atLeastOnce()).query(eq(songUri), projectionCaptor.capture(), anyOrNull(), anyOrNull(), anyOrNull())

        val queriedColumns = projectionCaptor.allValues.first().toList()
        // VERIFY: RELATIVE_PATH was queried on API 29+
        assertThat(queriedColumns).contains(MediaStore.MediaColumns.RELATIVE_PATH)
        assertThat(queriedColumns).contains(MediaStore.MediaColumns.DISPLAY_NAME)
    }
}
