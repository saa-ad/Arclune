import { Track } from '../../types';
import { LyricsData, LyricsMetadataQuery, LrcLibRawResponse, GetLyricsOptions } from './LyricsTypes';
import { LrcParser } from './LrcParser';
import { LrcLibClient } from './LrcLibClient';

export class LyricsService {
  private readonly client: LrcLibClient;
  private readonly cache: Map<string, LyricsData>;
  private readonly inFlightRequests: Map<string, Promise<LyricsData>>;
  private activeAbortController: AbortController | null = null;
  private activeTrackId: string | null = null;
  private readonly maxCacheSize: number;

  constructor(client: LrcLibClient = new LrcLibClient(), maxCacheSize: number = 50) {
    this.client = client;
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

    // 2. In-flight request deduplication: return existing promise if identical track is already fetching
    if (!forceRefresh && this.inFlightRequests.has(track.id)) {
      return this.inFlightRequests.get(track.id)!;
    }

    // 3. Track switch: abort previous track request ONLY if switching to a DIFFERENT track
    if (this.activeTrackId && this.activeTrackId !== track.id && this.activeAbortController) {
      this.activeAbortController.abort();
      this.activeAbortController = null;
    }

    this.activeTrackId = track.id;
    const controller = new AbortController();
    this.activeAbortController = controller;

    // Connect external signal if caller provided one
    if (externalSignal) {
      if (externalSignal.aborted) {
        return { status: 'idle', trackId: track.id, provider: 'none' };
      }
      externalSignal.addEventListener('abort', () => controller.abort());
    }

    const requestPromise = this.executeFetch(track, controller, options?.onRetry);
    this.inFlightRequests.set(track.id, requestPromise);

    try {
      const result = await requestPromise;
      return result;
    } finally {
      this.inFlightRequests.delete(track.id);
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

        // Cache definitive results (synced, word_synced, plain, instrumental, not_found)
        this.setCached(track.id, result);
        return result;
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
          // Rate limited: DO NOT spam retries, return rate_limited immediately
          return {
            status: 'rate_limited',
            trackId: track.id,
            provider: 'lrclib',
            errorMessage: 'Lyrics provider rate limit reached. Please wait a moment.'
          };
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

    // All retries exhausted: return error
    const errorResult: LyricsData = {
      status: 'error',
      trackId: track.id,
      provider: 'lrclib',
      errorMessage: lastError?.message || 'Failed to retrieve lyrics'
    };
    return errorResult;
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
