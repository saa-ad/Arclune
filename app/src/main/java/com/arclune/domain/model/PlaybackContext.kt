package com.arclune.domain.model

/**
 * Authoritative origin/context of the active playback queue.
 *
 * Priority policy (highest to lowest):
 * 1. [MANUAL_QUEUE] — explicit user-created or manually edited queue.
 * 2. [PLAYLIST], [ALBUM], [ARTIST], [LIBRARY], [BOOKMARKS], [DOWNLOADS], [SEARCH] —
 *    explicit collection/contextual playback.
 * 3. [SINGLE], [SINGLE_RECOMMENDATIONS] — isolated single-song playback eligible
 *    for asynchronous similar-song queue population.
 */
enum class PlaybackContextType {
    NONE,
    SINGLE,
    SINGLE_RECOMMENDATIONS,
    PLAYLIST,
    ALBUM,
    ARTIST,
    LIBRARY,
    BOOKMARKS,
    DOWNLOADS,
    SEARCH,
    MANUAL_QUEUE
}

data class PlaybackContext(
    val type: PlaybackContextType = PlaybackContextType.NONE,
    val playlistId: Long? = null,
    val albumId: String? = null,
    val artistId: String? = null,
    val title: String? = null,
    val isUserModifiedQueue: Boolean = false
) {
    val allowsAutoRecommendations: Boolean
        get() = !isUserModifiedQueue && (
            type == PlaybackContextType.SINGLE ||
                type == PlaybackContextType.SINGLE_RECOMMENDATIONS
            )

    val isContextualCollection: Boolean
        get() = type == PlaybackContextType.PLAYLIST ||
            type == PlaybackContextType.ALBUM ||
            type == PlaybackContextType.ARTIST

    companion object {
        val None = PlaybackContext()

        fun single(title: String? = null) = PlaybackContext(
            type = PlaybackContextType.SINGLE,
            title = title
        )

        fun playlist(playlistId: Long, title: String? = null) = PlaybackContext(
            type = PlaybackContextType.PLAYLIST,
            playlistId = playlistId,
            title = title
        )

        fun album(albumId: String? = null, title: String? = null) = PlaybackContext(
            type = PlaybackContextType.ALBUM,
            albumId = albumId,
            title = title
        )

        fun artist(artistId: String? = null, title: String? = null) = PlaybackContext(
            type = PlaybackContextType.ARTIST,
            artistId = artistId,
            title = title
        )

        fun library(title: String? = "Library") = PlaybackContext(
            type = PlaybackContextType.LIBRARY,
            title = title
        )

        fun bookmarks(title: String? = "Bookmarks") = PlaybackContext(
            type = PlaybackContextType.BOOKMARKS,
            title = title
        )

        fun downloads(title: String? = "Downloads") = PlaybackContext(
            type = PlaybackContextType.DOWNLOADS,
            title = title
        )

        fun search(title: String? = "Search") = PlaybackContext(
            type = PlaybackContextType.SEARCH,
            title = title
        )

        fun manualQueue(title: String? = "Queue") = PlaybackContext(
            type = PlaybackContextType.MANUAL_QUEUE,
            title = title,
            isUserModifiedQueue = true
        )
    }
}
