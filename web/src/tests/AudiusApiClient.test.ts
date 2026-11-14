import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { AudiusApiClient } from '../services/api/AudiusApiClient';
import { AudiusTrackDto } from '../services/api/ApiTypes';

describe('AudiusApiClient', () => {
  let client: AudiusApiClient;

  beforeEach(() => {
    client = new AudiusApiClient('https://discoveryprovider.audius.co/v1', 'arclune', 1000);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('normalizeTrack', () => {
    it('correctly normalizes AudiusTrackDto to Track', () => {
      const mockDto: AudiusTrackDto = {
        id: 'Ja10V6Y',
        track_id: 1461396807,
        title: 'Coldplay - Clocks (Remix)',
        duration: 322,
        genre: 'Disco',
        user: {
          name: 'Jazcardan',
          handle: 'jazcardan'
        },
        artwork: {
          '150x150': 'https://val.audius.co/150x150.jpg',
          '480x480': 'https://val.audius.co/480x480.jpg',
          '1000x1000': 'https://val.audius.co/1000x1000.jpg'
        },
        stream: {
          url: 'https://audius.co/stream/123.mp3'
        },
        is_streamable: true
      };

      const normalized = client.normalizeTrack(mockDto);

      expect(normalized.id).toBe('audius:Ja10V6Y');
      expect(normalized.provider).toBe('audius');
      expect(normalized.providerTrackId).toBe('Ja10V6Y');
      expect(normalized.title).toBe('Coldplay - Clocks (Remix)');
      expect(normalized.artist).toBe('Jazcardan');
      expect(normalized.durationMs).toBe(322000); // 322s * 1000
      expect(normalized.artworkUrl).toBe('https://val.audius.co/480x480.jpg');
      expect(normalized.streamUri).toBe('https://audius.co/stream/123.mp3');
      expect(normalized.playbackType).toBe('full');
      expect(normalized.capabilities).toContain('STREAM');
    });

    it('synthesizes stream URI fallback when stream.url is missing', () => {
      const mockDto: AudiusTrackDto = {
        id: 'track99',
        track_id: 99,
        title: 'Ambient Flow',
        duration: 180,
        is_streamable: true
      };

      const normalized = client.normalizeTrack(mockDto);
      expect(normalized.streamUri).toBe(
        'https://discoveryprovider.audius.co/v1/tracks/track99/stream?app_name=arclune'
      );
      expect(normalized.playbackType).toBe('full');
    });
  });

  describe('search', () => {
    it('returns empty array for empty query string', async () => {
      const results = await client.search('');
      expect(results).toEqual([]);
    });

    it('successfully parses data payload', async () => {
      const mockPayload = {
        data: [
          {
            id: 't1',
            track_id: 1,
            title: 'Electric Sunrise',
            duration: 210,
            user: { name: 'Producer One', handle: 'prod1' }
          }
        ]
      };

      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => mockPayload
      } as Response);

      const tracks = await client.search('sunrise');
      expect(tracks).toHaveLength(1);
      expect(tracks[0].title).toBe('Electric Sunrise');
      expect(tracks[0].artist).toBe('Producer One');
      expect(tracks[0].durationMs).toBe(210000);
    });

    it('handles HTTP error gracefully with error throwing', async () => {
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: false,
        status: 503
      } as Response);

      await expect(client.search('test')).rejects.toThrow('Audius search error');
    });
  });
});
