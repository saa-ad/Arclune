package com.arclune.data.importer

import android.net.Uri
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.catalog.toPlayableSongOrNull
import com.arclune.domain.importer.ImportMatchStatus
import com.arclune.domain.importer.ImportedPlaylistDraft
import com.arclune.domain.importer.ImportedTrackInput
import com.arclune.domain.importer.ImportedTrackMatch
import com.arclune.domain.importer.PlaylistImportResult
import com.arclune.domain.importer.PlaylistImportReview
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.search.RecordingVariantClassifier
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.StringSimilarity
import com.arclune.domain.usecase.toProviderTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.abs
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Matches parsed playlist tracks against ARCLUNE's local library and catalog providers,
 * distinguishing full tracks, preview-only tracks, ambiguous candidates, duplicates,
 * unavailable entries, and unmatched items before committing to canonical Room playlists.
 */
@Singleton
class PlaylistImportService internal constructor(
    private val parser: ExternalPlaylistParser,
    private val catalogRepository: CatalogRepository,
    private val musicRepository: MusicRepository,
    private val savedTrackDataSource: SavedProviderTrackDataSource,
    private val ioDispatcher: CoroutineDispatcher,
    private val uriParser: (String) -> Uri,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) {
    @Inject
    constructor(
        parser: ExternalPlaylistParser,
        catalogRepository: CatalogRepository,
        musicRepository: MusicRepository,
        savedTrackDataSource: SavedProviderTrackDataSource,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher
    ) : this(
        parser = parser,
        catalogRepository = catalogRepository,
        musicRepository = musicRepository,
        savedTrackDataSource = savedTrackDataSource,
        ioDispatcher = ioDispatcher,
        uriParser = Uri::parse,
        marker = Unit
    )

    suspend fun parseAndMatch(
        draft: ImportedPlaylistDraft,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> }
    ): PlaylistImportReview = withContext(ioDispatcher) {
        val localSongs = try {
            musicRepository.getSongs().first()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        val seenInputKeys = HashSet<String>()
        val isDuplicateFlags = draft.tracks.map { input ->
            val key = normalizedInputKey(input)
            !seenInputKeys.add(key)
        }

        val total = draft.tracks.size
        val semaphore = Semaphore(MAX_CONCURRENT_MATCHES)
        var doneCount = 0
        val countLock = Any()

        val matches = coroutineScope {
            draft.tracks.mapIndexed { idx, input ->
                async {
                    val match = if (isDuplicateFlags[idx]) {
                        ImportedTrackMatch(
                            input = input,
                            status = ImportMatchStatus.DUPLICATE,
                            note = "Duplicate entry in imported playlist",
                            includeInImport = false
                        )
                    } else {
                        semaphore.withPermit {
                            matchSingleTrack(input, localSongs)
                        }
                    }
                    val current = synchronized(countLock) {
                        doneCount++
                        doneCount
                    }
                    onProgress(current, total)
                    match
                }
            }.awaitAll()
        }

        PlaylistImportReview(draft = draft, matches = matches)
    }

    suspend fun parseInput(rawInput: String, preferredTitle: String? = null) =
        parser.fetchAndParse(rawInput, preferredTitle)

    suspend fun commitImport(
        playlistName: String,
        matches: List<ImportedTrackMatch>
    ): PlaylistImportResult = withContext(ioDispatcher) {
        val finalName = playlistName.trim().ifBlank { "Imported Playlist" }
        val playlistId = musicRepository.createPlaylist(finalName)

        var localCount = 0
        var fullCount = 0
        var previewCount = 0
        var skippedCount = 0
        val unmatchedTitles = mutableListOf<String>()
        val insertedMediaIds = HashSet<String>()

        val pendingPlaylistIds = mutableListOf<MediaId>()
        val pendingCounters = mutableListOf<ImportMatchStatus>()

        for (match in matches) {
            val song = match.matchedSong
            if (!match.includeInImport || song == null) {
                skippedCount++
                if (match.status == ImportMatchStatus.UNMATCHED || match.status == ImportMatchStatus.UNAVAILABLE) {
                    unmatchedTitles.add("${match.input.artist} - ${match.input.title}")
                }
                continue
            }

            try {
                val enrichedSong = if (song.isrc.isNullOrBlank() && !match.input.isrc.isNullOrBlank()) {
                    song.copy(isrc = match.input.isrc.trim().uppercase())
                } else {
                    song
                }
                val targetMediaId = if (enrichedSong.isTransientRemote || enrichedSong.isPreviewOnly) {
                    val savedId = savedTrackDataSource.saveTrack(enrichedSong.toProviderTrack())
                    MediaId("saved_$savedId")
                } else {
                    enrichedSong.id
                }
                if (insertedMediaIds.add(targetMediaId.value)) {
                    pendingPlaylistIds.add(targetMediaId)
                    pendingCounters.add(
                        when {
                            match.status == ImportMatchStatus.MATCHED_LOCAL ||
                                enrichedSong.source == com.arclune.domain.model.SongSource.DEVICE ||
                                enrichedSong.isDownloaded -> ImportMatchStatus.MATCHED_LOCAL
                            enrichedSong.isPreviewOnly -> ImportMatchStatus.PREVIEW_ONLY
                            else -> ImportMatchStatus.MATCHED_FULL
                        }
                    )
                } else {
                    skippedCount++
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                skippedCount++
                unmatchedTitles.add("${match.input.artist} - ${match.input.title}")
            }
        }

        if (pendingPlaylistIds.isNotEmpty()) {
            musicRepository.addSongsToPlaylist(playlistId, pendingPlaylistIds)
            for (status in pendingCounters) {
                when (status) {
                    ImportMatchStatus.MATCHED_LOCAL -> localCount++
                    ImportMatchStatus.PREVIEW_ONLY -> previewCount++
                    else -> fullCount++
                }
            }
        }

        PlaylistImportResult(
            playlistId = playlistId,
            playlistName = finalName,
            totalRequested = matches.size,
            importedLocalCount = localCount,
            importedFullCount = fullCount,
            importedPreviewCount = previewCount,
            skippedCount = skippedCount,
            unmatchedTitles = unmatchedTitles
        )
    }

    private suspend fun matchSingleTrack(
        input: ImportedTrackInput,
        localSongs: List<Song>
    ): ImportedTrackMatch {
        // 1. Check local library first (instant, offline-ready, full length).
        val localScored = localSongs
            .map { song ->
                song to computeScore(
                    input = input,
                    candidateTitle = song.title,
                    candidateArtist = song.artist,
                    candidateDurationMs = song.durationMs,
                    candidateIsrc = song.isrc,
                    candidateAlbum = song.album
                )
            }
            .filter { (_, score) -> score >= LOCAL_MATCH_THRESHOLD }
            .sortedByDescending { it.second }

        val topLocal = localScored.firstOrNull()
        if (topLocal != null) {
            val runnerUp = localScored.getOrNull(1)
            val isAmbiguous = runnerUp != null &&
                (topLocal.second - runnerUp.second) < AMBIGUITY_GAP &&
                runnerUp.second >= LOCAL_MATCH_THRESHOLD
            return if (isAmbiguous) {
                ImportedTrackMatch(
                    input = input,
                    status = ImportMatchStatus.AMBIGUOUS,
                    matchedSong = topLocal.first,
                    candidateSongs = localScored.take(4).map { it.first },
                    note = "Multiple local matches found — choose one",
                    includeInImport = false
                )
            } else {
                ImportedTrackMatch(
                    input = input,
                    status = ImportMatchStatus.MATCHED_LOCAL,
                    matchedSong = topLocal.first,
                    candidateSongs = localScored.take(3).map { it.first },
                    includeInImport = true
                )
            }
        }

        // 2. Search online catalogue.
        val query = buildQuery(input)
        val batch = try {
            catalogRepository.searchTracks(query = query, limit = SEARCH_LIMIT_PER_QUERY, offset = 0)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return ImportedTrackMatch(
                input = input,
                status = ImportMatchStatus.UNMATCHED,
                note = "Source lookup failed — try again later",
                includeInImport = false
            )
        }

        if (batch.items.isEmpty()) {
            val note = when {
                batch.isAllFailed -> "Sources unavailable"
                batch.failedProviders.isNotEmpty() -> "No match found (some sources unavailable)"
                else -> "No matching track found"
            }
            return ImportedTrackMatch(
                input = input,
                status = ImportMatchStatus.UNMATCHED,
                note = note,
                includeInImport = false
            )
        }

        val scoredCandidates = batch.items.mapNotNull { track ->
            val score = computeScore(
                input = input,
                candidateTitle = track.title,
                candidateArtist = track.artist,
                candidateDurationMs = track.durationMs,
                candidateIsrc = track.isrc,
                candidateAlbum = track.album
            )
            if (score < REMOTE_MATCH_THRESHOLD) return@mapNotNull null
            val playableSong = track.toPlayableSongOrNull(uriParser)
            Triple(track, playableSong, score)
        }.sortedByDescending { it.third }

        if (scoredCandidates.isEmpty()) {
            return ImportedTrackMatch(
                input = input,
                status = ImportMatchStatus.UNMATCHED,
                note = "No close match found",
                includeInImport = false
            )
        }

        val fullCandidates = scoredCandidates.filter { (track, song, _) ->
            song != null && track.availability.isFullPlayable
        }
        if (fullCandidates.isNotEmpty()) {
            val best = fullCandidates.first()
            val second = fullCandidates.getOrNull(1)
            val isAmbiguous = second != null &&
                best.first.compositeId != second.first.compositeId &&
                (best.third - second.third) < AMBIGUITY_GAP &&
                !isExactIsrcMatch(input.isrc, best.first.isrc)
            return if (isAmbiguous) {
                ImportedTrackMatch(
                    input = input,
                    status = ImportMatchStatus.AMBIGUOUS,
                    matchedSong = best.second,
                    candidateSongs = fullCandidates.take(4).mapNotNull { it.second },
                    note = "Multiple matching recordings — pick preferred version",
                    includeInImport = false
                )
            } else {
                ImportedTrackMatch(
                    input = input,
                    status = ImportMatchStatus.MATCHED_FULL,
                    matchedSong = best.second,
                    candidateSongs = fullCandidates.take(3).mapNotNull { it.second },
                    includeInImport = true
                )
            }
        }

        val previewCandidates = scoredCandidates.filter { (track, song, _) ->
            song != null && track.availability is TrackAvailability.PreviewAvailable
        }
        if (previewCandidates.isNotEmpty()) {
            val bestPreview = previewCandidates.first()
            return ImportedTrackMatch(
                input = input,
                status = ImportMatchStatus.PREVIEW_ONLY,
                matchedSong = bestPreview.second,
                candidateSongs = previewCandidates.take(3).mapNotNull { it.second },
                note = "Only a 30s preview matched (excluded by default)",
                includeInImport = false
            )
        }

        return ImportedTrackMatch(
            input = input,
            status = ImportMatchStatus.UNAVAILABLE,
            note = "Metadata found, but track is not playable right now",
            includeInImport = false
        )
    }

    internal fun computeScore(
        input: ImportedTrackInput,
        candidateTitle: String,
        candidateArtist: String,
        candidateDurationMs: Long,
        candidateIsrc: String?,
        candidateAlbum: String? = null
    ): Double {
        val inputVariant = RecordingVariantClassifier.classify(input.title, input.artist, input.album)
        val candVariant = RecordingVariantClassifier.classify(candidateTitle, candidateArtist, candidateAlbum)

        val exactIsrc = isExactIsrcMatch(input.isrc, candidateIsrc)
        if (!RecordingVariantClassifier.areVariantsCompatible(inputVariant, candVariant) && !exactIsrc) {
            return 0.0
        }
        val explicitMismatchPenalty = if (
            input.isExplicit != null && candVariant.isExplicit != null && input.isExplicit != candVariant.isExplicit
        ) -0.18 else 0.0

        val (cleanInTitle, inFeatured) = RecordingVariantClassifier.extractTitleAndFeaturedArtists(input.title)
        val (cleanCandTitle, candFeatured) = RecordingVariantClassifier.extractTitleAndFeaturedArtists(candidateTitle)
        val normInTitle = SearchQueryNormalizer.normalizeString(cleanInTitle.ifBlank { input.title })
        val normCandTitle = SearchQueryNormalizer.normalizeString(cleanCandTitle.ifBlank { candidateTitle })
        val titleSim = StringSimilarity.similarity(normInTitle, normCandTitle)

        val hasRealArtist = input.artist.isNotBlank() &&
            !input.artist.equals("Unknown Artist", ignoreCase = true)
        val artistSim = if (hasRealArtist) {
            val normInArtist = SearchQueryNormalizer.normalizeString(input.artist)
            val normCandArtist = SearchQueryNormalizer.normalizeString(candidateArtist)
            val direct = StringSimilarity.similarity(normInArtist, normCandArtist)
            val inCredits = (RecordingVariantClassifier.splitArtistCredits(input.artist) + inFeatured).toSet()
            val candCredits = (RecordingVariantClassifier.splitArtistCredits(candidateArtist) + candFeatured).toSet()
            val creditOverlap = if (inCredits.isNotEmpty() && candCredits.isNotEmpty()) {
                val matchedPrimary = candCredits.any { it == inCredits.first() } ||
                    inCredits.any { it == candCredits.first() }
                if (matchedPrimary) 0.92 else 0.0
            } else 0.0
            val inTokens = SearchQueryNormalizer.tokenize(normInArtist)
            val candTokens = SearchQueryNormalizer.tokenize(normCandArtist)
            val tokenContain = if (
                normInArtist.length >= 4 && normCandArtist.length >= 4 &&
                inTokens.isNotEmpty() && candTokens.isNotEmpty() &&
                (candTokens.containsAll(inTokens) || inTokens.containsAll(candTokens))
            ) 0.85 else 0.0
            maxOf(direct, creditOverlap, tokenContain)
        } else {
            0.75
        }

        if (exactIsrc) {
            return if (titleSim >= 0.35 || artistSim >= 0.35) 1.0 else 0.0
        }

        // Prevent exact title + duration matches from accepting a completely unrelated artist
        if (hasRealArtist && artistSim < 0.40) {
            return 0.0
        }

        val durationAdjustment = if (input.durationMs > 0L && candidateDurationMs > 0L) {
            val diffMs = abs(input.durationMs - candidateDurationMs)
            val longer = maxOf(input.durationMs, candidateDurationMs).toDouble()
            val shorter = minOf(input.durationMs, candidateDurationMs).toDouble()
            val ratio = if (shorter > 0.0) longer / shorter else 2.0
            when {
                // Reject 30s previews or wildly mismatched edits against full-length tracks
                diffMs >= 45_000L && ratio >= 1.50 -> return 0.0
                diffMs <= 3_000L -> 0.10
                diffMs <= 10_000L -> 0.05
                diffMs <= 20_000L -> 0.0
                diffMs <= 35_000L -> -0.10
                else -> -0.25
            }
        } else 0.0

        val variantEditPenalty = if (inputVariant.isExtendedOrEdit != candVariant.isExtendedOrEdit) -0.10 else 0.0
        return (titleSim * 0.62 + artistSim * 0.38 + durationAdjustment + explicitMismatchPenalty + variantEditPenalty)
            .coerceIn(0.0, 1.0)
    }

    private fun isExactIsrcMatch(a: String?, b: String?): Boolean {
        val ca = a?.trim()?.uppercase()?.takeIf { it.length >= 10 } ?: return false
        val cb = b?.trim()?.uppercase()?.takeIf { it.length >= 10 } ?: return false
        return ca == cb
    }

    private fun buildQuery(input: ImportedTrackInput): String {
        val (cleanTitle, _) = RecordingVariantClassifier.extractTitleAndFeaturedArtists(input.title)
        val queryTitle = cleanTitle.ifBlank { input.title }.replace('\u00A0', ' ').trim()
        val artist = input.artist
            .replace('\u00A0', ' ')
            .takeIf { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) }
            .orEmpty()
            .substringBefore(',')
            .trim()
        return listOf(queryTitle, artist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    private fun normalizedInputKey(input: ImportedTrackInput): String {
        val isrc = input.isrc?.trim()?.uppercase()?.takeIf { it.length >= 10 }
        if (isrc != null) return "isrc:$isrc"
        val variant = RecordingVariantClassifier.classify(input.title, input.artist, input.album)
        val durBucket = if (input.durationMs > 0L) (input.durationMs / 25_000L) else -1L
        val variantSig = listOf(
            variant.isRemix, variant.isLive, variant.isAcoustic,
            variant.isInstrumental, variant.isCover, variant.isSpedUpOrSlowed
        ).joinToString("") { if (it) "1" else "0" }
        return "${SearchQueryNormalizer.normalizeString(input.title)}|${SearchQueryNormalizer.normalizeString(input.artist)}|$variantSig|$durBucket"
    }

    companion object {
        private const val MAX_CONCURRENT_MATCHES = 3
        private const val SEARCH_LIMIT_PER_QUERY = 15
        private const val LOCAL_MATCH_THRESHOLD = 0.78
        private const val REMOTE_MATCH_THRESHOLD = 0.72
        private const val AMBIGUITY_GAP = 0.06
    }
}
