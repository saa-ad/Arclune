package com.arclune.domain.model

enum class ActivityPeriod(val title: String) {
    THIS_WEEK("This week"),
    THIS_MONTH("This month"),
    THIS_YEAR("This year")
}

data class ListeningInsights(
    val listeningTimeMs: Long = 0L,
    val appUsageTimeMs: Long = 0L,
    val topSongs: List<TopSongItem> = emptyList(),
    val topArtists: List<TopArtistItem> = emptyList(),
    val topPlaylists: List<TopPlaylistItem> = emptyList()
) {
    val hasAnyActivity: Boolean
        get() = listeningTimeMs > 0L || appUsageTimeMs > 0L ||
                topSongs.isNotEmpty() || topArtists.isNotEmpty() || topPlaylists.isNotEmpty()
}

data class TopSongItem(
    val rank: Int, // 1 = First, 2 = Second, 3 = Third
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
    val totalListenedMs: Long
)
