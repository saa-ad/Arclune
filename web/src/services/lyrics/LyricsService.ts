import { Track } from '../../types';
import { LyricsData, LyricsMetadataQuery, LrcLibRawResponse, GetLyricsOptions } from './LyricsTypes';
import { LrcParser } from './LrcParser';
import { LrcLibClient } from './LrcLibClient';
import { BackendApiClient } from '../api/BackendApiClient';

export interface LyricsFallbackClient {
  getLyrics(providerId: string, trackId: string, signal?: AbortSignal): Promise<string | null>;
}

export class LyricsService {
  private readonly client: LrcLibClient;
  private readonly fallbackClient: LyricsFallbackClient;
  private readonly cache: Map<string, LyricsData>;
  private readonly inFlightRequests: Map<string, { promise: Promise<LyricsData>; controller: AbortController }>;
  private activeAbortController: AbortController | null = null;
  private activeTrackId: string | null = null;
  private readonly maxCacheSize: number;

  constructor(
    client: LrcLibClient = new LrcLibClient(),
    maxCacheSize: number = 50,
    fallbackClient?: LyricsFallbackClient
  ) {
    this.client = client;
    this.fallbackClient = fallbackClient || new BackendApiClient();
    this.cache = new Map();
    this.inFlightRequests = new Map();
    this.maxCacheSize = maxCacheSize;
  }

  /**
   * Clear in-memory lyrics cache.
   */
  clearCache(): void {
    this.cache.clear();
  }

  /**
   * Evict specific track from lyrics cache.
   */
  clearCached(trackId: string): void {
    this.cache.delete(trackId);
  }

  /**
   * Retrieve cached lyrics if present.
   */
  getCached(trackId: string): LyricsData | undefined {
    return this.cache.get(trackId);
  }

  /**
   * Strictly validates that the track belongs to JioSaavn and extracts the exact JioSaavn provider track ID.
   * - A track explicitly identifying itself as a non-JioSaavn provider is rejected, even if its ID starts with jiosaavn:.
   * - When provider metadata is present, it must agree with the JioSaavn identity.
   * - Only uses the ID prefix as a fallback identity signal when provider metadata is absent or empty.
   * - Rejects conflicting or malformed IDs.
   * - Preserves exact provider track IDs; never derives IDs from titles or artists.
   */
  extractJioSaavnTrackId(track: Track): string | null {
    if (!track) return null;

    const rawProvider = typeof track.provider === 'string' ? track.provider.trim().toLowerCase() : '';
    const hasProvider = rawProvider.length > 0;
    const trackIdStr = typeof track.id === 'string' ? track.id.trim() : '';

    // 1. If provider metadata is present, it must strictly agree with JioSaavn
    if (hasProvider && rawProvider !== 'jiosaavn') {
      return null;
    }

    // 2. If provider metadata is absent or empty, only use the ID prefix as a fallback identity signal
    const hasJioSaavnPrefix = trackIdStr.startsWith('jiosaavn:');
    if (!hasProvider && !hasJioSaavnPrefix) {
      return null;
    }

    // 3. Reject conflicting namespace prefixes in track.id (e.g. spotify:xxx when provider is jiosaavn)
    if (trackIdStr.includes(':') && !hasJioSaavnPrefix) {
      return null;
    }

    // 4. Extract candidate provider track ID
    const idTrackId = hasJioSaavnPrefix ? trackIdStr.slice('jiosaavn:'.length).trim() : '';
    const pTrackId = typeof track.providerTrackId === 'string' ? track.providerTrackId.trim() : '';

    // Reject conflicting IDs: if both are present, they must agree
    if (pTrackId && idTrackId && pTrackId !== idTrackId) {
      return null;
    }

    const candidate = pTrackId || idTrackId || (hasProvider && !trackIdStr.includes(':') ? trackIdStr : '');
    if (!candidate || !/^[a-zA-Z0-9_-]{1,64}$/.test(candidate)) {
      return null;
    }

    return candidate;
  }

