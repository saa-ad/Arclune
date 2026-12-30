package com.arclune.domain.importer

import com.arclune.domain.model.Song

enum class ImportSourceType(val displayName: String) {
    SPOTIFY("Spotify"),
    APPLE_MUSIC("Apple Music"),
    TRACKLIST_TEXT("Tracklist")
}

data class ImportedTrackInput(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val isrc: String? = null,
    val position: Int = 0,
    val sourceProviderId: String? = null,
    val sourceTrackId: String? = null,
    val sourceUri: String? = null,
    val isExplicit: Boolean? = null,
    val artworkUrl: String? = null
)

data class ImportedPlaylistDraft(
    val title: String,
    val description: String? = null,
    val sourceType: ImportSourceType,
    val sourceUrl: String? = null,
    val tracks: List<ImportedTrackInput>,
    val warnings: List<String> = emptyList()
)

sealed interface PlaylistImportParseResult {
    data class Success(val draft: ImportedPlaylistDraft) : PlaylistImportParseResult
    data class UnsupportedOrRestricted(val message: String, val sourceType: ImportSourceType) : PlaylistImportParseResult
    data class InvalidInput(val message: String) : PlaylistImportParseResult
    data class NetworkError(val message: String) : PlaylistImportParseResult
}

enum class ImportMatchStatus(val label: String) {
    MATCHED_LOCAL("On Device"),
    MATCHED_FULL("Full Track"),
    PREVIEW_ONLY("30s Preview"),
    AMBIGUOUS("Needs Choice"),
    DUPLICATE("Duplicate"),
    UNAVAILABLE("Unavailable"),
    UNMATCHED("Not Found")
}

data class ImportedTrackMatch(
    val input: ImportedTrackInput,
    val status: ImportMatchStatus,
    val matchedSong: Song? = null,
    val candidateSongs: List<Song> = emptyList(),
    val note: String? = null,
    val includeInImport: Boolean = status == ImportMatchStatus.MATCHED_LOCAL ||
        status == ImportMatchStatus.MATCHED_FULL
)

data class PlaylistImportSummaryCounts(
    val total: Int,
    val localMatched: Int,
    val fullMatched: Int,
    val previewOnly: Int,
    val ambiguous: Int,
    val duplicates: Int,
    val unavailableOrUnmatched: Int,
    val selectedToImport: Int
)

data class PlaylistImportReview(
    val draft: ImportedPlaylistDraft,
    val matches: List<ImportedTrackMatch>
) {
    val summary: PlaylistImportSummaryCounts
        get() = PlaylistImportSummaryCounts(
            total = matches.size,
            localMatched = matches.count { it.status == ImportMatchStatus.MATCHED_LOCAL },
            fullMatched = matches.count { it.status == ImportMatchStatus.MATCHED_FULL },
            previewOnly = matches.count { it.status == ImportMatchStatus.PREVIEW_ONLY },
            ambiguous = matches.count { it.status == ImportMatchStatus.AMBIGUOUS },
            duplicates = matches.count { it.status == ImportMatchStatus.DUPLICATE },
            unavailableOrUnmatched = matches.count {
                it.status == ImportMatchStatus.UNAVAILABLE || it.status == ImportMatchStatus.UNMATCHED
            },
            selectedToImport = matches.count { it.includeInImport && it.matchedSong != null }
        )
}

data class PlaylistImportResult(
    val playlistId: Long,
    val playlistName: String,
    val totalRequested: Int,
    val importedLocalCount: Int,
    val importedFullCount: Int,
    val importedPreviewCount: Int,
    val skippedCount: Int,
    val unmatchedTitles: List<String>
) {
    val importedTotal: Int
        get() = importedLocalCount + importedFullCount + importedPreviewCount
}
