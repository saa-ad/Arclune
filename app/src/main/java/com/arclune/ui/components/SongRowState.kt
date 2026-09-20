package com.arclune.ui.components

import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.core.model.MediaId
import android.net.Uri

/**
 * Pure state derivation logic for SongItemRow.
 * Kept separate from composable for testability.
 */
enum class SongRowState {
    MISSING,
    PLAYING,
    SELECTED,
    DOWNLOADED,
    NORMAL
}

fun resolveSongRowState(
    isMissing: Boolean,
    isPlaying: Boolean,
    isSelected: Boolean,
    isDownloaded: Boolean
): SongRowState = when {
    isMissing -> SongRowState.MISSING
    isPlaying -> SongRowState.PLAYING
    isSelected -> SongRowState.SELECTED
    isDownloaded -> SongRowState.DOWNLOADED
    else -> SongRowState.NORMAL
}

fun Song.isPlaying(currentPlayingSongId: String?, isPlaying: Boolean): Boolean =
    isPlaying && currentPlayingSongId == this.id.value

fun Song.isDownloaded(): Boolean = this.source == SongSource.ARCLUNE_DOWNLOAD

/**
 * Creates a test song with configurable properties.
 * Uses a safe URI that works in JVM tests (no Android context required).
 */
fun createTestSong(
    id: String = "test_song",
    title: String = "Test Song",
    artist: String = "Test Artist",
    album: String = "Test Album",
    durationMs: Long = 180_000L,
    source: SongSource = SongSource.DEVICE,
    uri: Uri = createTestUri()
): Song = Song(
    id = MediaId(id),
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    source = source,
    uri = uri
)

/**
 * Creates a test URI that works in JVM tests without Android context.
 * Uses "file://" scheme which parses without Android framework.
 */
internal fun createTestUri(): Uri = Uri.parse("file:///test/song.mp3")