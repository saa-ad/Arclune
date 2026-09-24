package com.arclune.data.repository

import com.arclune.data.lyrics.LrcParser
import com.arclune.data.lyrics.LyricsDataSource
import com.arclune.data.lyrics.LyricsJsonParser
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.Song
import com.arclune.domain.repository.LyricsRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline-only [LyricsRepository] implementation.
 *
 * Parses LRC content from [LyricsDataSource] and caches the result in memory
 * per song ID. Re-reads and re-parses only on first access per song.
 *
 * Lyrics offset values are held in memory only (not persisted across restarts).
 * A future phase may persist offsets via DataStore if user timing adjustments
 * need to survive app restarts.
 *
 * The secondary internal constructor accepts a [contentProvider] lambda for
 * testing — the same dual-constructor pattern used by [com.arclune.data.sources.LocalMusicSource].
 */
@Singleton
class LyricsRepositoryImpl internal constructor(
    private val lrcContentProvider: suspend (Song) -> String?,
    private val jsonContentProvider: suspend (Song) -> String?,
    private val lrcParser: LrcParser,
    private val jsonParser: LyricsJsonParser
) : LyricsRepository {

    @Inject
    constructor(
        lyricsDataSource: LyricsDataSource,
        lrcParser: LrcParser
    ) : this(
        lrcContentProvider = { song -> lyricsDataSource.readLrcContent(song) },
        jsonContentProvider = { song -> lyricsDataSource.readJsonContent(song) },
        lrcParser = lrcParser,
        jsonParser = LyricsJsonParser()
    )

    // Secondary test constructor for backward compatibility with existing unit tests
    internal constructor(
        contentProvider: suspend (Song) -> String?,
        lrcParser: LrcParser
    ) : this(
        lrcContentProvider = contentProvider,
        jsonContentProvider = { null },
        lrcParser = lrcParser,
        jsonParser = LyricsJsonParser()
    )

    // Caches parsed lyrics per song ID to avoid repeated file reads
    private val lyricsCache = mutableMapOf<String, List<LyricsLine>>()
    // In-memory per-song playback offset adjustments
    private val offsetCache = mutableMapOf<String, Long>()

    /**
     * Returns parsed lyrics for [song]. Results are cached; the file is read
     * and parsed at most once per song per process lifetime.
     *
     * Prioritizes word-level JSON sidecar when available; falls back to standard
     * line-level LRC when JSON is absent.
     */
    override suspend fun getLyrics(song: Song): List<LyricsLine> {
        lyricsCache[song.id.value]?.let { return it }

        // Strategy A: Word-level JSON sidecar
        val jsonContent = try {
            jsonContentProvider(song)
        } catch (_: Exception) {
            null
        }

        if (!jsonContent.isNullOrBlank()) {
            val jsonLyrics = jsonParser.parse(jsonContent)
            if (jsonLyrics.isNotEmpty()) {
                lyricsCache[song.id.value] = jsonLyrics
                return jsonLyrics
            }
        }

        // Strategy B: Standard LRC sidecar
        val content = lrcContentProvider(song) // null = not found; exception = I/O error
        val lyrics = lrcParser.parse(content)
        lyricsCache[song.id.value] = lyrics
        return lyrics
    }

    override suspend fun getLyricsOffsetMs(songId: String): Long {
        return offsetCache[songId] ?: 0L
    }

    override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {
        offsetCache[songId] = offsetMs
    }
}

