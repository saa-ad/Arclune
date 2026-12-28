import { BackendApiClient } from './BackendApiClient';
import { AudiusApiClient } from './AudiusApiClient';
import { ITunesApiClient } from './ITunesApiClient';
import { JamendoApiClient } from './JamendoApiClient';
import { ArchiveOrgApiClient } from './ArchiveOrgApiClient';
import { CompositeSearchResults, ProviderStatus } from './ApiTypes';
import { Track } from '../../types';

export interface ProviderSearchOptions {
  providerFilter?: string; // 'all' | 'jiosaavn' | 'audius' | 'itunes' | 'jamendo' | 'internet_archive' | 'musopen' | 'kugou' | 'netease'
  limitPerProvider?: number;
  signal?: AbortSignal;
}

export class ProviderService {
  readonly backendClient: BackendApiClient;
  readonly audiusClient: AudiusApiClient;
  readonly itunesClient: ITunesApiClient;
  readonly jamendoClient: JamendoApiClient;
  readonly archiveOrgClient: ArchiveOrgApiClient;

  constructor(
    backendClient: BackendApiClient = new BackendApiClient(),
    audiusClient: AudiusApiClient = new AudiusApiClient(),
    itunesClient: ITunesApiClient = new ITunesApiClient(),
    jamendoClient: JamendoApiClient = new JamendoApiClient(),
    archiveOrgClient: ArchiveOrgApiClient = new ArchiveOrgApiClient()
  ) {
    this.backendClient = backendClient;
    this.audiusClient = audiusClient;
    this.itunesClient = itunesClient;
    this.jamendoClient = jamendoClient;
    this.archiveOrgClient = archiveOrgClient;
  }

  /**
   * Check backend server health.
   */
  async checkBackendHealth(signal?: AbortSignal) {
    return this.backendClient.getHealth(signal);
  }

  /**
   * Fetch trending catalog tracks across supported providers (Audius, Jamendo, Archive.org).
   */
  async getTrending(limit: number = 10, genre?: string, signal?: AbortSignal): Promise<Track[]> {
    try {
      // Prioritize Audius trending
      const audiusTracks = await this.audiusClient.getTrending(limit, genre, signal);
      if (audiusTracks.length > 0) return audiusTracks;
    } catch (err: any) {
      console.warn('[ProviderService] Audius trending failed, trying Jamendo fallback:', err.message);
    }

    try {
      // Fallback to Jamendo trending
      const jamendoTracks = await this.jamendoClient.getTrending(limit, signal);
      if (jamendoTracks.length > 0) return jamendoTracks;
    } catch (err: any) {
      console.warn('[ProviderService] Jamendo trending failed:', err.message);
    }

    return [];
  }

  /**
   * Fetch top chart hits (supported via Apple Music / iTunes charts feed).
   */
  async getTopCharts(limit: number = 10, signal?: AbortSignal): Promise<Track[]> {
    return this.itunesClient.getTopCharts(limit, signal);
  }

