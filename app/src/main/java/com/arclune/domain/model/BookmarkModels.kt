package com.arclune.domain.model

import android.net.Uri
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.repository.AlbumSaveTarget
import com.arclune.domain.repository.ArtistFollowTarget

enum class BookmarkType(val storageValue: String, val label: String) {
    SONG("SONG", "Songs"),
    ALBUM("ALBUM", "Albums"),
    ARTIST("ARTIST", "Artists"),
    PLAYLIST("PLAYLIST", "Playlists");

    companion object {
        fun fromStorage(raw: String): BookmarkType? =
            entries.firstOrNull { it.storageValue.equals(raw, ignoreCase = true) }
    }
}

enum class BookmarkFilter(val label: String, val type: BookmarkType? = null) {
    ALL("All", null),
    SONGS("Songs", BookmarkType.SONG),
    ALBUMS("Albums", BookmarkType.ALBUM),
    ARTISTS("Artists", BookmarkType.ARTIST),
    PLAYLISTS("Playlists", BookmarkType.PLAYLIST)
}

enum class BookmarkSort(val label: String) {
    RECENTLY_BOOKMARKED("Recently bookmarked"),
    ALPHABETICAL("Alphabetical"),
    RECENTLY_RELEASED("Recently released")
}

data class BookmarkCounts(
    val all: Int = 0,
    val songs: Int = 0,
    val albums: Int = 0,
    val artists: Int = 0,
    val playlists: Int = 0
) {
    fun countFor(filter: BookmarkFilter): Int = when (filter) {
        BookmarkFilter.ALL -> all
        BookmarkFilter.SONGS -> songs
        BookmarkFilter.ALBUMS -> albums
        BookmarkFilter.ARTISTS -> artists
        BookmarkFilter.PLAYLISTS -> playlists
    }
}

data class BookmarkItem(
    val bookmarkKey: String,
    val type: BookmarkType,
    val canonicalId: String,
    val localId: String? = null,
    val providerId: String? = null,
    val providerItemId: String? = null,
    val routeToken: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val collageArtworks: List<Uri> = emptyList(),
    val year: Int = 0,
    val releaseDate: String? = null,
    val trackCount: Int = 0,
    val durationMs: Long = 0L,
    val editionTag: String? = null,
    val releaseType: String? = null,
    val createdAt: Long = 0L,
    val isAvailable: Boolean = true,
    val hydratedSong: Song? = null,
    val hydratedPlaylist: Playlist? = null
) {
    /** Sortable release key (`YYYYMMDD` integer) when valid release metadata exists, else 0. */
    val releaseSortKey: Int
        get() {
            val raw = releaseDate?.trim().orEmpty()
            val digits = raw.filter { it.isDigit() }
            if (digits.length >= 8) {
                return digits.take(8).toIntOrNull() ?: (year * 10_000)
            }
            if (digits.length == 4) {
                return (digits.toIntOrNull() ?: year) * 10_000
            }
            return if (year in 1000..9999) year * 10_000 else 0
        }
}

/**
 * Shared canonical identity builder so bookmarks written from Search, Discover,
 * Home, Library, Album Detail, Artist Detail, Playlist Detail, or Player map
 * to the exact same primary key.
 */
object BookmarkKeyResolver {
    fun songKey(
        songId: String,
        providerId: String? = null,
        providerTrackId: String? = null
    ): String {
        val cleanPid = ProviderFormatter.canonicalProviderId(providerId).takeIf { it.isNotBlank() }
        val cleanRemote = providerTrackId?.trim()?.takeIf { it.isNotBlank() }
        if (cleanPid != null && cleanRemote != null) {
            return "song:canon:$cleanPid:$cleanRemote"
        }
        val normalizedFromId = parseProviderPairFromSongId(songId)
        if (normalizedFromId != null) {
            return "song:canon:${normalizedFromId.first}:${normalizedFromId.second}"
        }
        return "song:local:${songId.trim()}"
    }

    fun albumKey(target: AlbumSaveTarget): String = "album:${target.stableKey}"

    fun artistKey(target: ArtistFollowTarget): String = "artist:${target.stableKey}"

    fun playlistKey(playlistId: Long): String = "playlist:id:$playlistId"

    fun parseProviderPairFromSongId(rawId: String): Pair<String, String>? {
        val trimmed = rawId.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("file:", ignoreCase = true) ||
            trimmed.startsWith("content:", ignoreCase = true) ||
            trimmed.startsWith("http:", ignoreCase = true) ||
            trimmed.startsWith("https:", ignoreCase = true)
        ) {
            return null
        }
        val stripped = when {
            trimmed.startsWith("full:", ignoreCase = true) -> trimmed.substringAfter(":")
            trimmed.startsWith("online:", ignoreCase = true) -> trimmed.substringAfter(":")
            trimmed.startsWith("preview:", ignoreCase = true) -> trimmed.substringAfter(":")
            else -> trimmed
        }
        if (!stripped.contains(":")) return null
        val pidRaw = stripped.substringBefore(":")
        val itemRaw = stripped.substringAfter(":", "").trim()
        val pid = ProviderFormatter.canonicalProviderId(pidRaw).takeIf { it.isNotBlank() } ?: return null
        if (itemRaw.isBlank()) return null
        return pid to itemRaw
    }

    fun computeCounts(items: List<BookmarkItem>): BookmarkCounts {
        val unique = items.distinctBy { it.bookmarkKey }
        var songs = 0
        var albums = 0
        var artists = 0
        var playlists = 0
        for (item in unique) {
            when (item.type) {
                BookmarkType.SONG -> songs++
                BookmarkType.ALBUM -> albums++
                BookmarkType.ARTIST -> artists++
                BookmarkType.PLAYLIST -> playlists++
            }
        }
        return BookmarkCounts(
            all = unique.size,
            songs = songs,
            albums = albums,
            artists = artists,
            playlists = playlists
        )
    }

    fun applyFilterAndSort(
        items: List<BookmarkItem>,
        filter: BookmarkFilter,
        sort: BookmarkSort
    ): List<BookmarkItem> {
        val filtered = if (filter.type == null) items else items.filter { it.type == filter.type }
        return when (sort) {
            BookmarkSort.RECENTLY_BOOKMARKED -> filtered.sortedByDescending { it.createdAt }
            BookmarkSort.ALPHABETICAL -> filtered.sortedWith(
                compareBy(String.CASE_INSENSITIVE_ORDER) { it.title.ifBlank { it.subtitle } }
            )
            BookmarkSort.RECENTLY_RELEASED -> filtered.sortedWith(
                compareByDescending<BookmarkItem> { it.releaseSortKey }
                    .thenByDescending { it.createdAt }
            )
        }
    }
}
