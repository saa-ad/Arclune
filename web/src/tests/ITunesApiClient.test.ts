import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { ITunesApiClient } from '../services/api/ITunesApiClient';
import { ItunesTrackDto } from '../services/api/ApiTypes';

describe('ITunesApiClient', () => {
  let client: ITunesApiClient;

  beforeEach(() => {
    client = new ITunesApiClient('https://itunes.apple.com', 1000);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('normalizeTrack', () => {
    it('correctly maps and upgrades artwork to 600x600', () => {
      const mockDto: ItunesTrackDto = {
        trackId: 1122782283,
        trackName: 'Yellow',
        artistName: 'Coldplay',
        collectionName: 'Parachutes',
        artworkUrl100: 'https://is1-ssl.mzstatic.com/image/thumb/Music/100x100bb.jpg',
        previewUrl: 'https://audio-ssl.itunes.apple.com/preview.m4a',
        trackTimeMillis: 269208,
        primaryGenreName: 'Alternative',
        isStreamable: true
      };

      const normalized = client.normalizeTrack(mockDto);

      expect(normalized.id).toBe('itunes:1122782283');
      expect(normalized.provider).toBe('itunes');
      expect(normalized.providerTrackId).toBe('1122782283');
      expect(normalized.title).toBe('Yellow');
      expect(normalized.artist).toBe('Coldplay');
      expect(normalized.album).toBe('Parachutes');
      expect(normalized.durationMs).toBe(269208);
      // Verify artwork was upgraded from 100x100 to 600x600
      expect(normalized.artworkUrl).toBe('https://is1-ssl.mzstatic.com/image/thumb/Music/600x600bb.jpg');
      expect(normalized.previewUrl).toBe('https://audio-ssl.itunes.apple.com/preview.m4a');
      expect(normalized.playbackType).toBe('preview');
      expect(normalized.capabilities).toContain('PREVIEW');
    });

    it('identifies tracks without previewUrl as playbackType none', () => {
      const mockDto: ItunesTrackDto = {
        trackId: 1234,
        trackName: 'Silent Track',
        artistName: 'Artist',
        trackTimeMillis: 60000
      };

      const normalized = client.normalizeTrack(mockDto);
      expect(normalized.playbackType).toBe('none');
      expect(normalized.previewUrl).toBeUndefined();
    });
  });

  describe('search', () => {
    it('returns empty array when query is empty string', async () => {
      const results = await client.search('   ');
      expect(results).toEqual([]);
    });

    it('successfully parses iTunes results', async () => {
      const mockPayload = {
        resultCount: 1,
        results: [
          {
            trackId: 999,
            trackName: 'Viva La Vida',
            artistName: 'Coldplay',
            trackTimeMillis: 242000
          }
        ]
      };

      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => mockPayload
      } as Response);

      const tracks = await client.search('coldplay');
      expect(tracks).toHaveLength(1);
      expect(tracks[0].title).toBe('Viva La Vida');
      expect(tracks[0].provider).toBe('itunes');
    });
  });
});
