package com.arclune.domain.model

enum class ActivityPeriod(val title: String) {
    TODAY("Today"),
    THIS_WEEK("This week"),
    THIS_MONTH("This month"),
    THIS_YEAR("This year"),
    ALL_TIME("All time")
}

data class ListeningInsights(
    val listeningTimeMs: Long = 0L,
    val appUsageTimeMs: Long = 0L,
    val totalTracksPlayed: Int = 0,
    val uniqueArtists: Int = 0,
    val uniqueAlbums: Int = 0,
    val topSongs: List<TopSongItem> = emptyList(),
    val topArtists: List<TopArtistItem> = emptyList(),
    val topPlaylists: List<TopPlaylistItem> = emptyList(),
    val topAlbums: List<TopAlbumItem> = emptyList(),
    val dailyListening: List<DailyListeningPoint> = emptyList(),
    val recentlyPlayed: List<Song> = emptyList(),
    val recentHistory: List<ListeningHistoryEntry> = emptyList(),
    val playlistCoversById: Map<Long, List<String>> = emptyMap()
) {
    val mostPlayedPlaylist: TopPlaylistItem?
        get() = topPlaylists.firstOrNull()

    val hasAnyActivity: Boolean
        get() = listeningTimeMs > 0L || appUsageTimeMs > 0L ||
            totalTracksPlayed > 0 ||
            topSongs.isNotEmpty() || topArtists.isNotEmpty() ||
            topPlaylists.isNotEmpty() || topAlbums.isNotEmpty() ||
            recentlyPlayed.isNotEmpty() || recentHistory.isNotEmpty()
}

data class TopSongItem(
    val rank: Int,
    val song: Song,
    val playCount: Int,
    val totalListenedMs: Long
)

data class TopArtistItem(
    val rank: Int,
    val artistName: String,
    val artworkUri: String? = null,
    val playCount: Int,
    val totalListenedMs: Long
)

data class TopPlaylistItem(
    val rank: Int,
    val playlistId: Long,
    val playlistName: String,
    val coverPath: String? = null,
    val playCount: Int,
    val totalListenedMs: Long,
    val trackCount: Int = 0,
    val isCurated: Boolean = false
)

data class TopAlbumItem(
    val rank: Int,
    val albumName: String,
    val artistName: String,
    val artworkUri: String? = null,
    val playCount: Int,
    val totalListenedMs: Long
)

data class DailyListeningPoint(
    val dayKey: String,
    val label: String,
    val listenedMs: Long,
    val playCount: Int
)

data class ListeningHistoryEntry(
    val sessionId: Long,
    val song: Song,
    val playedAt: Long,
    val listenedMs: Long,
    val isQualifyingPlay: Boolean,
    val playlistId: Long? = null
)
