import { describe, it, expect, vi, beforeEach } from 'vitest';
import { LrcLibClient } from '../services/lyrics/LrcLibClient';
import { LrcLibRawResponse } from '../services/lyrics/LyricsTypes';

describe('LrcLibClient', () => {
  let client: LrcLibClient;

  beforeEach(() => {
    vi.restoreAllMocks();
    client = new LrcLibClient({ baseUrl: 'https://test-lrclib.net/api', timeoutMs: 1000 });
  });

  describe('getExact', () => {
    it('returns lyrics payload on successful HTTP 200', async () => {
      const mockResponse: LrcLibRawResponse = {
        id: 1234,
        trackName: 'Yellow',
        artistName: 'Coldplay',
        syncedLyrics: '[00:35.00] Look at the stars',
        plainLyrics: 'Look at the stars',
        instrumental: false
      };

      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        status: 200,
        json: async () => mockResponse
      } as any);

      const result = await client.getExact({
        title: 'Yellow',
        artist: 'Coldplay',
        album: 'Parachutes',
        durationMs: 267000
      });

      expect(result).not.toBeNull();
      expect(result?.id).toBe(1234);
      expect(result?.syncedLyrics).toContain('Look at the stars');
    });

    it('returns null gracefully on HTTP 404 (Not Found)', async () => {
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: false,
        status: 404
      } as any);

      const result = await client.getExact({
        title: 'NonExistentSong',
        artist: 'GhostBand'
      });

      expect(result).toBeNull();
    });

    it('returns null if title or artist is empty', async () => {
      const result = await client.getExact({
        title: '',
        artist: ''
      });
      expect(result).toBeNull();
    });
  });

  describe('pickBestCandidate', () => {
    const candidates: LrcLibRawResponse[] = [
      {
        id: 1,
        trackName: 'Yellow (Acoustic Version)',
        artistName: 'Coldplay',
        duration: 180,
        syncedLyrics: '[00:10.00] Acoustic line'
      },
      {
        id: 2,
        trackName: 'Yellow',
        artistName: 'Coldplay',
        duration: 267,
        syncedLyrics: '[00:35.00] Look at the stars'
      },
      {
        id: 3,
        trackName: 'Yellow',
        artistName: 'Cover Band',
        duration: 265,
        syncedLyrics: '[00:30.00] Cover line'
      }
    ];

    it('ranks and picks the candidate with exact title, artist, and duration proximity', () => {
      const best = client.pickBestCandidate(candidates, {
        title: 'Yellow',
        artist: 'Coldplay',
        durationMs: 267000
      });

      expect(best).not.toBeNull();
      expect(best?.id).toBe(2);
      expect(best?.trackName).toBe('Yellow');
      expect(best?.artistName).toBe('Coldplay');
    });

    it('returns candidate if title matches even without exact duration', () => {
      const best = client.pickBestCandidate(candidates, {
        title: 'Yellow',
        artist: 'Coldplay'
      });

      expect(best).not.toBeNull();
      expect(best?.artistName).toBe('Coldplay');
    });

    it('returns null if candidates list is empty or completely irrelevant', () => {
      const best = client.pickBestCandidate([], {
        title: 'Yellow',
        artist: 'Coldplay'
      });
      expect(best).toBeNull();
    });
  });

  describe('search', () => {
    it('cleans noisy title tags and picks best search candidate', async () => {
      const mockCandidates: LrcLibRawResponse[] = [
        {
          id: 42,
          trackName: 'Fix You',
          artistName: 'Coldplay',
          syncedLyrics: '[00:15.00] Lights will guide you home'
        }
      ];

      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        status: 200,
        json: async () => mockCandidates
      } as any);

      const result = await client.search({
        title: 'Fix You (Remastered 2021) [Official Audio]',
        artist: 'Coldplay'
      });

      expect(result).not.toBeNull();
      expect(result?.id).toBe(42);
      expect(result?.syncedLyrics).toContain('Lights will guide you home');
    });
  });
});