  /**
   * Search across multiple music providers concurrently with strict failure isolation.
   * A failure in one provider never aborts other providers.
   */
  async searchAll(query: string, options: ProviderSearchOptions = {}): Promise<CompositeSearchResults> {
    const trimmed = query.trim();
    if (!trimmed) {
      return {
        tracks: [],
        providerStatuses: {},
        totalCount: 0,
        isPartial: false
      };
    }

    const filter = (options.providerFilter || 'all').toLowerCase();
    const limit = options.limitPerProvider || (filter === 'all' ? 10 : 30);
    const signal = options.signal;

    // Define provider tasks based on filter
    const tasks: Array<{
      id: string;
      name: string;
      run: () => Promise<Track[]>;
    }> = [];

    if (filter === 'all' || filter === 'jiosaavn') {
      tasks.push({
        id: 'jiosaavn',
        name: 'JioSaavn',
        run: () => this.backendClient.search(trimmed, limit, signal, 'jiosaavn')
      });
    }

    if (filter === 'all' || filter === 'audius') {
      tasks.push({
        id: 'audius',
        name: 'Audius',
        run: () => this.audiusClient.search(trimmed, limit, signal)
      });
    }

    if (filter === 'all' || filter === 'jamendo') {
      tasks.push({
        id: 'jamendo',
        name: 'Jamendo',
        run: () => this.jamendoClient.search(trimmed, limit, signal)
      });
    }

    if (filter === 'all' || filter === 'internet_archive' || filter === 'archiveorg') {
      tasks.push({
        id: 'internet_archive',
        name: 'Internet Archive',
        run: () => this.archiveOrgClient.search(trimmed, limit, signal)
      });
    }

    if (filter === 'musopen') {
      tasks.push({
        id: 'musopen',
        name: 'Musopen',
        run: () => this.archiveOrgClient.searchMusopen(trimmed, limit, signal)
      });
    }

    if (filter === 'kugou') {
      tasks.push({
        id: 'kugou',
        name: 'KuGou Music',
        run: () => this.backendClient.search(trimmed, limit, signal, 'kugou')
      });
    }

    if (filter === 'netease') {
      tasks.push({
        id: 'netease',
        name: 'NetEase Music',
        run: () => this.backendClient.search(trimmed, limit, signal, 'netease')
      });
    }

    if (filter === 'all' || filter === 'itunes') {
      tasks.push({
        id: 'itunes',
        name: 'iTunes',
        run: () => this.itunesClient.search(trimmed, limit, signal)
      });
    }

    // Execute concurrently using Promise.allSettled for complete isolation
    const providerStatuses: Record<string, ProviderStatus> = {};
    const aggregatedTracks: Track[] = [];
    let hasFailure = false;

    const startTimes = new Map<string, number>();
    tasks.forEach(t => startTimes.set(t.id, performance.now()));

    const results = await Promise.allSettled(tasks.map(t => t.run()));

    results.forEach((res, index) => {
      const task = tasks[index];
      const startTime = startTimes.get(task.id) || performance.now();
      const elapsed = Math.round(performance.now() - startTime);

      if (res.status === 'fulfilled') {
        const tracks = res.value;
        providerStatuses[task.id] = {
          providerId: task.id,
          providerName: task.name,
          success: true,
          count: tracks.length,
          durationMs: elapsed
        };
        aggregatedTracks.push(...tracks);
      } else {
        hasFailure = true;
        const errMessage = res.reason?.message || 'Unknown network error';
        providerStatuses[task.id] = {
          providerId: task.id,
          providerName: task.name,
          success: false,
          count: 0,
          error: errMessage,
          durationMs: elapsed
        };
        console.warn(`[ProviderService] Provider '${task.name}' failed: ${errMessage}`);
      }
    });

    // Deduplicate results while preserving provider variety and version distinctions
    const deduplicatedTracks = this.deduplicateTracks(aggregatedTracks);

    return {
      tracks: deduplicatedTracks,
      providerStatuses,
      totalCount: deduplicatedTracks.length,
      isPartial: hasFailure && deduplicatedTracks.length > 0
    };
  }

