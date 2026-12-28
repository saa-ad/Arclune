import { describe, it, expect, vi, beforeEach } from 'vitest';
import { LyricsService, LyricsFallbackClient } from '../services/lyrics/LyricsService';
import { LrcLibClient } from '../services/lyrics/LrcLibClient';
import { Track } from '../types';

describe('Phase 1C, Slice 1.4: Web JioSaavn Lyrics Fallback Suite', () => {
  let mockLrcClient: LrcLibClient;
  let mockFallbackClient: LyricsFallbackClient;
  let service: LyricsService;

  const jioTrack: Track = {
    id: 'jiosaavn:aRZbUYD7',
    title: 'Tum Hi Ho',
    artist: 'Arijit Singh',
    album: 'Aashiqui 2',
    durationMs: 262000,
    provider: 'jiosaavn',
    providerTrackId: 'aRZbUYD7'
  };

  const jamendoTrack: Track = {
    id: 'jamendo:98765',
    title: 'Rock Song',
    artist: 'Indie Band',
    album: 'Indie Album',
    durationMs: 200000,
    provider: 'jamendo',
    providerTrackId: '98765'
  };

  beforeEach(() => {
    vi.restoreAllMocks();
    mockLrcClient = new LrcLibClient({ timeoutMs: 1000 });
    mockFallbackClient = {
      getLyrics: vi.fn()
    };
    service = new LyricsService(mockLrcClient, 50, mockFallbackClient);
  });

  it('1. LRCLIB synchronized lyrics take precedence over JioSaavn fallback', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValueOnce({
      id: 1,
      trackName: 'Tum Hi Ho',
      artistName: 'Arijit Singh',
      syncedLyrics: '[00:10.00]Hum tere bin ab reh nahi sakte',
      plainLyrics: 'Hum tere bin ab reh nahi sakte',
      instrumental: false
    });

    const result = await service.getLyrics(jioTrack);
    expect(result.status).toBe('synced');
    expect(result.provider).toBe('lrclib');
    expect(result.syncedLines).toHaveLength(1);
    expect(mockFallbackClient.getLyrics).not.toHaveBeenCalled();
  });

  it('2. LRCLIB plain lyrics take precedence when usable', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValueOnce({
      id: 2,
      trackName: 'Tum Hi Ho',
      artistName: 'Arijit Singh',
      plainLyrics: 'Hum tere bin ab reh nahi sakte',
      instrumental: false
    });

    const result = await service.getLyrics(jioTrack);
    expect(result.status).toBe('plain');
    expect(result.provider).toBe('lrclib');
    expect(result.plainLyrics).toBe('Hum tere bin ab reh nahi sakte');
    expect(mockFallbackClient.getLyrics).not.toHaveBeenCalled();
  });

  it('3. LRCLIB instrumental status takes precedence and bypasses fallback', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValueOnce({
      id: 3,
      trackName: 'Tum Hi Ho',
      artistName: 'Arijit Singh',
      instrumental: true
    });

    const result = await service.getLyrics(jioTrack);
    expect(result.status).toBe('instrumental');
    expect(result.provider).toBe('lrclib');
    expect(mockFallbackClient.getLyrics).not.toHaveBeenCalled();
  });

  it('4. JioSaavn fallback runs when LRCLIB has no usable result (404 not_found)', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);
    vi.mocked(mockFallbackClient.getLyrics).mockResolvedValueOnce('Hum Tere Bin Ab Reh Nahi Sakte\nTere Bina Kya Wajood Mera');

    const result = await service.getLyrics(jioTrack);
    expect(result.status).toBe('plain');
    expect(result.provider).toBe('jiosaavn');
    expect(result.plainLyrics).toContain('Hum Tere Bin Ab Reh Nahi Sakte');
    expect(mockFallbackClient.getLyrics).toHaveBeenCalledWith('jiosaavn', 'aRZbUYD7', expect.any(AbortSignal));

    // Result is cached in memory
    const cached = service.getCached(jioTrack.id);
    expect(cached?.status).toBe('plain');
    expect(cached?.provider).toBe('jiosaavn');
  });

  it('5. Non-JioSaavn tracks (e.g. Jamendo) NEVER invoke the JioSaavn fallback', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);

    const result = await service.getLyrics(jamendoTrack);
    expect(result.status).toBe('not_found');
    expect(result.provider).toBe('lrclib');
    expect(mockFallbackClient.getLyrics).not.toHaveBeenCalled();
  });

  it('5b. Explicit non-JioSaavn provider with a JioSaavn-prefixed ID is rejected', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);

    const spoofedTrack: Track = {
      id: 'jiosaavn:aRZbUYD7',
      title: 'Jamendo Song',
      artist: 'Indie Band',
      album: 'Indie Album',
      durationMs: 200000,
      provider: 'jamendo',
      providerTrackId: 'aRZbUYD7'
    };

    expect(service.extractJioSaavnTrackId(spoofedTrack)).toBeNull();
    const result = await service.getLyrics(spoofedTrack);
    expect(result.status).toBe('not_found');
    expect(result.provider).toBe('lrclib');
    expect(mockFallbackClient.getLyrics).not.toHaveBeenCalled();
  });

  it('5c. Missing provider metadata with a valid JioSaavn-prefixed ID remains supported', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);
    vi.mocked(mockFallbackClient.getLyrics).mockResolvedValueOnce('Valid Fallback Lyrics');

    const missingProviderTrack: Track = {
      id: 'jiosaavn:aRZbUYD7',
      title: 'Tum Hi Ho',
      artist: 'Arijit Singh',
      album: 'Aashiqui 2',
      durationMs: 262000
    };

    expect(service.extractJioSaavnTrackId(missingProviderTrack)).toBe('aRZbUYD7');
    const result = await service.getLyrics(missingProviderTrack);
    expect(result.status).toBe('plain');
    expect(result.provider).toBe('jiosaavn');
    expect(result.plainLyrics).toBe('Valid Fallback Lyrics');
    expect(mockFallbackClient.getLyrics).toHaveBeenCalledWith('jiosaavn', 'aRZbUYD7', expect.any(AbortSignal));
  });

  it('5d. Reject conflicting or malformed provider track IDs', async () => {
    // Conflicting providerTrackId vs jiosaavn:<id>
    const conflictingTrack: Track = {
      id: 'jiosaavn:idA',
      provider: 'jiosaavn',
      providerTrackId: 'idB',
      title: 'Conflict',
      artist: 'Artist',
      album: 'Album',
      durationMs: 180000
    };
    expect(service.extractJioSaavnTrackId(conflictingTrack)).toBeNull();

    // Conflicting provider namespace prefix in ID
    const conflictingNamespace: Track = {
      id: 'spotify:12345',
      provider: 'jiosaavn',
      providerTrackId: '12345',
      title: 'Conflict Namespace',
      artist: 'Artist',
      album: 'Album',
      durationMs: 180000
    };
    expect(service.extractJioSaavnTrackId(conflictingNamespace)).toBeNull();

    // Malformed ID with invalid characters
    const malformedTrack: Track = {
      id: 'jiosaavn:bad id!@#',
      provider: 'jiosaavn',
      providerTrackId: 'bad id!@#',
      title: 'Malformed',
      artist: 'Artist',
      album: 'Album',
      durationMs: 180000
    };
    expect(service.extractJioSaavnTrackId(malformedTrack)).toBeNull();
  });

  it('6. Passes exact JioSaavn provider track ID, never LRCLIB ID or title/artist', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);
    vi.mocked(mockFallbackClient.getLyrics).mockResolvedValueOnce('Valid lyrics');

    await service.getLyrics(jioTrack);
    expect(mockFallbackClient.getLyrics).toHaveBeenCalledTimes(1);
    expect(mockFallbackClient.getLyrics).toHaveBeenCalledWith('jiosaavn', 'aRZbUYD7', expect.any(AbortSignal));
  });

  it('7. JioSaavn failure (null) returns not_found and is not reported as successful lyrics', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);
    vi.mocked(mockFallbackClient.getLyrics).mockResolvedValueOnce(null);

    const result = await service.getLyrics(jioTrack);
    expect(result.status).toBe('not_found');
    expect(result.provider).toBe('lrclib');
    expect(result.plainLyrics).toBeUndefined();

    // Definitive not_found is cached
    expect(service.getCached(jioTrack.id)?.status).toBe('not_found');
  });

  it('8. Transient JioSaavn fallback failure (network/server error) returns error state and is NOT cached', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);
    vi.mocked(mockFallbackClient.getLyrics).mockRejectedValueOnce(new Error('502 Bad Gateway'));

    const firstResult = await service.getLyrics(jioTrack);
    expect(firstResult.status).toBe('error');
    expect(firstResult.provider).toBe('jiosaavn');
    expect(firstResult.errorMessage).toContain('502 Bad Gateway');

    // When fallback errored, it is NOT cached as permanent not_found
    expect(service.getCached(jioTrack.id)).toBeUndefined();

    // Second call recovers when fallback succeeds
    vi.mocked(mockFallbackClient.getLyrics).mockResolvedValueOnce('Recovered lyrics');
    const secondResult = await service.getLyrics(jioTrack);
    expect(secondResult.status).toBe('plain');
    expect(secondResult.plainLyrics).toBe('Recovered lyrics');
  });

  it('9. JioSaavn fallback recovers when LRCLIB returns rate_limited (HTTP 429)', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockImplementation(async () => {
      const err = new Error('LRCLIB rate limited (HTTP 429)');
      (err as any).statusCode = 429;
      throw err;
    });
    vi.mocked(mockFallbackClient.getLyrics).mockResolvedValueOnce('Fallback lyrics during rate limit');

    const result = await service.getLyrics(jioTrack);
    expect(result.status).toBe('plain');
    expect(result.provider).toBe('jiosaavn');
    expect(result.plainLyrics).toBe('Fallback lyrics during rate limit');
  });

  it('9b. LRCLIB 429 persists as rate_limited when JioSaavn returns null', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockImplementation(async () => {
      const err = new Error('LRCLIB rate limited (HTTP 429)');
      (err as any).statusCode = 429;
      throw err;
    });
    vi.mocked(mockFallbackClient.getLyrics).mockResolvedValueOnce(null);

    const result = await service.getLyrics(jioTrack);
    expect(result.status).toBe('rate_limited');
    expect(result.provider).toBe('lrclib');
    expect(service.getCached(jioTrack.id)).toBeUndefined();
  });

  it('9c. LRCLIB 429 persists as rate_limited when JioSaavn fallback throws error', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockImplementation(async () => {
      const err = new Error('LRCLIB rate limited (HTTP 429)');
      (err as any).statusCode = 429;
      throw err;
    });
    vi.mocked(mockFallbackClient.getLyrics).mockRejectedValueOnce(new Error('500 Internal Error'));

    const result = await service.getLyrics(jioTrack);
    expect(result.status).toBe('rate_limited');
    expect(result.provider).toBe('lrclib');
    expect(service.getCached(jioTrack.id)).toBeUndefined();
  });

  it('10. Cancellation is propagated and returns idle without caching', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);

    const externalController = new AbortController();
    vi.mocked(mockFallbackClient.getLyrics).mockImplementation(async (_p, _id, signal) => {
      return new Promise<string | null>((_resolve, reject) => {
        signal?.addEventListener('abort', () => {
          const err = new Error('Aborted');
          err.name = 'AbortError';
          reject(err);
        });
      });
    });

    const promise = service.getLyrics(jioTrack, { signal: externalController.signal });
    externalController.abort();
    const result = await promise;

    expect(result.status).toBe('idle');
    expect(service.getCached(jioTrack.id)).toBeUndefined();
  });

  it('11. Track switching aborts older track request and prevents stale results', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);

    let resolveTrackA: ((val: string | null) => void) | undefined;
    vi.mocked(mockFallbackClient.getLyrics).mockImplementation(async (_p, id) => {
      if (id === 'aRZbUYD7') {
        return new Promise<string | null>(res => {
          resolveTrackA = res;
        });
      }
      return 'Track B Lyrics';
    });

    const promiseA = service.getLyrics(jioTrack);
    const trackB: Track = {
      id: 'jiosaavn:trackB',
      title: 'Track B',
      artist: 'Artist B',
      album: 'Album B',
      durationMs: 180000,
      provider: 'jiosaavn',
      providerTrackId: 'trackB'
    };

    // Switching to Track B aborts Track A
    const resultB = await service.getLyrics(trackB);
    expect(resultB.status).toBe('plain');
    expect(resultB.plainLyrics).toBe('Track B Lyrics');

    // Late resolution of A returns idle due to abort
    resolveTrackA?.('Late Track A Lyrics');
    const resultA = await promiseA;
    expect(resultA.status).toBe('idle');
  });

  it('12. In-flight request deduplication reuses same promise for identical track', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);
    vi.mocked(mockFallbackClient.getLyrics).mockResolvedValue('Shared Plain Lyrics');

    const [res1, res2] = await Promise.all([
      service.getLyrics(jioTrack),
      service.getLyrics(jioTrack)
    ]);

    expect(res1).toBe(res2);
    expect(res1.plainLyrics).toBe('Shared Plain Lyrics');
    expect(mockFallbackClient.getLyrics).toHaveBeenCalledTimes(1);
  });

  it('13. A → B → A transition does NOT reuse aborted in-flight entry for A', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);

    let resolveA1: any;
    let callCount = 0;
    vi.mocked(mockFallbackClient.getLyrics).mockImplementation(async (_p, id, signal) => {
      callCount++;
      if (callCount === 1) {
        return new Promise<string | null>((res, rej) => {
          resolveA1 = res;
          signal?.addEventListener('abort', () => {
            const err = new Error('Aborted');
            err.name = 'AbortError';
            rej(err);
          });
        });
      }
      if (id === 'trackB') {
        return 'Lyrics B';
      }
      return 'Fresh Lyrics A2';
    });

    const promiseA1 = service.getLyrics(jioTrack);
    // Allow A1 to execute up to fallbackClient.getLyrics
    await new Promise(r => setTimeout(r, 10));

    const trackB: Track = {
      id: 'jiosaavn:trackB',
      title: 'Track B',
      artist: 'Artist B',
      album: 'Album B',
      durationMs: 180000,
      provider: 'jiosaavn',
      providerTrackId: 'trackB'
    };

    // Switch to B (aborts A1)
    const resultB = await service.getLyrics(trackB);
    expect(resultB.status).toBe('plain');
    expect(resultB.plainLyrics).toBe('Lyrics B');

    // Switch back to A before A1 settled
    const promiseA2 = service.getLyrics(jioTrack);
    expect(promiseA2).not.toBe(promiseA1);

    const resultA2 = await promiseA2;
    expect(resultA2.status).toBe('plain');
    expect(resultA2.plainLyrics).toBe('Fresh Lyrics A2');

    // Clean up A1
    if (resolveA1) resolveA1('Old A1');
    const resultA1 = await promiseA1;
    expect(resultA1.status).toBe('idle');
  });

  it('14. Older request cleanup does not delete a newer in-flight entry', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);

    let resolveOld: any;
    let resolveNew: any;
    let fallbackCalls = 0;

    vi.mocked(mockFallbackClient.getLyrics).mockImplementation(async () => {
      fallbackCalls++;
      if (fallbackCalls === 1) {
        return new Promise(res => { resolveOld = res; });
      }
      return new Promise(res => { resolveNew = res; });
    });

    // Request 1 starts
    const p1 = service.getLyrics(jioTrack);
    await new Promise(r => setTimeout(r, 10));

    // Force refresh starts Request 2 for same track
    const p2 = service.getLyrics(jioTrack, { forceRefresh: true });
    await new Promise(r => setTimeout(r, 10));

    // Request 1 settles first
    resolveOld(null);
    await p1;

    // Concurrent request 3 comes in: must deduplicate against Request 2
    // (verifying it was NOT deleted by Request 1's cleanup)
    const p3 = service.getLyrics(jioTrack);

    // Only 2 network calls were made (1 for p1, 1 shared by p2 and p3)
    expect(fallbackCalls).toBe(2);

    resolveNew('New Lyrics');
    const [res2, res3] = await Promise.all([p2, p3]);
    expect(res2.plainLyrics).toBe('New Lyrics');
    expect(res3.plainLyrics).toBe('New Lyrics');
    expect(fallbackCalls).toBe(2);
  });

  it('15. External abort listener is removed upon request completion', async () => {
    vi.spyOn(mockLrcClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockLrcClient, 'search').mockResolvedValue(null);
    vi.mocked(mockFallbackClient.getLyrics).mockResolvedValueOnce('Lyrics');

    const externalController = new AbortController();
    const removeEventListenerSpy = vi.spyOn(externalController.signal, 'removeEventListener');

    await service.getLyrics(jioTrack, { signal: externalController.signal });
    expect(removeEventListenerSpy).toHaveBeenCalledWith('abort', expect.any(Function));
  });
});