  /**
   * Fetch lyrics for a track with in-flight deduplication, cancellation for stale tracks,
   * bounded memory caching, and distinction between genuine 404s and transient errors.
   */
  async getLyrics(track: Track, options?: GetLyricsOptions): Promise<LyricsData> {
    if (!track || !track.id) {
      return {
        status: 'not_found',
        trackId: '',
        provider: 'none'
      };
    }

    const { forceRefresh = false, signal: externalSignal } = options || {};

    // 1. Check in-memory cache unless force refresh requested
    if (!forceRefresh) {
      const cached = this.cache.get(track.id);
      if (cached) {
        return cached;
      }
    } else {
      this.cache.delete(track.id);
    }

    // 2. In-flight request deduplication: reuse existing promise only if NOT aborted
    const existingInFlight = this.inFlightRequests.get(track.id);
    if (!forceRefresh && existingInFlight && !existingInFlight.controller.signal.aborted) {
      return existingInFlight.promise;
    }

    // If forceRefresh is requested, abort any older in-flight request for this same track
    if (forceRefresh && existingInFlight) {
      existingInFlight.controller.abort();
    }

    // 3. Track switch: abort previous track request ONLY if switching to a DIFFERENT track
    if (this.activeTrackId && this.activeTrackId !== track.id && this.activeAbortController) {
      this.activeAbortController.abort();
      this.activeAbortController = null;
    }

    this.activeTrackId = track.id;
    const controller = new AbortController();
    this.activeAbortController = controller;

    // Connect external signal if caller provided one, with cleanup listener support
    let removeExternalAbortListener: (() => void) | null = null;
    if (externalSignal) {
      if (externalSignal.aborted) {
        return { status: 'idle', trackId: track.id, provider: 'none' };
      }
      const onAbort = () => controller.abort();
      externalSignal.addEventListener('abort', onAbort, { once: true });
      removeExternalAbortListener = () => {
        externalSignal.removeEventListener('abort', onAbort);
      };
    }

    const requestPromise = this.executeFetch(track, controller, options?.onRetry);
    const inFlightEntry = { promise: requestPromise, controller };
    this.inFlightRequests.set(track.id, inFlightEntry);

    try {
      const result = await requestPromise;
      return result;
    } finally {
      if (removeExternalAbortListener) {
        removeExternalAbortListener();
      }
      // Older request cleanup MUST NOT delete a newer request's entry
      const currentEntry = this.inFlightRequests.get(track.id);
      if (currentEntry === inFlightEntry) {
        this.inFlightRequests.delete(track.id);
      }
      if (this.activeAbortController === controller) {
        this.activeAbortController = null;
      }
    }
  }

