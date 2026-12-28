package com.arclune.domain.usecase

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.db.FavoriteDao
import com.arclune.data.db.FavoriteEntity
import com.arclune.data.db.HistoryDao
import com.arclune.data.db.HistoryEntity
import com.arclune.data.db.PlaybackSessionDao
import com.arclune.data.db.PlaylistSongDao
import com.arclune.data.db.PlaylistSongEntity
import com.arclune.data.db.SongPlaybackSignal
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.repository.MusicRepository
import com.arclune.playback.SongResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.ln

/**
 * Deterministic, local-first contextual recommendation engine for Home ("Picked for You").
 *
 * Isolates Home recommendation scoring and caching from [PlaylistRecommendationEngine]
 * (used by playlist completion and full-player similarity) while reusing existing Room signals,
 * [SongResolver] availability rules, and canonical identity matching.
 */
class GetHomeRecommendationsUseCase private constructor(
    private val musicRepository: MusicRepository,
    private val favoriteDao: FavoriteDao?,
    private val historyDao: HistoryDao?,
    private val playbackSessionDao: PlaybackSessionDao?,
    private val playlistSongDao: PlaylistSongDao?,
    private val providers: List<@JvmSuppressWildcards MusicProvider>?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) {

    @Inject
    constructor(
        musicRepository: MusicRepository,
        favoriteDao: FavoriteDao,
        historyDao: HistoryDao,
        playbackSessionDao: PlaybackSessionDao,
        playlistSongDao: PlaylistSongDao,
        providers: List<@JvmSuppressWildcards MusicProvider>
    ) : this(
        musicRepository = musicRepository,
        favoriteDao = favoriteDao as FavoriteDao?,
        historyDao = historyDao as HistoryDao?,
        playbackSessionDao = playbackSessionDao as PlaybackSessionDao?,
        playlistSongDao = playlistSongDao as PlaylistSongDao?,
        providers = providers,
        marker = Unit
    )

    constructor(
        musicRepository: MusicRepository,
        providers: List<MusicProvider>? = null
    ) : this(
        musicRepository = musicRepository,
        favoriteDao = null,
        historyDao = null,
        playbackSessionDao = null,
        playlistSongDao = null,
        providers = providers,
        marker = Unit
    )

    data class PersistedSignals(
        val favorites: List<FavoriteEntity> = emptyList(),
        val historyEntries: List<HistoryEntity> = emptyList(),
        val playbackSignals: List<SongPlaybackSignal> = emptyList(),
        val playlistMemberships: List<PlaylistSongEntity> = emptyList()
    )

    data class RecommendationResult(
        val songs: List<Song>,
        val resolvedFavorites: List<Song>,
        val isColdStart: Boolean
    )

    fun observeSignals(): Flow<PersistedSignals> {
        val favFlow = (favoriteDao?.observeAllOrdered() ?: flowOf(emptyList()))
            .catch { e -> if (e is CancellationException) throw e else emit(emptyList()) }
        val historyFlow = (historyDao?.observeRecent(HISTORY_SIGNAL_LIMIT) ?: flowOf(emptyList()))
            .catch { e -> if (e is CancellationException) throw e else emit(emptyList()) }
        val sessionFlow = (playbackSessionDao?.observeSongPlaybackSignals(SESSION_SIGNAL_LIMIT) ?: flowOf(emptyList()))
            .catch { e -> if (e is CancellationException) throw e else emit(emptyList()) }
        val playlistFlow = (playlistSongDao?.observeAll() ?: flowOf(emptyList()))
            .catch { e -> if (e is CancellationException) throw e else emit(emptyList()) }

        return combine(favFlow, historyFlow, sessionFlow, playlistFlow) { favs, history, sessions, playlists ->
            PersistedSignals(
                favorites = favs,
                historyEntries = history,
                playbackSignals = sessions,
                playlistMemberships = playlists
            )
        }.distinctUntilChanged()
    }

    suspend fun generate(
        librarySongs: List<Song>,
        recentlyPlayed: List<Song>,
        favoriteIds: Set<MediaId>,
        signals: PersistedSignals = PersistedSignals(),
        limit: Int = DEFAULT_LIMIT
    ): RecommendationResult {
        if (librarySongs.isEmpty() || limit <= 0) {
            return RecommendationResult(
                songs = emptyList(),
                resolvedFavorites = emptyList(),
                isColdStart = false
            )
        }

        // Preserve addedAt DESC ordering: FavoriteDao.observeAllOrdered() is already DESC;
        // fallback to favoriteIds iteration order (also addedAt DESC from observeFavoriteIds()).
        val orderedFavoriteEntries = if (signals.favorites.isNotEmpty()) {
            signals.favorites
        } else {
            favoriteIds.map { FavoriteEntity(songId = it.value, addedAt = 0L) }
        }

        val favoriteEquivalences = HashMap<String, Set<String>>(orderedFavoriteEntries.size)
        for (entry in orderedFavoriteEntries) {
            val equiv = safeEquivalentIds(MediaId(entry.songId))
            favoriteEquivalences[entry.songId] = equiv
        }

        val resolvedFavorites = resolveOrderedFavorites(
            orderedFavoriteEntries = orderedFavoriteEntries,
            favoriteEquivalences = favoriteEquivalences,
            librarySongs = librarySongs
        )

        val recentEquivalences = HashMap<String, Set<String>>(recentlyPlayed.size)
        for (recent in recentlyPlayed) {
            recentEquivalences[recent.id.value] = safeEquivalentIds(recent.id)
        }

        return recommend(
            librarySongs = librarySongs,
            resolvedFavorites = resolvedFavorites,
            orderedFavoriteEntries = orderedFavoriteEntries,
            favoriteEquivalences = favoriteEquivalences,
            recentlyPlayed = recentlyPlayed,
            recentEquivalences = recentEquivalences,
            signals = signals,
            limit = limit
        )
    }

    internal fun recommend(
        librarySongs: List<Song>,
        resolvedFavorites: List<Song>,
        orderedFavoriteEntries: List<FavoriteEntity> = emptyList(),
        favoriteEquivalences: Map<String, Set<String>> = emptyMap(),
        recentlyPlayed: List<Song> = emptyList(),
        recentEquivalences: Map<String, Set<String>> = emptyMap(),
        signals: PersistedSignals = PersistedSignals(),
        limit: Int = DEFAULT_LIMIT
    ): RecommendationResult {
        if (librarySongs.isEmpty() || limit <= 0) {
            return RecommendationResult(
                songs = emptyList(),
                resolvedFavorites = resolvedFavorites,
                isColdStart = false
            )
        }

        val rawFavoriteIds = buildSet {
            orderedFavoriteEntries.forEach { add(it.songId) }
            favoriteEquivalences.values.forEach { addAll(it) }
            resolvedFavorites.forEach { add(it.id.value) }
        }

        val rawRecentIds = buildSet {
            recentlyPlayed.forEach { add(it.id.value) }
            recentEquivalences.values.forEach { addAll(it) }
            signals.historyEntries.take(MAX_HISTORY_EXCLUSION).forEach { add(it.songId) }
        }

        val excludedSongs = (resolvedFavorites + recentlyPlayed).distinctBy { canonicalSongIdentityKey(it) }

        val eligibleCandidates = deduplicateCandidates(
            librarySongs.filter { candidate ->
                SongResolver.hasFullPlaybackPath(providers, candidate) &&
                    !isExcludedSong(candidate, rawFavoriteIds, rawRecentIds, excludedSongs)
            }
        )

        if (eligibleCandidates.isEmpty()) {
            val hasPersonalHistory = resolvedFavorites.isNotEmpty() ||
                recentlyPlayed.isNotEmpty() ||
                signals.favorites.isNotEmpty() ||
                signals.historyEntries.isNotEmpty()
            return RecommendationResult(
                songs = emptyList(),
                resolvedFavorites = resolvedFavorites,
                isColdStart = !hasPersonalHistory
            )
        }

        val playlistSongIds = signals.playlistMemberships.map { it.songId }.toSet()
        val playlistSongs = if (playlistSongIds.isEmpty()) {
            emptyList()
        } else {
            librarySongs.filter { song ->
                song.id.value in playlistSongIds ||
                    canonicalProviderKey(song)?.let { it in playlistSongIds } == true
            }
        }

        val sessionBySongId = signals.playbackSignals.associateBy { it.songId }
        val sessionByProviderOrSong = buildSessionLookup(signals.playbackSignals, librarySongs)

        val hasPersonalSignals = resolvedFavorites.isNotEmpty() ||
            recentlyPlayed.isNotEmpty() ||
            signals.historyEntries.isNotEmpty() ||
            signals.playbackSignals.isNotEmpty()

        val scoredCandidates = if (hasPersonalSignals) {
            scorePersonalized(
                candidates = eligibleCandidates,
                resolvedFavorites = resolvedFavorites,
                orderedFavoriteEntries = orderedFavoriteEntries,
                recentlyPlayed = recentlyPlayed,
                historyEntries = signals.historyEntries,
                sessionBySongId = sessionBySongId,
                sessionBySongKey = sessionByProviderOrSong,
                playlistSongs = playlistSongs,
                playlistSongIds = playlistSongIds
            )
        } else {
            scoreColdStart(
                candidates = eligibleCandidates,
                playlistSongs = playlistSongs,
                playlistSongIds = playlistSongIds
            )
        }

        val ranked = selectDiverse(scoredCandidates, limit)
        return RecommendationResult(
            songs = ranked,
            resolvedFavorites = resolvedFavorites,
            isColdStart = !hasPersonalSignals
        )
    }

    private suspend fun safeEquivalentIds(songId: MediaId): Set<String> {
        val raw: Set<String>? = try {
            musicRepository.getEquivalentSongIds(songId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        return buildSet {
            add(songId.value)
            raw?.let(::addAll)
        }
    }

    private fun resolveOrderedFavorites(
        orderedFavoriteEntries: List<FavoriteEntity>,
        favoriteEquivalences: Map<String, Set<String>>,
        librarySongs: List<Song>
    ): List<Song> {
        if (orderedFavoriteEntries.isEmpty() || librarySongs.isEmpty()) return emptyList()

        val byId = librarySongs.associateBy { it.id.value }
        val byProvider = HashMap<String, Song>(librarySongs.size)
        for (song in librarySongs) {
            canonicalProviderKey(song)?.let { key -> byProvider.putIfAbsent(key, song) }
        }

        val resolved = ArrayList<Song>(orderedFavoriteEntries.size)
        val seenKeys = HashSet<String>(orderedFavoriteEntries.size)

        for (entry in orderedFavoriteEntries) {
            val equivIds = favoriteEquivalences[entry.songId].orEmpty() + entry.songId
            val directMatch = equivIds.firstNotNullOfOrNull { id ->
                byId[id] ?: normalizeCompositeProviderId(id)?.let { byProvider[it] }
            }
            val matched = directMatch ?: librarySongs.firstOrNull { song ->
                equivIds.any { raw ->
                    song.matchesFavoriteIds(setOf(MediaId(raw)))
                }
            }
            if (matched != null) {
                val key = canonicalSongIdentityKey(matched)
                if (seenKeys.add(key)) {
                    resolved.add(matched)
                }
            }
        }
        return resolved
    }

    private fun isExcludedSong(
        candidate: Song,
        rawFavoriteIds: Set<String>,
        rawRecentIds: Set<String>,
        excludedSongs: List<Song>
    ): Boolean {
        if (candidate.id.value in rawFavoriteIds || candidate.id.value in rawRecentIds) return true
        val candProvider = canonicalProviderKey(candidate)
        if (candProvider != null && (candProvider in rawFavoriteIds || candProvider in rawRecentIds)) {
            return true
        }
        val favMediaIds = rawFavoriteIds.map(::MediaId).toSet()
        val recentMediaIds = rawRecentIds.map(::MediaId).toSet()
        if (candidate.matchesFavoriteIds(favMediaIds) || candidate.matchesFavoriteIds(recentMediaIds)) {
            return true
        }
        return excludedSongs.any { excluded -> areSameRecording(candidate, excluded) }
    }

    private fun deduplicateCandidates(candidates: List<Song>): List<Song> {
        if (candidates.size <= 1) return candidates
        val out = ArrayList<Song>(candidates.size)
        for (candidate in candidates) {
            val existingIdx = out.indexOfFirst { areSameRecording(it, candidate) }
            if (existingIdx == -1) {
                out.add(candidate)
            } else if (candidatePriority(candidate) > candidatePriority(out[existingIdx])) {
                out[existingIdx] = candidate
            }
        }
        return out
    }

    private fun candidatePriority(song: Song): Int = when {
        song.isDownloaded -> 4
        song.source == SongSource.DEVICE && song.uri != Uri.EMPTY -> 3
        song.uri != Uri.EMPTY -> 2
        else -> 1
    }

    private fun buildSessionLookup(
        sessions: List<SongPlaybackSignal>,
        librarySongs: List<Song>
    ): Map<String, SongPlaybackSignal> {
        if (sessions.isEmpty()) return emptyMap()
        val byRaw = sessions.associateBy { it.songId }
        val result = HashMap<String, SongPlaybackSignal>(librarySongs.size)
        for (song in librarySongs) {
            val direct = byRaw[song.id.value]
            val providerMatch = canonicalProviderKey(song)?.let { key ->
                byRaw[key] ?: byRaw["full:$key"] ?: byRaw["online:$key"]
            }
            val matched = direct ?: providerMatch
            if (matched != null) {
                result[canonicalSongIdentityKey(song)] = matched
            }
        }
        return result
    }

    private data class ScoredCandidate(
        val song: Song,
        val score: Float
    )

    private fun scorePersonalized(
        candidates: List<Song>,
        resolvedFavorites: List<Song>,
        orderedFavoriteEntries: List<FavoriteEntity>,
        recentlyPlayed: List<Song>,
        historyEntries: List<HistoryEntity>,
        sessionBySongId: Map<String, SongPlaybackSignal>,
        sessionBySongKey: Map<String, SongPlaybackSignal>,
        playlistSongs: List<Song>,
        playlistSongIds: Set<String>
    ): List<ScoredCandidate> {
        val artistAffinity = HashMap<String, Float>()
        val genreAffinity = HashMap<String, Float>()
        val albumAffinity = HashMap<String, Float>()
        val playlistArtistAffinity = HashMap<String, Float>()
        val playlistGenreAffinity = HashMap<String, Float>()

        var weightedDurationSum = 0.0
        var weightedDurationWeight = 0.0
        var weightedYearSum = 0.0
        var weightedYearWeight = 0.0

        val favoriteAddedAtById = orderedFavoriteEntries.associate { it.songId to it.addedAt }
        val maxFavAddedAt = orderedFavoriteEntries.maxOfOrNull { it.addedAt } ?: 0L
        val historyCountById = historyEntries.groupingBy { it.songId }.eachCount()
        val historyLatestById = historyEntries.groupBy { it.songId }
            .mapValues { (_, list) -> list.maxOf { it.playedAt } }
        val maxHistoryPlayedAt = historyEntries.maxOfOrNull { it.playedAt } ?: 0L

        fun accumulateSeed(song: Song, baseWeight: Float) {
            if (baseWeight <= 0f) return
            val artists = extractNormalizedArtists(song)
            artists.primary?.let { primary ->
                artistAffinity[primary] = (artistAffinity[primary] ?: 0f) + baseWeight
            }
            for (feat in artists.featured) {
                artistAffinity[feat] = (artistAffinity[feat] ?: 0f) + (baseWeight * 0.55f)
            }
            for (genre in song.effectiveGenres()) {
                val gKey = genre.lowercase()
                if (gKey !in IGNORED_GENRES) {
                    genreAffinity[gKey] = (genreAffinity[gKey] ?: 0f) + baseWeight
                }
            }
            val albumKey = normalizeAlbumKey(song.album)
            if (albumKey != null) {
                albumAffinity[albumKey] = (albumAffinity[albumKey] ?: 0f) + baseWeight
            }
            if (song.durationMs > 0L) {
                weightedDurationSum += song.durationMs * baseWeight.toDouble()
                weightedDurationWeight += baseWeight.toDouble()
            }
            if (song.year > 1900) {
                weightedYearSum += song.year * baseWeight.toDouble()
                weightedYearWeight += baseWeight.toDouble()
            }
        }

        // 1. Favorites with addedAt recency weighting
        val favCount = resolvedFavorites.size.coerceAtLeast(1)
        resolvedFavorites.forEachIndexed { index, favSong ->
            val rankDecay = 1f - (index.toFloat() / (favCount + 2).toFloat()) * 0.35f
            val addedAt = favoriteAddedAtById[favSong.id.value] ?: 0L
            val recencyBoost = if (maxFavAddedAt > 0L && addedAt > 0L) {
                recencyDecayFactor(maxFavAddedAt - addedAt)
            } else {
                1f
            }
            accumulateSeed(favSong, (0.85f * rankDecay) + (0.25f * recencyBoost))
        }

        // 2. Recently played with recency + frequency + qualifying playback engagement
        val recentCount = recentlyPlayed.size.coerceAtLeast(1)
        recentlyPlayed.forEachIndexed { index, recentSong ->
            val rankDecay = 1f - (index.toFloat() / (recentCount + 2).toFloat()) * 0.55f
            val playedAt = historyLatestById[recentSong.id.value] ?: 0L
            val timeDecay = if (maxHistoryPlayedAt > 0L && playedAt > 0L) {
                recencyDecayFactor(maxHistoryPlayedAt - playedAt)
            } else {
                rankDecay
            }
            val repeatCount = historyCountById[recentSong.id.value] ?: 1
            val freqBoost = (ln(1.0 + repeatCount.coerceAtMost(10)) / ln(6.0)).toFloat().coerceIn(0f, 0.45f)

            val session = sessionBySongKey[canonicalSongIdentityKey(recentSong)]
                ?: sessionBySongId[recentSong.id.value]
            val engagementMultiplier = when {
                session == null -> 1.0f
                session.qualifyingPlayCount > 0 || session.totalListenedMs >= 30_000L -> {
                    1.0f + (ln(1.0 + session.qualifyingPlayCount.coerceAtLeast(1)) / ln(5.0)).toFloat().coerceIn(0.15f, 0.45f)
                }
                session.playCount > 0 && session.totalListenedMs < 15_000L -> 0.25f
                else -> 0.85f
            }

            val seedWeight = ((0.60f * rankDecay) + (0.25f * timeDecay) + freqBoost) * engagementMultiplier
            accumulateSeed(recentSong, seedWeight)
        }

        // 3. Qualifying playback sessions even when song is not in current top-N recent snapshot
        for (signal in sessionBySongId.values) {
            val isAlreadySeeded = recentlyPlayed.any { it.id.value == signal.songId } ||
                resolvedFavorites.any { it.id.value == signal.songId }
            if (isAlreadySeeded) continue
            val engagement = when {
                signal.qualifyingPlayCount > 0 || signal.totalListenedMs >= 30_000L -> {
                    0.45f + (ln(1.0 + signal.qualifyingPlayCount.coerceAtLeast(1)) / ln(6.0)).toFloat().coerceIn(0f, 0.35f)
                }
                else -> 0f
            }
            if (engagement <= 0f) continue
            val artists = extractNormalizedArtistsFromRaw(signal.artist)
            artists.primary?.let { p ->
                artistAffinity[p] = (artistAffinity[p] ?: 0f) + engagement
            }
            normalizeAlbumKey(signal.album)?.let { a ->
                albumAffinity[a] = (albumAffinity[a] ?: 0f) + (engagement * 0.5f)
            }
        }

        // 4. Playlist context (secondary signal)
        for (pSong in playlistSongs) {
            val artists = extractNormalizedArtists(pSong)
            artists.primary?.let { playlistArtistAffinity[it] = (playlistArtistAffinity[it] ?: 0f) + 1f }
            for (g in pSong.effectiveGenres()) {
                val gKey = g.lowercase()
                if (gKey !in IGNORED_GENRES) {
                    playlistGenreAffinity[gKey] = (playlistGenreAffinity[gKey] ?: 0f) + 1f
                }
            }
        }

        val maxArtist = artistAffinity.values.maxOrNull()?.coerceAtLeast(1e-4f) ?: 1f
        val maxGenre = genreAffinity.values.maxOrNull()?.coerceAtLeast(1e-4f) ?: 1f
        val maxAlbum = albumAffinity.values.maxOrNull()?.coerceAtLeast(1e-4f) ?: 1f
        val maxPlaylistArtist = playlistArtistAffinity.values.maxOrNull()?.coerceAtLeast(1e-4f) ?: 1f
        val maxPlaylistGenre = playlistGenreAffinity.values.maxOrNull()?.coerceAtLeast(1e-4f) ?: 1f

        val targetDurationMs = if (weightedDurationWeight > 0.0) weightedDurationSum / weightedDurationWeight else 0.0
        val targetYear = if (weightedYearWeight > 0.0) weightedYearSum / weightedYearWeight else 0.0

        return candidates.map { candidate ->
            val candArtists = extractNormalizedArtists(candidate)
            val candGenres = candidate.effectiveGenres().map { it.lowercase() }.filter { it !in IGNORED_GENRES }
            val candAlbumKey = normalizeAlbumKey(candidate.album)

            // Genre affinity (0..0.35)
            val genreRatio = if (candGenres.isEmpty() || genreAffinity.isEmpty()) {
                0f
            } else {
                val best = candGenres.maxOfOrNull { (genreAffinity[it] ?: 0f) / maxGenre } ?: 0f
                val avg = candGenres.map { (genreAffinity[it] ?: 0f) / maxGenre }.average().toFloat()
                (0.7f * best + 0.3f * avg).coerceIn(0f, 1f)
            }
            val genreScore = genreRatio * 0.35f

            // Artist affinity (0..0.25)
            val primaryArtistRatio = candArtists.primary?.let { (artistAffinity[it] ?: 0f) / maxArtist } ?: 0f
            val featuredArtistRatio = candArtists.featured.maxOfOrNull { (artistAffinity[it] ?: 0f) / maxArtist } ?: 0f
            val artistRatio = maxOf(primaryArtistRatio, featuredArtistRatio * 0.65f).coerceIn(0f, 1f)
            val artistScore = artistRatio * 0.25f

            // Discovery balance bonus (0..0.15): reward genre-matching tracks from fresh/non-dominant artists
            val discoveryBonus = if (genreRatio > 0f && primaryArtistRatio < 0.35f) {
                genreRatio * (1f - primaryArtistRatio) * 0.15f
            } else {
                0f
            }

            // Playlist context affinity (0..0.10)
            val inUserPlaylist = candidate.id.value in playlistSongIds ||
                canonicalProviderKey(candidate)?.let { it in playlistSongIds } == true
            val pArtistRatio = candArtists.primary?.let { (playlistArtistAffinity[it] ?: 0f) / maxPlaylistArtist } ?: 0f
            val pGenreRatio = candGenres.maxOfOrNull { (playlistGenreAffinity[it] ?: 0f) / maxPlaylistGenre } ?: 0f
            val playlistScore = (
                (if (inUserPlaylist) 0.04f else 0f) +
                    (maxOf(pArtistRatio, pGenreRatio) * 0.06f)
                ).coerceAtMost(0.10f)

            // Conservative duration proximity (0..0.08)
            val durationScore = if (candidate.durationMs > 0L && targetDurationMs > 0.0) {
                val ratio = candidate.durationMs.toDouble() / targetDurationMs
                when {
                    ratio in 0.75..1.35 -> 0.08f
                    ratio in 0.55..1.65 -> 0.04f
                    else -> 0f
                }
            } else {
                0f
            }

            // Secondary album & release-year affinity (0..0.07)
            val albumScore = if (candAlbumKey != null) {
                ((albumAffinity[candAlbumKey] ?: 0f) / maxAlbum).coerceIn(0f, 1f) * 0.04f
            } else {
                0f
            }
            val yearScore = if (candidate.year > 1900 && targetYear > 1900.0) {
                val diff = abs(candidate.year.toDouble() - targetYear)
                when {
                    diff <= 3.0 -> 0.03f
                    diff <= 7.0 -> 0.015f
                    else -> 0f
                }
            } else {
                0f
            }

            val total = genreScore + artistScore + discoveryBonus + playlistScore + durationScore + albumScore + yearScore
            ScoredCandidate(candidate, total)
        }.sortedWith(SCORED_COMPARATOR)
    }

    private fun scoreColdStart(
        candidates: List<Song>,
        playlistSongs: List<Song>,
        playlistSongIds: Set<String>
    ): List<ScoredCandidate> {
        val playlistArtists = playlistSongs.mapNotNull { extractNormalizedArtists(it).primary }.toSet()
        val playlistGenres = playlistSongs.flatMap { it.effectiveGenres() }.map { it.lowercase() }.toSet()

        val sortedDates = candidates.map { it.dateAdded }.distinct().sorted()
        val dateSpanIndex = (sortedDates.size - 1).coerceAtLeast(1)

        return candidates.map { candidate ->
            var score = 0f

            val inPlaylist = candidate.id.value in playlistSongIds ||
                canonicalProviderKey(candidate)?.let { it in playlistSongIds } == true
            if (inPlaylist) score += 0.35f

            val artists = extractNormalizedArtists(candidate)
            if (artists.primary != null && artists.primary in playlistArtists) score += 0.15f
            val candGenres = candidate.effectiveGenres().map { it.lowercase() }
            if (candGenres.any { it in playlistGenres }) score += 0.10f

            // Metadata quality (never rewards "Unknown" placeholders)
            if (candidate.artworkUri != null) score += 0.05f
            if (artists.primary != null) score += 0.05f
            if (candGenres.isNotEmpty() || normalizeAlbumKey(candidate.album) != null) score += 0.05f

            // Deterministic recency of addition
            if (candidate.dateAdded > 0L && sortedDates.size > 1) {
                val idx = sortedDates.indexOf(candidate.dateAdded).coerceAtLeast(0)
                score += (idx.toFloat() / dateSpanIndex.toFloat()) * 0.25f
            }

            ScoredCandidate(candidate, score)
        }.sortedWith(SCORED_COMPARATOR)
    }

    private fun selectDiverse(
        sorted: List<ScoredCandidate>,
        limit: Int
    ): List<Song> {
        if (sorted.isEmpty() || limit <= 0) return emptyList()
        val selected = ArrayList<Song>(limit.coerceAtMost(sorted.size))
        val selectedKeys = HashSet<String>(limit)
        val artistCounts = HashMap<String, Int>()
        val albumCounts = HashMap<String, Int>()

        // Pass 1: Strict artist (<= 2) and album (<= 2) diversity, including unknown placeholders
        for ((song, _) in sorted) {
            if (selected.size >= limit) break
            val key = canonicalSongIdentityKey(song)
            if (key in selectedKeys) continue
            val artistBucket = diversityArtistBucket(song)
            val albumBucket = diversityAlbumBucket(song)
            if ((artistCounts[artistBucket] ?: 0) >= MAX_PER_ARTIST) continue
            if ((albumCounts[albumBucket] ?: 0) >= MAX_PER_ALBUM) continue

            selected.add(song)
            selectedKeys.add(key)
            artistCounts[artistBucket] = (artistCounts[artistBucket] ?: 0) + 1
            albumCounts[albumBucket] = (albumCounts[albumBucket] ?: 0) + 1
        }

        // Pass 2: Relax album cap while keeping artist cap <= 2
        if (selected.size < limit) {
            for ((song, _) in sorted) {
                if (selected.size >= limit) break
                val key = canonicalSongIdentityKey(song)
                if (key in selectedKeys) continue
                val artistBucket = diversityArtistBucket(song)
                if ((artistCounts[artistBucket] ?: 0) >= MAX_PER_ARTIST) continue

                selected.add(song)
                selectedKeys.add(key)
                artistCounts[artistBucket] = (artistCounts[artistBucket] ?: 0) + 1
            }
        }

        // Pass 3: Fill remaining slots strictly preserving uniqueness when candidate artists are scarce
        if (selected.size < limit) {
            for ((song, _) in sorted) {
                if (selected.size >= limit) break
                val key = canonicalSongIdentityKey(song)
                if (selectedKeys.add(key)) {
                    selected.add(song)
                }
            }
        }

        return selected
    }

    private fun recencyDecayFactor(ageMs: Long): Float {
        if (ageMs <= 0L) return 1f
        val ageDays = ageMs.toDouble() / MILLIS_PER_DAY
        return (1.0 / (1.0 + ageDays / 7.0)).toFloat().coerceIn(0.25f, 1f)
    }

    private data class ParsedArtists(
        val primary: String?,
        val featured: List<String>
    )

    private fun extractNormalizedArtists(song: Song): ParsedArtists {
        val primaryParsed = extractNormalizedArtistsFromRaw(song.artist)
        val albumArtistClean = LocalMusicSource.normalizeMetadataName(song.albumArtist, "")
            .takeIf { it.isNotBlank() && it.lowercase() !in PLACEHOLDER_ARTISTS }
            ?.lowercase()
        return if (primaryParsed.primary == null && albumArtistClean != null) {
            ParsedArtists(primary = albumArtistClean, featured = primaryParsed.featured)
        } else {
            primaryParsed
        }
    }

    private fun extractNormalizedArtistsFromRaw(raw: String?): ParsedArtists {
        val cleanedRaw = LocalMusicSource.normalizeMetadataName(raw, "")
        if (cleanedRaw.isBlank() || cleanedRaw.lowercase() in PLACEHOLDER_ARTISTS) {
            return ParsedArtists(primary = null, featured = emptyList())
        }
        val tokens = ARTIST_SPLIT_REGEX.split(cleanedRaw)
            .mapNotNull { part ->
                val clean = LocalMusicSource.normalizeMetadataName(part, "")
                clean.takeIf { it.isNotBlank() && it.lowercase() !in PLACEHOLDER_ARTISTS }?.lowercase()
            }
            .distinct()
        if (tokens.isEmpty()) return ParsedArtists(primary = null, featured = emptyList())
        return ParsedArtists(
            primary = tokens.first(),
            featured = tokens.drop(1)
        )
    }

    private fun normalizeAlbumKey(rawAlbum: String?): String? {
        val cleaned = LocalMusicSource.normalizeMetadataName(rawAlbum, "")
        if (cleaned.isBlank() || cleaned.equals("unknown album", ignoreCase = true)) return null
        return cleaned.lowercase()
    }

    private fun diversityArtistBucket(song: Song): String =
        extractNormalizedArtists(song).primary ?: UNKNOWN_ARTIST_BUCKET

    private fun diversityAlbumBucket(song: Song): String =
        normalizeAlbumKey(song.album) ?: UNKNOWN_ALBUM_BUCKET

    companion object {
        const val DEFAULT_LIMIT = 8
        const val MAX_PER_ARTIST = 2
        const val MAX_PER_ALBUM = 2
        private const val HISTORY_SIGNAL_LIMIT = 100
        private const val SESSION_SIGNAL_LIMIT = 200
        private const val MAX_HISTORY_EXCLUSION = 50
        private const val CONSERVATIVE_DURATION_TOLERANCE_MS = 5_000L
        private const val MILLIS_PER_DAY = 86_400_000.0
        private const val UNKNOWN_ARTIST_BUCKET = "__unknown_artist__"
        private const val UNKNOWN_ALBUM_BUCKET = "__unknown_album__"

        private val ARTIST_SPLIT_REGEX = Regex(
            "\\s+(?:feat\\.?|ft\\.?|featuring|with|x)\\s+|\\s*[,&/;]\\s*",
            RegexOption.IGNORE_CASE
        )

        private val PLACEHOLDER_ARTISTS = setOf(
            "unknown",
            "<unknown>",
            "unknown artist",
            "various",
            "various artists"
        )

        private val IGNORED_GENRES = setOf(
            "unknown",
            "<unknown>",
            "unknown genre",
            "music",
            "audio",
            "other",
            "none",
            "n/a",
            "na"
        )

        private val SCORED_COMPARATOR = compareByDescending<ScoredCandidate> { it.score }
            .thenByDescending { it.song.dateAdded }
            .thenBy { it.song.title.lowercase() }
            .thenBy { it.song.id.value }

        fun canonicalProviderKey(song: Song): String? {
            val pid = ProviderFormatter.canonicalProviderId(song.providerId)
            val ptid = song.providerTrackId?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (pid.isEmpty()) return null
            return "$pid:$ptid"
        }

        fun normalizeCompositeProviderId(rawId: String): String? {
            if (rawId.isBlank()) return null
            val stripped = when {
                rawId.startsWith("full:", ignoreCase = true) -> rawId.substring(5)
                rawId.startsWith("online:", ignoreCase = true) -> rawId.substring(7)
                rawId.startsWith("preview:", ignoreCase = true) -> rawId.substring(8)
                rawId.contains(":") &&
                    !rawId.startsWith("file:", ignoreCase = true) &&
                    !rawId.startsWith("content:", ignoreCase = true) &&
                    !rawId.startsWith("http:", ignoreCase = true) &&
                    !rawId.startsWith("https:", ignoreCase = true) -> rawId
                else -> return null
            }
            val pid = ProviderFormatter.canonicalProviderId(stripped.substringBefore(":"))
            val ptid = stripped.substringAfter(":", "").trim()
            if (pid.isEmpty() || ptid.isEmpty()) return null
            return "$pid:$ptid"
        }

        fun canonicalSongIdentityKey(song: Song): String {
            canonicalProviderKey(song)?.let { return "p:$it" }
            return "id:${song.id.value}"
        }

        /**
         * Conservative identity check matching:
         * 1. Canonical providerId + providerTrackId
         * 2. Direct / prefixed MediaId equivalence
         * 3. Conservative normalized title + primary artist (+ duration & album guards) ONLY when
         *    stronger provider identity is unavailable on at least one side.
         */
        fun areSameRecording(a: Song, b: Song): Boolean {
            if (a.id.value == b.id.value) return true

            val provA = canonicalProviderKey(a)
            val provB = canonicalProviderKey(b)
            if (provA != null && provB != null) {
                return provA.equals(provB, ignoreCase = true)
            }

            if (a.matchesFavoriteIds(setOf(b.id)) || b.matchesFavoriteIds(setOf(a.id))) {
                return true
            }

            val titleA = DownloadedMediaDataSource.canonicalTitleKey(a.title)
            val titleB = DownloadedMediaDataSource.canonicalTitleKey(b.title)
            if (titleA.isBlank() || titleA != titleB) return false

            val artistA = DownloadedMediaDataSource.canonicalPrimaryArtistKey(a.artist)
            val artistB = DownloadedMediaDataSource.canonicalPrimaryArtistKey(b.artist)
            if (artistA.isBlank() || artistB.isBlank() || artistA != artistB) return false

            if (a.durationMs > 0L && b.durationMs > 0L) {
                if (abs(a.durationMs - b.durationMs) > CONSERVATIVE_DURATION_TOLERANCE_MS) {
                    return false
                }
            }

            val albumA = LocalMusicSource.normalizeMetadataName(a.album, "")
                .takeIf { it.isNotBlank() && !it.equals("unknown album", ignoreCase = true) }
                ?.let(DownloadedMediaDataSource::canonicalTitleKey)
            val albumB = LocalMusicSource.normalizeMetadataName(b.album, "")
                .takeIf { it.isNotBlank() && !it.equals("unknown album", ignoreCase = true) }
                ?.let(DownloadedMediaDataSource::canonicalTitleKey)
            if (albumA != null && albumB != null && albumA != albumB) {
                return false
            }

            return true
        }
    }
}
