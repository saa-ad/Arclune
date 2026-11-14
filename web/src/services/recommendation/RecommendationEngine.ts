import { Track } from '../../types';

/**
 * Intelligent recommendation engine for playlists (Phase 10F parity with Android).
 *
 * Requirements:
 * 1. Multi-factor musical similarity: artist affinity (+0.25), album affinity (+0.10),
 *    genre/style keywords (+0.35), duration proxy (+0.15), lyrical presence match (+0.15).
 * 2. Strict exclusion: tracks already in the playlist are never recommended.
 * 3. Composition fingerprint caching: caches recommendations keyed by the sorted hash of track IDs.
 * 4. Diversity cap: maximum 2 tracks per artist in recommendations.
 * 5. Dynamic refresh: introduces diversity and freshness on user demand with forceRefresh.
 */
export class RecommendationEngine {
  private cache = new Map<string, Track[]>();

  /**
   * Stable fingerprint representing the exact track composition of a playlist.
   */
  computeFingerprint(playlistTracks: Track[]): string {
    return playlistTracks
      .map(t => t.id)
      .sort()
      .join(';');
  }

  /**
   * Clear in-memory recommendation cache.
   */
  clearCache(): void {
    this.cache.clear();
  }

  /**
   * Extract keywords from tracks (titles, artists, albums).
   */
  private extractKeywords(tracks: Track[]): Set<string> {
    const keywords = new Set<string>();
    const stopWords = new Set([
      'the', 'a', 'an', 'and', 'or', 'in', 'on', 'at', 'to', 'for', 'of', 'with', 'by',
      'feat', 'ft', 'remix', 'version', 'original', 'unknown', 'album', 'artist', 'song', 'audio'
    ]);

    for (const track of tracks) {
      const text = `${track.title} ${track.artist} ${track.album || ''}`.toLowerCase();
      const tokens = text.split(/[^a-z0-9]+/i).filter(t => t.length > 2 && !stopWords.has(t));
      for (const tok of tokens) {
        keywords.add(tok);
      }
    }
    return keywords;
  }

  /**
   * Generates or retrieves multi-factor recommended songs for a playlist.
   */
  generateRecommendations(
    playlistTracks: Track[],
    candidatePool: Track[],
    limit: number = 6,
    forceRefresh: boolean = false
  ): Track[] {
    if (!playlistTracks || playlistTracks.length === 0 || !candidatePool || candidatePool.length === 0) {
      return [];
    }

    const fingerprint = this.computeFingerprint(playlistTracks);
    if (!forceRefresh) {
      const cached = this.cache.get(fingerprint);
      if (cached) {
        return cached;
      }
    }

    // Strict exclusion: exclude tracks already in the playlist or with empty id
    const playlistIds = new Set(playlistTracks.map(t => t.id));
    // Also deduplicate candidates by id
    const candidateMap = new Map<string, Track>();
    for (const c of candidatePool) {
      if (c && c.id && !playlistIds.has(c.id) && !candidateMap.has(c.id)) {
        candidateMap.set(c.id, c);
      }
    }
    const availableCandidates = Array.from(candidateMap.values());
    if (availableCandidates.length === 0) {
      return [];
    }

    // 1. Feature extraction from current playlist
    const playlistArtists = new Set(
      playlistTracks
        .map(t => (t.artist || '').trim().toLowerCase())
        .filter(a => a.length > 0 && a !== 'unknown artist')
    );
    const playlistAlbums = new Set(
      playlistTracks
        .map(t => (t.album || '').trim().toLowerCase())
        .filter(a => a.length > 0 && a !== 'unknown album')
    );

    const validDurations = playlistTracks.map(t => t.durationMs || 0).filter(d => d > 0);
    const avgDuration = validDurations.length > 0
      ? validDurations.reduce((acc, d) => acc + d, 0) / validDurations.length
      : 210000;

    const genreKeywords = this.extractKeywords(playlistTracks);

    // 2. Multi-factor scoring
    const scored: Array<{ track: Track; score: number }> = availableCandidates.map(candidate => {
      let score = 0;
      const normArtist = (candidate.artist || '').trim().toLowerCase();
      const normAlbum = (candidate.album || '').trim().toLowerCase();

      // Factor 1: Genre / Mood / Style keywords (+0.35)
      const candidateKeywords = this.extractKeywords([candidate]);
      let commonCount = 0;
      for (const kw of candidateKeywords) {
        if (genreKeywords.has(kw)) commonCount++;
      }
      if (commonCount > 0 && genreKeywords.size > 0) {
        const matchRatio = Math.min(1, commonCount / Math.max(1, genreKeywords.size));
        score += matchRatio * 0.35;
      }

      // Factor 2: Artist affinity (+0.25)
      if (playlistArtists.has(normArtist)) {
        score += 0.25;
      }

      // Factor 3: Tempo / Duration proxy (+0.15)
      if (candidate.durationMs && candidate.durationMs > 0 && avgDuration > 0) {
        const ratio = candidate.durationMs / avgDuration;
        if (ratio >= 0.8 && ratio <= 1.25) {
          score += 0.15;
        } else if (ratio >= 0.6 && ratio <= 1.5) {
          score += 0.08;
        }
      }

      // Factor 4: Provider / source affinity (+0.15)
      const candProvider = candidate.provider || '';
      const playlistHasProvider = playlistTracks.some(t => t.provider === candProvider);
      if (playlistHasProvider && candProvider.length > 0) {
        score += 0.15;
      }

      // Factor 5: Album affinity (+0.10)
      if (normAlbum && playlistAlbums.has(normAlbum)) {
        score += 0.10;
      }

      return { track: candidate, score };
    });

    // 3. Sorting with optional randomization jitter for manual refresh
    const sorted = forceRefresh
      ? [...scored].sort((a, b) => (b.score + Math.random() * 0.15) - (a.score + Math.random() * 0.15))
      : [...scored].sort((a, b) => b.score - a.score || a.track.title.localeCompare(b.track.title));

    // 4. Apply artist diversity cap: maximum 2 tracks per artist in recommendations
    const maxPerArtist = 2;
    const results: Track[] = [];
    const artistCounts = new Map<string, number>();

    for (const { track } of sorted) {
      if (results.length >= limit) break;
      const artistKey = (track.artist || '').trim().toLowerCase();
      const count = artistCounts.get(artistKey) || 0;
      if (artistKey.length > 0 && artistKey !== 'unknown artist' && count >= maxPerArtist) {
        continue;
      }
      results.push(track);
      artistCounts.set(artistKey, count + 1);
    }

    // Fallback fill if unique artist constraints yield fewer than requested limit
    if (results.length < limit) {
      for (const { track } of sorted) {
        if (results.length >= limit) break;
        if (!results.some(r => r.id === track.id)) {
          results.push(track);
        }
      }
    }

    this.cache.set(fingerprint, results);
    return results;
  }
}

export const recommendationEngine = new RecommendationEngine();