  private async executeFetch(
    track: Track,
    controller: AbortController,
    onRetry?: (attempt: number, maxAttempts: number) => void
  ): Promise<LyricsData> {
    const query: LyricsMetadataQuery = {
      title: track.title,
      artist: track.artist,
      album: track.album,
      durationMs: track.durationMs
    };

    const maxAttempts = 3;
    let lastError: any = null;
    let lrclibRateLimited = false;

    for (let attempt = 1; attempt <= maxAttempts; attempt++) {
      if (controller.signal.aborted) {
        return { status: 'idle', trackId: track.id, provider: 'none' };
      }

      if (attempt > 1 && onRetry) {
        onRetry(attempt, maxAttempts);
      }

      try {
        // Step A: Exact match with all metadata
        let raw: LrcLibRawResponse | null = await this.client.getExact(query, controller.signal);

        if (controller.signal.aborted) {
          return { status: 'idle', trackId: track.id, provider: 'none' };
        }

        // Step B: Exact match without album/duration if step A returned 404
        if (!raw && !controller.signal.aborted) {
          raw = await this.client.getExact(
            {
              title: track.title,
              artist: track.artist
            },
            controller.signal
          );
        }

        if (controller.signal.aborted) {
          return { status: 'idle', trackId: track.id, provider: 'none' };
        }

        // Step C: Fuzzy search fallback if still not found
        if (!raw && !controller.signal.aborted) {
          raw = await this.client.search(query, controller.signal);
        }

        if (controller.signal.aborted) {
          return {
            status: 'idle',
            trackId: track.id,
            provider: 'none'
          };
        }

        // Step D: Transform raw response into normalized LyricsData
        const result = this.processRawResponse(raw, track.id);

        // If LRCLIB returned usable lyrics (synced, word_synced, plain, or instrumental), return immediately
        if (result.status !== 'not_found') {
          this.setCachedIfCurrent(track.id, result, controller);
          return result;
        }

        // LRCLIB returned not_found. Break out of retry loop to attempt fallback.
        break;
      } catch (err: any) {
        if (err.name === 'AbortError' || controller.signal.aborted) {
          return {
            status: 'idle',
            trackId: track.id,
            provider: 'none'
          };
        }

        lastError = err;

        if ((err as any).statusCode === 429) {
          lrclibRateLimited = true;
          // Rate limited: DO NOT spam retries, break out to attempt fallback
          break;
        }

        // If transient network or timeout error and attempts remain, back off and retry
        if (attempt < maxAttempts) {
          const backoffDelay = attempt === 1 ? 1500 : 3000;
          await new Promise(resolve => {
            const timer = setTimeout(resolve, backoffDelay);
            controller.signal.addEventListener(
              'abort',
              () => {
                clearTimeout(timer);
                resolve(undefined);
              },
              { once: true }
            );
          });

          if (controller.signal.aborted) {
            return { status: 'idle', trackId: track.id, provider: 'none' };
          }
          continue;
        }
      }
    }

    if (controller.signal.aborted) {
      return { status: 'idle', trackId: track.id, provider: 'none' };
    }

    // Step E: JioSaavn fallback if track belongs to JioSaavn
    const jioSaavnTrackId = this.extractJioSaavnTrackId(track);
    if (jioSaavnTrackId) {
      try {
        const jioLyrics = await this.fallbackClient.getLyrics('jiosaavn', jioSaavnTrackId, controller.signal);

        if (controller.signal.aborted) {
          return { status: 'idle', trackId: track.id, provider: 'none' };
        }

        if (jioLyrics && typeof jioLyrics === 'string' && jioLyrics.trim()) {
          const plainResult: LyricsData = {
            status: 'plain',
            trackId: track.id,
            provider: 'jiosaavn',
            plainLyrics: jioLyrics.trim(),
            fetchedAt: Date.now()
          };
          this.setCachedIfCurrent(track.id, plainResult, controller);
          return plainResult;
        }

        // JioSaavn confirmed no lyrics (404 / null)
        // If LRCLIB also returned not_found (not rate-limited or transient error), cache as definitive not_found
        if (!lrclibRateLimited && !lastError) {
          const notFoundResult: LyricsData = {
            status: 'not_found',
            trackId: track.id,
            provider: 'lrclib',
            fetchedAt: Date.now()
          };
          this.setCachedIfCurrent(track.id, notFoundResult, controller);
          return notFoundResult;
        }
      } catch (fallbackErr: any) {
        if (fallbackErr.name === 'AbortError' || controller.signal.aborted) {
          return { status: 'idle', trackId: track.id, provider: 'none' };
        }
        // Fallback threw a transient error or timeout:
        // DO NOT cache as not_found!
        if (lrclibRateLimited) {
          return {
            status: 'rate_limited',
            trackId: track.id,
            provider: 'lrclib',
            errorMessage: 'Lyrics provider rate limit reached. Please wait a moment.'
          };
        }
        if (lastError) {
          return {
            status: 'error',
            trackId: track.id,
            provider: 'lrclib',
            errorMessage: lastError?.message || 'Failed to retrieve lyrics'
          };
        }
        // When fallback fails after LRCLIB reports not_found, return a retryable error state and DO NOT cache
        return {
          status: 'error',
          trackId: track.id,
          provider: 'jiosaavn',
          errorMessage: fallbackErr?.message || 'Failed to retrieve fallback lyrics'
        };
      }
    }

    if (controller.signal.aborted) {
      return { status: 'idle', trackId: track.id, provider: 'none' };
    }

    // If LRCLIB was rate limited, report rate_limited without caching
    if (lrclibRateLimited) {
      return {
        status: 'rate_limited',
        trackId: track.id,
        provider: 'lrclib',
        errorMessage: 'Lyrics provider rate limit reached. Please wait a moment.'
      };
    }

    // If LRCLIB exhausted retries with an error, report error without caching
    if (lastError) {
      return {
        status: 'error',
        trackId: track.id,
        provider: 'lrclib',
        errorMessage: lastError?.message || 'Failed to retrieve lyrics'
      };
    }

    // Definitive not_found (LRCLIB 404 and either non-JioSaavn or JioSaavn had no lyrics)
    const finalNotFound: LyricsData = {
      status: 'not_found',
      trackId: track.id,
      provider: 'lrclib',
      fetchedAt: Date.now()
    };
    this.setCachedIfCurrent(track.id, finalNotFound, controller);
    return finalNotFound;
  }

