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
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.ArgumentMatchers.eq
import org.mockito.Mockito
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.whenever
import java.io.ByteArrayInputStream

/**
 * JVM tests for [LyricsDataSource] scoped-storage compliant discovery.
 *
 * Mocks ContentResolver / Cursor to verify:
 * 1. Explicit Song.lyricsUri
 * 2. Matching MediaStore .lrc found
 * 3. Matching .lrc not found
 * 4. ContentResolver read success
 * 5. ContentResolver read failure
 * 6. Incorrect/non-matching filename
 * 7. Relative-path matching where applicable
 */
class LyricsDataSourceTest {

    private lateinit var mockContext: Context
    private lateinit var mockContentResolver: ContentResolver
    private lateinit var mockCursor: Cursor
private lateinit var mockFilesCursor: Cursor
    private lateinit var mockAudioCursor: Cursor
    private lateinit var dataSource: LyricsDataSource
    private lateinit var dummySongUri: Uri
    private lateinit var dummyLyricsUri: Uri
    private lateinit var dummyLrcContentUri: Uri
    private lateinit var dummyFilesBaseUri: Uri

    private val lrcContent = "[00:01.00]Hello\n[00:02.00]World"

    @Before
    fun setUp() {
        mockContext = Mockito.mock(Context::class.java)
        mockContentResolver = Mockito.mock(ContentResolver::class.java)
        mockCursor = Mockito.mock(Cursor::class.java)
        mockFilesCursor = Mockito.mock(Cursor::class.java)
        mockAudioCursor = Mockito.mock(Cursor::class.java)
        whenever(mockContext.contentResolver).thenReturn(mockContentResolver)

        // Initialize URIs in setup to avoid JVM/Android URI parsing issues
        dummySongUri = Mockito.mock(Uri::class.java)
        dummyLyricsUri = Mockito.mock(Uri::class.java)
        dummyLrcContentUri = Mockito.mock(Uri::class.java)
        dummyFilesBaseUri = Mockito.mock(Uri::class.java)

        // Make the mock song URI appear as a MediaStore audio URI
        whenever(dummySongUri.scheme).thenReturn("content")
        whenever(dummySongUri.authority).thenReturn("media")
        whenever(dummySongUri.path).thenReturn("/external/audio/media/123")

        // Provide deterministic base-files Uri and builder for tests
        dataSource = LyricsDataSource(mockContext, kotlinx.coroutines.Dispatchers.Unconfined)
        dataSource.filesUriProvider = { dummyFilesBaseUri }
        dataSource.contentUriBuilder = { _, _ -> dummyLrcContentUri }
        dataSource.sdkIntProvider = { android.os.Build.VERSION_CODES.Q }

        // Default: mock song.uri query to return audio display info
        whenever(mockContentResolver.query(eq(dummySongUri), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenReturn(mockAudioCursor)
        whenever(mockAudioCursor.moveToFirst()).thenReturn(true)
        whenever(mockAudioCursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(mockAudioCursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)).thenReturn(1)
        whenever(mockAudioCursor.getString(0)).thenReturn("track.mp3")
        whenever(mockAudioCursor.getString(1)).thenReturn("Music/Artist/Album/")
    }

    private fun makeSong(
        lyricsUri: Uri? = null,
        uri: Uri = dummySongUri
    ) = Song(
        id = MediaId("1"),
        title = "Track",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = uri,
        lyricsUri = lyricsUri
    )

    // ── 1. Explicit Song.lyricsUri ────────────────────────────────────────────

    @Test
    fun explicitLyricsUri_openInputStreamSuccess_returnsContent() = runTest {
        val song = makeSong(lyricsUri = dummyLyricsUri)
        whenever(mockContentResolver.openInputStream(dummyLyricsUri))
            .thenReturn(ByteArrayInputStream(lrcContent.toByteArray(Charsets.UTF_8)))

        val result = dataSource.readLrcContent(song)

        assertThat(result).isEqualTo(lrcContent)
        Mockito.verify(mockContentResolver).openInputStream(dummyLyricsUri)
        // Must NOT query MediaStore.Files when lyricsUri is present
        Mockito.verify(mockContentResolver, Mockito.never())
            .query(anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
    }

    @Test
    fun explicitLyricsUri_openInputStreamNull_returnsNull() = runTest {
        val song = makeSong(lyricsUri = dummyLyricsUri)
        whenever(mockContentResolver.openInputStream(dummyLyricsUri)).thenReturn(null)

        val result = dataSource.readLrcContent(song)

        assertThat(result).isNull()
    }

    @Test
    fun explicitLyricsUri_openThrows_returnsNull() = runTest {
        val song = makeSong(lyricsUri = dummyLyricsUri)
        whenever(mockContentResolver.openInputStream(dummyLyricsUri))
            .thenThrow(RuntimeException("I/O error"))

        val result = dataSource.readLrcContent(song)

        assertThat(result).isNull()
    }

    // ── 2. Matching MediaStore .lrc found ─────────────────────────────────────

    @Test
    fun sidecar_matchingLrcFound_returnsContent() = runTest {
        val song = makeSong()
        // Files query returns cursor with ID 123
        whenever(mockContentResolver.query(
            eq(dummyFilesBaseUri),
            any(),
            anyString(),
            any(),
            anyOrNull()
        )).thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(true)
        whenever(mockFilesCursor.getColumnIndex(MediaStore.MediaColumns._ID)).thenReturn(0)
        whenever(mockFilesCursor.getLong(0)).thenReturn(123L)
        whenever(mockFilesCursor.close()).then {}

        // Simulate auto-close via use{} — mock use by stubbing query close
        // openInputStream on discovered uri returns content
        whenever(mockContentResolver.openInputStream(dummyLrcContentUri))
            .thenReturn(ByteArrayInputStream(lrcContent.toByteArray(Charsets.UTF_8)))

        val result = dataSource.readLrcContent(song)

        assertThat(result).isEqualTo(lrcContent)
        // Verify query used correct lrc name = song base + .lrc
        Mockito.verify(mockContentResolver).query(
            eq(dummyFilesBaseUri),
            any(),
            eq("${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"),
            eq(arrayOf("track.lrc", "Music/Artist/Album/")),
            anyOrNull()
        )
    }

    @Test
    fun sidecar_matchingLrcFound_withRelativePathScoping_success() = runTest {
        // Custom song with different relative path
        val song = makeSong(uri = dummySongUri)
        // Override the default audio cursor for this test
        whenever(mockAudioCursor.getString(0)).thenReturn("track.flac")
        whenever(mockAudioCursor.getString(1)).thenReturn("Music/A/Album1/")

        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(true)
        whenever(mockFilesCursor.getColumnIndex(MediaStore.MediaColumns._ID)).thenReturn(0)
        whenever(mockFilesCursor.getLong(0)).thenReturn(999L)
        whenever(mockContentResolver.openInputStream(dummyLrcContentUri))
            .thenReturn(ByteArrayInputStream(lrcContent.toByteArray()))

        val result = dataSource.readLrcContent(song)
        assertThat(result).isEqualTo(lrcContent)
        Mockito.verify(mockContentResolver).query(
            eq(dummyFilesBaseUri), any(),
            eq("${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"),
            eq(arrayOf("track.lrc", "Music/A/Album1/")),
            anyOrNull()
        )
    }

    // ── 3. Matching .lrc not found ────────────────────────────────────────────

    @Test
    fun sidecar_noMatchingLrc_returnsNull() = runTest {
        val song = makeSong()
        // Files query returns empty cursor
        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(false)

        val result = dataSource.readLrcContent(song)

        assertThat(result).isNull()
        // openInputStream must not be called for lrc when not found
        Mockito.verify(mockContentResolver, Mockito.never()).openInputStream(dummyLrcContentUri)
    }

    @Test
    fun sidecar_filesQueryReturnsNull_returnsNull() = runTest {
        val song = makeSong()
        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(null)

        val result = dataSource.readLrcContent(song)
        assertThat(result).isNull()
    }

    // ── 4 & 5. ContentResolver read success/failure after discovery ───────────

    @Test
    fun sidecar_readSuccess_returnsContent() = runTest {
        val song = makeSong()
        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(true)
        whenever(mockFilesCursor.getColumnIndex(MediaStore.MediaColumns._ID)).thenReturn(0)
        whenever(mockFilesCursor.getLong(0)).thenReturn(1L)
        whenever(mockContentResolver.openInputStream(dummyLrcContentUri))
            .thenReturn(ByteArrayInputStream("lyrics".toByteArray()))

        assertThat(dataSource.readLrcContent(song)).isEqualTo("lyrics")
    }

    @Test
    fun sidecar_readThrows_returnsNull() = runTest {
        val song = makeSong()
        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(true)
        whenever(mockFilesCursor.getColumnIndex(MediaStore.MediaColumns._ID)).thenReturn(0)
        whenever(mockFilesCursor.getLong(0)).thenReturn(1L)
        whenever(mockContentResolver.openInputStream(dummyLrcContentUri))
            .thenThrow(RuntimeException("read fail"))

        assertThat(dataSource.readLrcContent(song)).isNull()
    }

    @Test
    fun sidecar_openInputStreamReturnsNull_returnsNull() = runTest {
        val song = makeSong()
        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(true)
        whenever(mockFilesCursor.getColumnIndex(MediaStore.MediaColumns._ID)).thenReturn(0)
        whenever(mockFilesCursor.getLong(0)).thenReturn(1L)
        whenever(mockContentResolver.openInputStream(dummyLrcContentUri)).thenReturn(null)

        assertThat(dataSource.readLrcContent(song)).isNull()
    }

    // ── 6. Incorrect/non-matching filename ────────────────────────────────────

    @Test
    fun sidecar_incorrectFilename_doesNotMatch() = runTest {
        // Song is "songA.mp3" but we ensure query is for "songA.lrc" exactly,
        // not "songB.lrc" or partial. Simulate no match.
        val song = makeSong()
        // Override audio cursor for this test
        whenever(mockAudioCursor.getString(0)).thenReturn("songA.mp3")
        whenever(mockAudioCursor.getString(1)).thenReturn("Music/Test/")
        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(false)

        val result = dataSource.readLrcContent(song)

        assertThat(result).isNull()
        // Verify exact filename derived (strip extension, add .lrc)
        Mockito.verify(mockContentResolver).query(
            eq(dummyFilesBaseUri), any(), anyString(),
            eq(arrayOf("songA.lrc", "Music/Test/")),
            anyOrNull()
        )
    }

    @Test
    fun sidecar_displayNameWithMultipleDots_derivesCorrectly() = runTest {
        val song = makeSong()
        // Override audio cursor for this test
        whenever(mockAudioCursor.getString(0)).thenReturn("my.favorite.song.flac")
        whenever(mockAudioCursor.getString(1)).thenReturn("Music/Test/")
        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(true)
        whenever(mockFilesCursor.getColumnIndex(MediaStore.MediaColumns._ID)).thenReturn(0)
        whenever(mockFilesCursor.getLong(0)).thenReturn(1L)
        whenever(mockContentResolver.openInputStream(dummyLrcContentUri))
            .thenReturn(ByteArrayInputStream(lrcContent.toByteArray()))

        val result = dataSource.readLrcContent(song)
        assertThat(result).isEqualTo(lrcContent)
        Mockito.verify(mockContentResolver).query(
            eq(dummyFilesBaseUri), any(), anyString(),
            eq(arrayOf("my.favorite.song.lrc", "Music/Test/")),
            anyOrNull()
        )
    }

    @Test
    fun sidecar_displayNameWithoutExtension_derivesLrc() = runTest {
        val song = makeSong()
        // Override audio cursor for this test
        whenever(mockAudioCursor.getString(0)).thenReturn("audiofile")
        whenever(mockAudioCursor.getString(1)).thenReturn("Music/Test/")
        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(true)
        whenever(mockFilesCursor.getColumnIndex(MediaStore.MediaColumns._ID)).thenReturn(0)
        whenever(mockFilesCursor.getLong(0)).thenReturn(1L)
        whenever(mockContentResolver.openInputStream(dummyLrcContentUri))
            .thenReturn(ByteArrayInputStream(lrcContent.toByteArray()))

        val result = dataSource.readLrcContent(song)
        assertThat(result).isEqualTo(lrcContent)
        Mockito.verify(mockContentResolver).query(
            eq(dummyFilesBaseUri), any(), anyString(),
            eq(arrayOf("audiofile.lrc", "Music/Test/")),
            anyOrNull()
        )
    }

    // ── 7. Relative-path matching where applicable ────────────────────────────

    @Test
    fun relativePath_null_fallsBackToDisplayNameOnlyQuery() = runTest {
        val song = makeSong()
        // Override audio cursor to return null relative path
        whenever(mockAudioCursor.getString(0)).thenReturn("song.mp3")
        whenever(mockAudioCursor.getString(1)).thenReturn(null)
        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(true)
        whenever(mockFilesCursor.getColumnIndex(MediaStore.MediaColumns._ID)).thenReturn(0)
        whenever(mockFilesCursor.getLong(0)).thenReturn(1L)
        whenever(mockContentResolver.openInputStream(dummyLrcContentUri))
            .thenReturn(ByteArrayInputStream(lrcContent.toByteArray()))

        val result = dataSource.readLrcContent(song)
        assertThat(result).isEqualTo(lrcContent)
        // When relativePath is null, selection should be DISPLAY_NAME only
        Mockito.verify(mockContentResolver).query(
            eq(dummyFilesBaseUri), any(),
            eq("${MediaStore.MediaColumns.DISPLAY_NAME}=?"),
            eq(arrayOf("song.lrc")),
            anyOrNull()
        )
    }

    @Test
    fun relativePath_blank_fallsBackToDisplayNameOnlyQuery() = runTest {
        val song = makeSong()
        // Override audio cursor to return blank relative path
        whenever(mockAudioCursor.getString(0)).thenReturn("song.mp3")
        whenever(mockAudioCursor.getString(1)).thenReturn("   ")
        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(true)
        whenever(mockFilesCursor.getColumnIndex(MediaStore.MediaColumns._ID)).thenReturn(0)
        whenever(mockFilesCursor.getLong(0)).thenReturn(1L)
        whenever(mockContentResolver.openInputStream(dummyLrcContentUri))
            .thenReturn(ByteArrayInputStream(lrcContent.toByteArray()))

        val result = dataSource.readLrcContent(song)
        assertThat(result).isEqualTo(lrcContent)
        Mockito.verify(mockContentResolver).query(
            eq(dummyFilesBaseUri), any(),
            eq("${MediaStore.MediaColumns.DISPLAY_NAME}=?"),
            eq(arrayOf("song.lrc")),
            anyOrNull()
        )
    }

    @Test
    fun relativePath_mismatch_returnsNull_doesNotFallbackToGlobal() = runTest {
        // When relativePath is set, a mismatch in same directory should NOT fallback
        // to a global display-name-only search (prevents cross-directory false positives)
        val song = makeSong()
        whenever(mockAudioCursor.getString(0)).thenReturn("song.mp3")
        whenever(mockAudioCursor.getString(1)).thenReturn("Music/AlbumA/")
        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(false)

        val result = dataSource.readLrcContent(song)
        assertThat(result).isNull()
        // Should have queried with relativePath, not without
        Mockito.verify(mockContentResolver).query(
            eq(dummyFilesBaseUri), any(),
            eq("${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"),
            eq(arrayOf("song.lrc", "Music/AlbumA/")),
            anyOrNull()
        )
        // Ensure no second query with display-name-only fallback
        Mockito.verify(mockContentResolver, Mockito.times(1))
            .query(anyOrNull(), anyOrNull(), anyString(), anyOrNull(), anyOrNull())
    }

    // ── Edge: Song.displayName not cached -> fallback query on song.uri ───────

    @Test
    fun resolveViaSongUri_whenDisplayNameNotCached_queriesSongUri() = runTest {
        val song = makeSong(uri = dummySongUri)
        // First query: resolve audio display info via song.uri
        val audioCursor = Mockito.mock(Cursor::class.java)
        whenever(mockContentResolver.query(eq(dummySongUri), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenReturn(audioCursor)
        whenever(audioCursor.moveToFirst()).thenReturn(true)
        whenever(audioCursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(audioCursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)).thenReturn(1)
        whenever(audioCursor.getString(0)).thenReturn("fallback.mp3")
        whenever(audioCursor.getString(1)).thenReturn("Music/Fallback/")

        // Second query: Files lookup
        whenever(mockContentResolver.query(eq(dummyFilesBaseUri), any(), anyString(), any(), anyOrNull()))
            .thenReturn(mockFilesCursor)
        whenever(mockFilesCursor.moveToFirst()).thenReturn(true)
        whenever(mockFilesCursor.getColumnIndex(MediaStore.MediaColumns._ID)).thenReturn(0)
        whenever(mockFilesCursor.getLong(0)).thenReturn(1L)
        whenever(mockContentResolver.openInputStream(dummyLrcContentUri))
            .thenReturn(ByteArrayInputStream(lrcContent.toByteArray()))

        val result = dataSource.readLrcContent(song)
        assertThat(result).isEqualTo(lrcContent)
        Mockito.verify(mockContentResolver).query(eq(dummySongUri), any(), anyOrNull(), anyOrNull(), anyOrNull())
        Mockito.verify(mockContentResolver).query(
            eq(dummyFilesBaseUri), any(),
            eq("${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"),
            eq(arrayOf("fallback.lrc", "Music/Fallback/")),
            anyOrNull()
        )
    }

    @Test
    fun resolveViaSongUri_whenAudioCursorNull_returnsNull() = runTest {
        val song = makeSong(uri = dummySongUri)
        whenever(mockContentResolver.query(eq(dummySongUri), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenReturn(null)

        val result = dataSource.readLrcContent(song)
        assertThat(result).isNull()
    }

    @Test
    fun displayNameNull_returnsNullImmediately() = runTest {
        val song = makeSong(uri = dummySongUri)
        // displayName null + no cache => will query song.uri, which we make return blank
        whenever(mockContentResolver.query(eq(dummySongUri), any(), anyOrNull(), anyOrNull(), anyOrNull()))
            .thenReturn(null)

        val result = dataSource.readLrcContent(song)
        assertThat(result).isNull()
    }

    @Test
    fun displayNameBlank_returnsNull() = runTest {
        val song = makeSong()
        // Override audio cursor to return blank display name
        whenever(mockAudioCursor.getString(0)).thenReturn("   ")
        // Even with non-null displayName, blank check triggers null
        val result = dataSource.readLrcContent(song)
        assertThat(result).isNull()
    }
}