  /**
   * Authoritative dynamic stream URL resolution for playback.
   * If track.streamUri is missing or expired, resolves a fresh direct playable stream
   * from the appropriate provider adapter or performs intelligent fallback matching.
   */
  async resolveTrackStream(track: Track, signal?: AbortSignal): Promise<Track | null> {
    if (!track) return null;

    const provider = (track.provider || '').toLowerCase();
    const trackId = track.providerTrackId || track.id.replace(/^[^:]+:/, '');

    // 1. Direct provider routing
    try {
      if (provider === 'jiosaavn' && trackId) {
        const fresh = await this.backendClient.getTrack('jiosaavn', trackId, signal);
        if (fresh?.streamUri) {
          return {
            ...track,
            streamUri: fresh.streamUri,
            artworkUrl: fresh.artworkUrl || track.artworkUrl,
            durationMs: fresh.durationMs || track.durationMs,
            playbackType: 'full'
          };
        }
      }

      if (provider === 'kugou' && trackId) {
        const fresh = await this.backendClient.getTrack('kugou', trackId, signal);
        if (fresh?.streamUri) {
          return {
            ...track,
            streamUri: fresh.streamUri,
            artworkUrl: fresh.artworkUrl || track.artworkUrl,
            durationMs: fresh.durationMs || track.durationMs,
            playbackType: 'full'
          };
        }
      }

      if (provider === 'netease' && trackId) {
        const fresh = await this.backendClient.getTrack('netease', trackId, signal);
        if (fresh?.streamUri) {
          return {
            ...track,
            streamUri: fresh.streamUri,
            artworkUrl: fresh.artworkUrl || track.artworkUrl,
            durationMs: fresh.durationMs || track.durationMs,
            playbackType: 'full'
          };
        }
      }

      if (provider === 'jamendo' && trackId) {
        const fresh = await this.jamendoClient.getTrack(trackId, signal);
        if (fresh?.streamUri) {
          return {
            ...track,
            streamUri: fresh.streamUri,
            artworkUrl: fresh.artworkUrl || track.artworkUrl,
            durationMs: fresh.durationMs || track.durationMs,
            playbackType: 'full'
          };
        }
      }

      if ((provider === 'internet_archive' || provider === 'archiveorg' || provider === 'musopen') && trackId) {
        const fresh = await this.archiveOrgClient.getTrack(trackId, provider, signal);
        if (fresh?.streamUri) {
          return {
            ...track,
            streamUri: fresh.streamUri,
            artworkUrl: fresh.artworkUrl || track.artworkUrl,
            durationMs: fresh.durationMs || track.durationMs,
            playbackType: 'full'
          };
        }
      }

      if (provider === 'audius' && trackId) {
        const fresh = await this.audiusClient.getTrack(trackId, signal);
        if (fresh?.streamUri) {
          return {
            ...track,
            streamUri: fresh.streamUri,
            artworkUrl: fresh.artworkUrl || track.artworkUrl,
            durationMs: fresh.durationMs || track.durationMs,
            playbackType: 'full'
          };
        }
      }

      if (provider === 'itunes') {
        if (track.previewUrl || track.streamUri) {
          return {
            ...track,
            streamUri: track.previewUrl || track.streamUri,
            playbackType: 'preview'
          };
        }
      }
    } catch (err: any) {
      console.warn(`[ProviderService] Direct resolution failed for ${track.id}:`, err.message);
    }

    // 2. Stable direct stream preservation (for verified permanent direct endpoints like Archive.org)
    if (
      (provider === 'internet_archive' || provider === 'archiveorg' || provider === 'musopen') &&
      track.streamUri &&
      (track.streamUri.startsWith('http://') || track.streamUri.startsWith('https://'))
    ) {
      return track;
    }

    // 3. Fallback matching ONLY for unmapped/local tracks without a known provider.
    // Strictly validates title and artist to prevent silent audio substitution of unrelated songs.
    if ((!provider || provider === 'local') && track.title && track.title !== 'Unknown Title') {
      try {
        const searchQuery = `${track.title} ${track.artist || ''}`.trim();
        const searchResults = await this.searchAll(searchQuery, {
          providerFilter: 'all',
          limitPerProvider: 3,
          signal
        });

        const normTargetTitle = this.normalizeTitle(track.title);
        const normTargetArtist = this.normalizeArtist(track.artist || '');

        const validMatch = searchResults.tracks.find(candidate => {
          if (!candidate.streamUri && !candidate.previewUrl) return false;
          const normCandidateTitle = this.normalizeTitle(candidate.title);
          const normCandidateArtist = this.normalizeArtist(candidate.artist || '');

          const titleMatches =
            normCandidateTitle === normTargetTitle ||
            normCandidateTitle.includes(normTargetTitle) ||
            normTargetTitle.includes(normCandidateTitle);

          const artistMatches =
            !normTargetArtist ||
            normCandidateArtist === normTargetArtist ||
            normCandidateArtist.includes(normTargetArtist) ||
            normTargetArtist.includes(normCandidateArtist);

          return titleMatches && artistMatches;
        });

        if (validMatch) {
          return {
            ...track,
            provider: validMatch.provider,
            providerTrackId: validMatch.providerTrackId,
            streamUri: validMatch.streamUri || validMatch.previewUrl,
            artworkUrl: track.artworkUrl || validMatch.artworkUrl,
            durationMs: track.durationMs || validMatch.durationMs,
            playbackType: validMatch.playbackType || 'full'
          };
        }
      } catch (fallbackErr: any) {
        console.warn(`[ProviderService] Fallback search matching failed for "${track.title}":`, fallbackErr.message);
      }
    }

    return null;
  }