  private setCachedIfCurrent(trackId: string, data: LyricsData, controller: AbortController): void {
    if (controller.signal.aborted) {
      return;
    }
    const currentInFlight = this.inFlightRequests.get(trackId);
    if (currentInFlight && currentInFlight.controller !== controller) {
      // Stale completion: a newer in-flight request is already active for this track. Do not overwrite cache.
      return;
    }
    this.setCached(trackId, data);
  }

  private setCached(trackId: string, data: LyricsData): void {
    if (this.cache.size >= this.maxCacheSize) {
      const oldestKey = this.cache.keys().next().value;
      if (oldestKey) {
        this.cache.delete(oldestKey);
      }
    }
    this.cache.set(trackId, data);
  }

  /**
   * Process and normalize raw API response into our discriminated union LyricsData.
   */
  processRawResponse(raw: LrcLibRawResponse | null, trackId: string): LyricsData {
    if (!raw) {
      return {
        status: 'not_found',
        trackId,
        provider: 'lrclib'
      };
    }

    // Instrumental check
    if (raw.instrumental) {
      return {
        status: 'instrumental',
        trackId,
        provider: 'lrclib',
        isInstrumental: true,
        fetchedAt: Date.now()
      };
    }

    // 1. Word-level synchronized lyrics from lyricsfile (LRCLIB structured format)
    if (raw.hasWordSync && raw.lyricsfile && raw.lyricsfile.trim().length > 0) {
      const wordSyncedLines = LrcParser.parseLyricsFile(raw.lyricsfile);
      if (wordSyncedLines.length > 0) {
        return {
          status: 'word_synced',
          trackId,
          provider: 'lrclib',
          syncedLines: wordSyncedLines,
          plainLyrics: raw.plainLyrics,
          fetchedAt: Date.now()
        };
      }
    }

    // 2. Standard or Enhanced LRC synchronized lyrics
    if (raw.syncedLyrics && raw.syncedLyrics.trim().length > 0) {
      const parsedLines = LrcParser.parse(raw.syncedLyrics);
      if (parsedLines.length > 0) {
        const hasWords = parsedLines.some(l => l.words && l.words.length > 0);
        return {
          status: hasWords ? 'word_synced' : 'synced',
          trackId,
          provider: 'lrclib',
          syncedLines: parsedLines,
          plainLyrics: raw.plainLyrics,
          fetchedAt: Date.now()
        };
      }
    }

    // Plain lyrics check
    if (raw.plainLyrics && raw.plainLyrics.trim().length > 0) {
      return {
        status: 'plain',
        trackId,
        provider: 'lrclib',
        plainLyrics: raw.plainLyrics.trim(),
        fetchedAt: Date.now()
      };
    }

    // Neither found
    return {
      status: 'not_found',
      trackId,
      provider: 'lrclib',
      fetchedAt: Date.now()
    };
  }
}

export const lyricsService = new LyricsService();
