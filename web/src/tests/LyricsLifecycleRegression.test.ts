import { describe, it, expect, vi, beforeEach } from 'vitest';
import { LyricsService } from '../services/lyrics/LyricsService';
import { LrcLibClient } from '../services/lyrics/LrcLibClient';
import { Track } from '../types';

describe('Phase 8.7 — Part A: Lyrics Lifecycle & Reliability Regression Suite', () => {
  let client: LrcLibClient;
  let service: LyricsService;

  const selfAwareTrack: Track = {
    id: 'jiosaavn:8msKqEsu',
    title: 'Self Aware',
    artist: 'Temper City',
    album: 'Self Aware',
    durationMs: 180000,
    provider: 'jiosaavn',
    playbackType: 'full'
  };

  const sampleSyncedLyrics = `[00:08.01] (Oh)
[00:13.83] (Oh)
[00:15.06] No smoke with no fire
[00:18.06] No silence if there's no sound
[00:20.86] One way or another`;

  const sampleLyricsFile = `version: '1.0'
metadata:
  title: Self Aware
  artist: Temper City
lines:
- text: (Oh)
  start_ms: 8010
  end_ms: 13830
- text: No smoke with no fire
  start_ms: 15060
  end_ms: 18060`;

  beforeEach(() => {
    client = new LrcLibClient({ timeoutMs: 1000 });
    const mockFallback = {
      getLyrics: vi.fn().mockResolvedValue(null)
    };
    service = new LyricsService(client, 50, mockFallback);
  });

  // 1. Self Aware first lookup fails transiently, second lookup succeeds
  it('1. Self Aware first lookup fails transiently, second lookup succeeds without being locked in not_found', async () => {
    let callCount = 0;
    vi.spyOn(client, 'getExact').mockImplementation(async () => {
      callCount++;
      if (callCount <= 3) {
        const timeoutErr = new Error('LRCLIB request timed out after 1000ms');
        (timeoutErr as any).name = 'TimeoutError';
        throw timeoutErr;
      }
      return {
        id: 27529692,
        name: 'Self Aware',
        artistName: 'Temper City',
        albumName: 'Self Aware',
        duration: 181,
        syncedLyrics: sampleSyncedLyrics,
        hasWordSync: false
      };
    });

    // First attempt fails transiently
    const firstResult = await service.getLyrics(selfAwareTrack);
    expect(firstResult.status).toBe('error');
    expect(firstResult.errorMessage).toContain('timed out');

    // Crucial check: transient failure was NOT cached as permanent missing lyrics
    expect(service.getCached(selfAwareTrack.id)).toBeUndefined();

    // Second attempt (simulating user playing another song and returning)
    const secondResult = await service.getLyrics(selfAwareTrack);
    expect(secondResult.status).toBe('synced');
    expect(secondResult.syncedLines?.length).toBeGreaterThan(0);
    expect(secondResult.syncedLines?.[0].text).toBe('(Oh)');
  });

  // 2. Self Aware first lookup returns a genuine 404
  it('2. genuinely unavailable lookup returns not_found and is classified as not_found (distinct from error)', async () => {
    vi.spyOn(client, 'getExact').mockResolvedValue(null);
    vi.spyOn(client, 'search').mockResolvedValue(null);

    const result = await service.getLyrics(selfAwareTrack);
    expect(result.status).toBe('not_found');
    expect(result.provider).toBe('lrclib');
    expect(service.getCached(selfAwareTrack.id)?.status).toBe('not_found');
  });

  // 3. Network timeout followed by successful retrieval
  it('3. network timeout is classified as error, not cached as not_found, and recovers on retry', async () => {
    let callCount = 0;
    vi.spyOn(client, 'getExact').mockImplementation(async () => {
      callCount++;
      if (callCount <= 3) {
        const err = new Error('Connection reset by peer');
        (err as any).name = 'FetchError';
        throw err;
      }
      return {
        id: 101,
        trackName: 'Self Aware',
        plainLyrics: 'Just plain lyrics here'
      };
    });

    const attempt1 = await service.getLyrics(selfAwareTrack);
    expect(attempt1.status).toBe('error');
    expect(service.getCached(selfAwareTrack.id)).toBeUndefined();

    const attempt2 = await service.getLyrics(selfAwareTrack, { forceRefresh: true });
    expect(attempt2.status).toBe('plain');
    expect(attempt2.plainLyrics).toBe('Just plain lyrics here');
  });

  // 4. Rate-limited request followed by recovery
  it('4. handles HTTP 429 rate limiting with rate_limited status without caching permanently', async () => {
    let callCount = 0;
    vi.spyOn(client, 'getExact').mockImplementation(async () => {
      callCount++;
      if (callCount === 1) {
        const err = new Error('LRCLIB rate limited (HTTP 429)');
        (err as any).statusCode = 429;
        throw err;
      }
      return {
        id: 102,
        trackName: 'Self Aware',
        plainLyrics: 'Recovered lyrics after backoff'
      };
    });

    const res1 = await service.getLyrics(selfAwareTrack);
    expect(res1.status).toBe('rate_limited');
    expect(res1.errorMessage).toContain('rate limit');
    expect(service.getCached(selfAwareTrack.id)).toBeUndefined();

    const res2 = await service.getLyrics(selfAwareTrack);
    expect(res2.status).toBe('plain');
  });

  // 5. Rapidly switching between three tracks
  it('5. rapid track switching cancels older in-flight requests cleanly', async () => {
    const trackA: Track = { id: 'track:A', title: 'Song A', artist: 'Artist A', album: 'Album A', durationMs: 180000 };
    const trackB: Track = { id: 'track:B', title: 'Song B', artist: 'Artist B', album: 'Album B', durationMs: 180000 };
    const trackC: Track = { id: 'track:C', title: 'Song C', artist: 'Artist C', album: 'Album C', durationMs: 180000 };

    vi.spyOn(client, 'getExact').mockImplementation(async (q, signal) => {
      await new Promise(r => setTimeout(r, 50));
      if (signal?.aborted) throw new DOMException('Request aborted', 'AbortError');
      return { id: 1, name: q.title, plainLyrics: `Lyrics for ${q.title}` };
    });

    const pA = service.getLyrics(trackA);
    const pB = service.getLyrics(trackB);
    const pC = service.getLyrics(trackC);

    const [resA, resB, resC] = await Promise.all([pA, pB, pC]);

    expect(resA.status).toBe('idle');
    expect(resB.status).toBe('idle');
    expect(resC.status).toBe('plain');
    expect(resC.trackId).toBe('track:C');
  });

  // 6. Slow response from Track A arriving after Track B
  it('6. slow response from Track A does not overwrite newer Track B lyrics', async () => {
    const trackA: Track = { id: 'track:A', title: 'Track A', artist: 'Artist A', album: 'Album A', durationMs: 180000 };
    const trackB: Track = { id: 'track:B', title: 'Track B', artist: 'Artist B', album: 'Album B', durationMs: 180000 };

    vi.spyOn(client, 'getExact').mockImplementation(async (q, signal) => {
      if (q.title === 'Track A') {
        await new Promise(r => setTimeout(r, 100));
        if (signal?.aborted) throw new DOMException('Request aborted', 'AbortError');
        return { id: 1, name: 'Track A', plainLyrics: 'Lyrics A' };
      }
      return { id: 2, name: 'Track B', plainLyrics: 'Lyrics B' };
    });

    const pA = service.getLyrics(trackA);
    const pB = service.getLyrics(trackB);

    const [resA, resB] = await Promise.all([pA, pB]);
    expect(resA.status).toBe('idle');
    expect(resB.status).toBe('plain');
    expect(resB.trackId).toBe('track:B');
  });

  // 7. Returning to a previously played track
  it('7. returning to a previously played track reuses valid cache without re-querying provider', async () => {
    const spy = vi.spyOn(client, 'getExact').mockResolvedValue({
      id: 200,
      name: 'Self Aware',
      plainLyrics: 'Cached content'
    });

    const first = await service.getLyrics(selfAwareTrack);
    expect(first.status).toBe('plain');
    expect(spy).toHaveBeenCalledTimes(1);

    const second = await service.getLyrics(selfAwareTrack);
    expect(second.status).toBe('plain');
    expect(second.plainLyrics).toBe('Cached content');
    // Spy not called again: served from cache
    expect(spy).toHaveBeenCalledTimes(1);
  });

  // 8. Two simultaneous lyrics consumers requesting the same track
  it('8. deduplicates simultaneous in-flight requests for the same track without aborting', async () => {
    const spy = vi.spyOn(client, 'getExact').mockImplementation(async (q) => {
      await new Promise(r => setTimeout(r, 20));
      return { id: 300, name: q.title, plainLyrics: 'Deduped lyrics' };
    });

    const req1 = service.getLyrics(selfAwareTrack);
    const req2 = service.getLyrics(selfAwareTrack);

    const [res1, res2] = await Promise.all([req1, req2]);
    expect(res1.status).toBe('plain');
    expect(res2.status).toBe('plain');
    expect(res1.plainLyrics).toBe('Deduped lyrics');
    expect(res2.plainLyrics).toBe('Deduped lyrics');
    // Provider called exactly once
    expect(spy).toHaveBeenCalledTimes(1);
  });

  // 9. Cancelling a lookup during track change
  it('9. external AbortSignal cancellation produces clean idle state without error', async () => {
    const controller = new AbortController();
    vi.spyOn(client, 'getExact').mockImplementation(async (_q, signal) => {
      await new Promise(r => setTimeout(r, 50));
      if (signal?.aborted) throw new DOMException('Request aborted', 'AbortError');
      return null;
    });

    const promise = service.getLyrics(selfAwareTrack, { signal: controller.signal });
    controller.abort();

    const res = await promise;
    expect(res.status).toBe('idle');
    expect(res.errorMessage).toBeUndefined();
  });

  // 10. Preview duration versus full recording duration
  it('10. handles duration discrepancies gracefully and falls back to exact match without duration', async () => {
    const trackWithSlightDurationMismatch: Track = {
      id: 'test:duration-diff',
      title: 'Self Aware',
      artist: 'Temper City',
      album: 'Self Aware',
      durationMs: 180000 // 180s in metadata
    };

    let step = 0;
    vi.spyOn(client, 'getExact').mockImplementation(async (q) => {
      step++;
      // If duration is provided (180s), simulate 404 (because upstream was 181s)
      if (q.durationMs) {
        return null;
      }
      // Without duration, match succeeds
      return {
        id: 400,
        name: q.title,
        duration: 181,
        syncedLyrics: sampleSyncedLyrics
      };
    });

    const res = await service.getLyrics(trackWithSlightDurationMismatch);
    expect(res.status).toBe('synced');
    expect(step).toBeGreaterThan(1);
  });

  // 11. Word-synchronized lyrics
  it('11. correctly normalizes and tags word_synced lyrics when lyricsfile is available', async () => {
    vi.spyOn(client, 'getExact').mockResolvedValue({
      id: 500,
      name: 'Self Aware',
      hasWordSync: true,
      lyricsfile: sampleLyricsFile,
      plainLyrics: 'No smoke with no fire'
    });

    const res = await service.getLyrics(selfAwareTrack);
    expect(res.status).toBe('word_synced');
    expect(res.syncedLines?.length).toBe(2);
    expect(res.syncedLines?.[0].text).toBe('(Oh)');
    expect(res.syncedLines?.[1].text).toBe('No smoke with no fire');
  });

  // 12. Standard line-synchronized lyrics
  it('12. correctly tags synced lyrics with line-level timestamps', async () => {
    vi.spyOn(client, 'getExact').mockResolvedValue({
      id: 600,
      name: 'Self Aware',
      syncedLyrics: sampleSyncedLyrics,
      hasWordSync: false
    });

    const res = await service.getLyrics(selfAwareTrack);
    expect(res.status).toBe('synced');
    expect(res.syncedLines?.length).toBe(5);
    expect(res.syncedLines?.[2].text).toBe('No smoke with no fire');
  });

  // 13. Unsynchronized lyrics
  it('13. correctly tags plain unsynchronized lyrics', async () => {
    vi.spyOn(client, 'getExact').mockResolvedValue({
      id: 700,
      name: 'Self Aware',
      plainLyrics: 'Plain line 1\nPlain line 2'
    });

    const res = await service.getLyrics(selfAwareTrack);
    expect(res.status).toBe('plain');
    expect(res.plainLyrics).toBe('Plain line 1\nPlain line 2');
    expect(res.syncedLines).toBeUndefined();
  });

  // 14. A genuinely unavailable recording
  it('14. returns not_found when all exact and search attempts yield nothing', async () => {
    vi.spyOn(client, 'getExact').mockResolvedValue(null);
    vi.spyOn(client, 'search').mockResolvedValue(null);

    const res = await service.getLyrics({
      id: 'unknown:track',
      title: 'Nonexistent Song 12345',
      artist: 'Imaginary Artist 67890',
      album: 'Imaginary Album',
      durationMs: 180000
    });

    expect(res.status).toBe('not_found');
    expect(res.provider).toBe('lrclib');
  });

  // 15. Provider returning malformed lyrics data
  it('15. handles malformed provider payload gracefully without throwing unhandled errors', async () => {
    vi.spyOn(client, 'getExact').mockResolvedValue({
      id: 800,
      name: 'Corrupted',
      syncedLyrics: 'Invalid timestamps without brackets',
      plainLyrics: undefined
    } as any);

    const res = await service.getLyrics(selfAwareTrack);
    // When syncedLyrics cannot be parsed and plainLyrics is absent, reports not_found safely
    expect(['not_found', 'error']).toContain(res.status);
  });
});