  /**
   * Dedicated JioSaavn-only stream refresh for expired-stream recovery.
   * Strictly preserves original track identity, title, artist, album, and provider.
   * Resolves only via backend JioSaavn provider. Never performs searchAll or cross-provider fallback.
   */
  async refreshJioSaavnTrackStream(track: Track, signal?: AbortSignal): Promise<Track | null> {
    if (!track) return null;

    const provider = (track.provider || '').toLowerCase();
    const isJioSaavn = provider === 'jiosaavn' || track.id.startsWith('jiosaavn:');
    if (!isJioSaavn) {
      return null;
    }

    const trackId = track.providerTrackId || track.id.replace(/^jiosaavn:/, '');
    if (!trackId) return null;

    try {
      const fresh = await this.backendClient.getTrack('jiosaavn', trackId, signal);
      if (
        fresh?.streamUri &&
        typeof fresh.streamUri === 'string' &&
        (fresh.streamUri.startsWith('http://') || fresh.streamUri.startsWith('https://'))
      ) {
        return {
          ...track,
          provider: 'jiosaavn',
          providerTrackId: fresh.providerTrackId || track.providerTrackId || trackId,
          streamUri: fresh.streamUri,
          artworkUrl: fresh.artworkUrl || track.artworkUrl,
          durationMs: fresh.durationMs || track.durationMs,
          playbackType: 'full'
        };
      }
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      console.warn(`[ProviderService] refreshJioSaavnTrackStream failed for ${track.id}:`, err.message);
    }

    return null;
  }

  /**
   * Deduplicate tracks across providers while preserving distinct recordings
   * (e.g. distinguishing live, acoustic, remix, or different versions).
   */
  private deduplicateTracks(tracks: Track[]): Track[] {
    const seenStableIds = new Set<string>();
    const seenSignatures = new Map<string, Track>();
    const result: Track[] = [];

    for (const t of tracks) {
      // Rule 1: Exact stable ID deduplication
      if (seenStableIds.has(t.id)) {
        continue;
      }
      seenStableIds.add(t.id);

      // Rule 2: Title and Artist signature deduplication
      // Only merge if the recordings are identical versions
      const normTitle = this.normalizeTitle(t.title);
      const normArtist = this.normalizeArtist(t.artist);
      const signature = `${normTitle}:::${normArtist}`;

      const existing = seenSignatures.get(signature);
      if (existing) {
        // If existing is preview-only and incoming is full playback, upgrade to incoming!
        if (existing.playbackType === 'preview' && t.playbackType === 'full') {
          const idx = result.indexOf(existing);
          if (idx !== -1) {
            result[idx] = t;
            seenSignatures.set(signature, t);
          }
        }
        // Otherwise skip duplicate
        continue;
      }

      seenSignatures.set(signature, t);
      result.push(t);
    }

    return result;
  }

  private normalizeTitle(title: string): string {
    return (title || '')
      .toLowerCase()
      .replace(/\s*[\(\[](official\s*(music\s*)?video|audio|lyrics|hd|4k|hq)[\)\]]/gi, '')
      .replace(/[^\w\s]/gi, '')
      .replace(/\s+/g, ' ')
      .trim();
  }

  private normalizeArtist(artist: string): string {
    return (artist || '')
      .toLowerCase()
      .split(/[,&/]/)[0]
      .replace(/[^\w\s]/gi, '')
      .replace(/\s+/g, ' ')
      .trim();
  }
}

// Global singleton instance for easy import across views
export const providerService = new ProviderService();
