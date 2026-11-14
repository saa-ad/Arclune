import { describe, it, expect, vi, beforeEach } from 'vitest';
import { LyricsService } from '../services/lyrics/LyricsService';
import { LrcLibClient } from '../services/lyrics/LrcLibClient';
import { Track } from '../types';

describe('LyricsService', () => {
  let mockClient: LrcLibClient;
  let service: LyricsService;

  const sampleTrack: Track = {
    id: 'test:1',
    title: 'Yellow',
    artist: 'Coldplay',
    album: 'Parachutes',
    durationMs: 267000
  };

  beforeEach(() => {
    vi.restoreAllMocks();
    mockClient = new LrcLibClient();
    service = new LyricsService(mockClient);
  });

  it('resolves synchronized lyrics and normalizes into Synced state', async () => {
    vi.spyOn(mockClient, 'getExact').mockResolvedValueOnce({
      id: 101,
      trackName: 'Yellow',
      artistName: 'Coldplay',
      syncedLyrics: '[00:35.00]Look at the stars\n[00:38.00]Look how they shine',
      plainLyrics: 'Look at the stars\nLook how they shine',
      instrumental: false
    });

    const result = await service.getLyrics(sampleTrack);
    expect(result.status).toBe('synced');
    expect(result.trackId).toBe('test:1');
    expect(result.syncedLines).toHaveLength(2);
    expect(result.syncedLines?.[0]).toEqual({ timeMs: 35000, text: 'Look at the stars' });
  });

  it('serves cached lyrics on repeated requests without invoking client', async () => {
    const getExactSpy = vi.spyOn(mockClient, 'getExact').mockResolvedValue({
      id: 101,
      trackName: 'Yellow',
      artistName: 'Coldplay',
      syncedLyrics: '[00:35.00]Look at the stars',
      plainLyrics: 'Look at the stars'
    });

    const first = await service.getLyrics(sampleTrack);
    expect(first.status).toBe('synced');
    expect(getExactSpy).toHaveBeenCalledTimes(1);

    // Second call should hit in-memory cache
    const second = await service.getLyrics(sampleTrack);
    expect(second.status).toBe('synced');
    expect(getExactSpy).toHaveBeenCalledTimes(1); // Not called again!
  });

  it('handles instrumental tracks accurately', async () => {
    vi.spyOn(mockClient, 'getExact').mockResolvedValueOnce({
      id: 202,
      trackName: 'Orion',
      artistName: 'Metallica',
      instrumental: true
    });

    const instrumentalTrack: Track = {
      id: 'test:2',
      title: 'Orion',
      artist: 'Metallica',
      album: 'Master of Puppets',
      durationMs: 500000
    };

    const result = await service.getLyrics(instrumentalTrack);
    expect(result.status).toBe('instrumental');
    expect(result.isInstrumental).toBe(true);
  });

  it('falls back to plain lyrics when syncedLyrics is not available', async () => {
    vi.spyOn(mockClient, 'getExact').mockResolvedValueOnce({
      id: 303,
      trackName: 'Acoustic Song',
      artistName: 'Folk Artist',
      syncedLyrics: '',
      plainLyrics: 'Line 1\nLine 2\nLine 3'
    });

    const result = await service.getLyrics(sampleTrack);
    expect(result.status).toBe('plain');
    expect(result.plainLyrics).toBe('Line 1\nLine 2\nLine 3');
  });

  it('returns not_found when neither exact nor search find any lyrics', async () => {
    vi.spyOn(mockClient, 'getExact').mockResolvedValue(null);
    vi.spyOn(mockClient, 'search').mockResolvedValue(null);

    const result = await service.getLyrics(sampleTrack);
    expect(result.status).toBe('not_found');
  });

  it('returns error state if client throws network error on all attempts', async () => {
    vi.spyOn(mockClient, 'getExact').mockRejectedValue(new Error('Network timeout'));

    const result = await service.getLyrics(sampleTrack);
    expect(result.status).toBe('error');
    expect(result.errorMessage).toBe('Network timeout');
  });

  it('automatically retries transient timeout and recovers lyrics on second attempt', async () => {
    let callCount = 0;
    vi.spyOn(mockClient, 'getExact').mockImplementation(async () => {
      callCount++;
      if (callCount === 1) {
        throw new Error('Connection timeout');
      }
      return {
        id: 101,
        trackName: 'Yellow',
        artistName: 'Coldplay',
        syncedLyrics: '[00:35.00]Look at the stars',
        plainLyrics: 'Look at the stars'
      };
    });

    const retryEvents: number[] = [];
    const result = await service.getLyrics(sampleTrack, {
      onRetry: (attempt) => retryEvents.push(attempt)
    });

    expect(result.status).toBe('synced');
    expect(callCount).toBe(2);
    expect(retryEvents).toEqual([2]);
  });

  it('aborts active previous fetch when a new track is requested', async () => {
    let aborted = false;
    vi.spyOn(mockClient, 'search').mockResolvedValue(null);
    vi.spyOn(mockClient, 'getExact').mockImplementation(async (_, signal) => {
      signal?.addEventListener('abort', () => {
        aborted = true;
      });
      // simulate slow network
      await new Promise(r => setTimeout(r, 20));
      return null;
    });

    // Request track 1
    const p1 = service.getLyrics({ ...sampleTrack, id: 'track:1' });

    // Immediately request track 2
    const p2 = service.getLyrics({ ...sampleTrack, id: 'track:2' });

    await Promise.all([p1, p2]);
    expect(aborted).toBe(true);
  });
});
