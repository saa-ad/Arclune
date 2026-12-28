package com.arclune.domain.recommendation

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import org.mockito.Mockito

internal object RecommendationTestData {
    fun song(
        id: String,
        title: String,
        artist: String,
        album: String = "Album $artist",
        durationMs: Long = 200_000L,
        genres: List<String> = emptyList(),
        genre: String? = genres.firstOrNull(),
        year: Int = 0,
        providerId: String? = null,
        providerTrackId: String? = null,
        isrc: String? = null,
        source: SongSource = SongSource.DEVICE,
        uri: Uri = Mockito.mock(Uri::class.java),
        lyricsUri: Uri? = null
    ): Song = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        source = source,
        uri = uri,
        lyricsUri = lyricsUri,
        year = year,
        genre = genre,
        genres = genres,
        providerId = providerId,
        providerTrackId = providerTrackId,
        isrc = isrc
    )
}
