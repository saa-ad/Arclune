import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { BackendApiClient } from '../services/api/BackendApiClient';
import { BackendProviderTrack } from '../services/api/ApiTypes';

describe('BackendApiClient', () => {
  let client: BackendApiClient;
  const mockBaseUrl = 'http://localhost:8080';

  beforeEach(() => {
    client = new BackendApiClient(mockBaseUrl, 1000);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('normalizeTrack', () => {
    it('correctly maps complete BackendProviderTrack schema', () => {
      const mockDto: BackendProviderTrack = {
        providerId: 'jiosaavn',
        providerTrackId: 'iycr0gEh',
        title: 'Taare',
        artist: 'Saswat Balan, 10A, Farak',
        album: 'Deewar Ke Uss Paar',
        durationMs: 154000,
        artworkUrl: 'https://c.saavncdn.com/508/Deewar-500x500.jpg',
        streamUri: 'https://aac.saavncdn.com/508/test_320.mp4',
        capabilities: ['SEARCH', 'METADATA', 'STREAM']
      };

      const normalized = client.normalizeTrack(mockDto);

      expect(normalized.id).toBe('jiosaavn:iycr0gEh');
      expect(normalized.provider).toBe('jiosaavn');
      expect(normalized.providerTrackId).toBe('iycr0gEh');
      expect(normalized.title).toBe('Taare');
      expect(normalized.artist).toBe('Saswat Balan, 10A, Farak');
      expect(normalized.album).toBe('Deewar Ke Uss Paar');
      expect(normalized.durationMs).toBe(154000);
      expect(normalized.artworkUrl).toBe('https://c.saavncdn.com/508/Deewar-500x500.jpg');
      expect(normalized.streamUri).toBe('https://aac.saavncdn.com/508/test_320.mp4');
      expect(normalized.playbackType).toBe('full');
      expect(normalized.capabilities).toEqual(['SEARCH', 'METADATA', 'STREAM']);
    });

    it('handles missing and null fields gracefully', () => {
      const incompleteDto = {
        providerId: '',
        providerTrackId: '123',
        title: '',
        artist: '',
        album: '',
        durationMs: 0,
        artworkUrl: '',
        streamUri: null,
        capabilities: []
      } as BackendProviderTrack;

      const normalized = client.normalizeTrack(incompleteDto);

      expect(normalized.id).toBe('jiosaavn:123');
      expect(normalized.title).toBe('Unknown Title');
      expect(normalized.artist).toBe('Unknown Artist');
      expect(normalized.streamUri).toBeUndefined();
      expect(normalized.playbackType).toBe('none');
    });
  });

  describe('search', () => {
    it('returns empty array for blank query without making a network call', async () => {
      const fetchSpy = vi.spyOn(globalThis, 'fetch');
      const results = await client.search('   ');
      expect(results).toEqual([]);
      expect(fetchSpy).not.toHaveBeenCalled();
    });

    it('fetches and normalizes tracks on successful response', async () => {
      const mockRawTracks: BackendProviderTrack[] = [
        {
          providerId: 'jiosaavn',
          providerTrackId: 'track1',
          title: 'Kesariya',
          artist: 'Arijit Singh',
          album: 'Brahmastra',
          durationMs: 268000,
          artworkUrl: 'https://c.saavncdn.com/kesariya.jpg',
          streamUri: 'https://aac.saavncdn.com/kesariya_320.mp4',
          capabilities: ['SEARCH', 'STREAM']
        }
      ];

      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => mockRawTracks
      } as Response);

      const tracks = await client.search('Kesariya');
      expect(tracks).toHaveLength(1);
      expect(tracks[0].title).toBe('Kesariya');
      expect(tracks[0].provider).toBe('jiosaavn');
      expect(tracks[0].streamUri).toBe('https://aac.saavncdn.com/kesariya_320.mp4');
    });

    it('throws when backend returns HTTP error', async () => {
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: false,
        status: 500,
        statusText: 'Internal Server Error',
        text: async () => 'Provider timeout'
      } as Response);

      await expect(client.search('Pasoori')).rejects.toThrow('JioSaavn search error');
    });

    it('throws when response is malformed non-array JSON', async () => {
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => ({ error: 'bad structure' })
      } as Response);

      await expect(client.search('Pasoori')).rejects.toThrow('Malformed backend search response');
    });
  });

  describe('getHealth', () => {
    it('returns health payload when server is reachable', async () => {
      const mockHealth = {
        status: 'ok',
        service: 'arclune-media-adapter',
        uptime: 12.34,
        timestamp: '2026-11-09T00:00:00Z'
      };

      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => mockHealth
      } as Response);

      const health = await client.getHealth();
      expect(health).toEqual(mockHealth);
    });

    it('returns null gracefully when server is offline or fails', async () => {
      vi.spyOn(globalThis, 'fetch').mockRejectedValueOnce(new Error('Connection refused'));
      const health = await client.getHealth();
      expect(health).toBeNull();
    });
  });

  describe('getLyrics', () => {
    it('returns null when backend returns HTTP 404', async () => {
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: false,
        status: 404
      } as unknown as Response);

      const lyrics = await client.getLyrics('jiosaavn', 'missing123');
      expect(lyrics).toBeNull();
    });

    it('propagates HTTP 500, 502, 504 server failures as errors', async () => {
      for (const status of [500, 502, 504]) {
        vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
          ok: false,
          status
        } as unknown as Response);

        await expect(client.getLyrics('jiosaavn', 'errorTrack')).rejects.toThrow(
          `Backend lyrics request failed with HTTP ${status}`
        );
      }
    });

    it('propagates network failures as errors', async () => {
      vi.spyOn(globalThis, 'fetch').mockRejectedValueOnce(new TypeError('fetch failed'));

      await expect(client.getLyrics('jiosaavn', 'netError')).rejects.toThrow('fetch failed');
    });

    it('propagates malformed JSON as an error rather than missing lyrics', async () => {
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => {
          throw new SyntaxError('Unexpected token < in JSON at position 0');
        }
      } as unknown as Response);

      await expect(client.getLyrics('jiosaavn', 'badJson')).rejects.toThrow(
        'Malformed JSON received from backend lyrics endpoint'
      );
    });

    it('treats unexpected response payloads as errors rather than missing lyrics', async () => {
      // Missing lyrics field
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => ({ provider: 'jiosaavn' })
      } as unknown as Response);
      await expect(client.getLyrics('jiosaavn', 'noLyricsField')).rejects.toThrow(
        'Unexpected response payload received from backend lyrics endpoint'
      );

      // Non-object payload
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => ['unexpected', 'array']
      } as unknown as Response);
      await expect(client.getLyrics('jiosaavn', 'arrayPayload')).rejects.toThrow(
        'Unexpected response payload received from backend lyrics endpoint'
      );

      // Empty lyrics string
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => ({ provider: 'jiosaavn', lyrics: '   ' })
      } as unknown as Response);
      await expect(client.getLyrics('jiosaavn', 'blankLyrics')).rejects.toThrow(
        'Unexpected response payload received from backend lyrics endpoint'
      );
    });

    it('preserves AbortError without swallowing', async () => {
      const abortErr = new Error('The user aborted a request.');
      abortErr.name = 'AbortError';

      vi.spyOn(globalThis, 'fetch').mockRejectedValueOnce(abortErr);

      await expect(client.getLyrics('jiosaavn', 'abortedTrack')).rejects.toMatchObject({
        name: 'AbortError'
      });
    });

    it('returns trimmed lyrics on valid response', async () => {
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => ({
          provider: 'jiosaavn',
          lyrics: '  Verse 1\nVerse 2  '
        })
      } as unknown as Response);

      const lyrics = await client.getLyrics('jiosaavn', 'valid123');
      expect(lyrics).toBe('Verse 1\nVerse 2');
    });

    it('rejects unsupported providers without making network calls', async () => {
      const fetchSpy = vi.spyOn(globalThis, 'fetch');
      const lyrics = await client.getLyrics('jamendo', '123');
      expect(lyrics).toBeNull();
      expect(fetchSpy).not.toHaveBeenCalled();
    });

    it('rejects empty track IDs without making network calls', async () => {
      const fetchSpy = vi.spyOn(globalThis, 'fetch');
      const lyrics = await client.getLyrics('jiosaavn', '   ');
      expect(lyrics).toBeNull();
      expect(fetchSpy).not.toHaveBeenCalled();
    });
  });
});
