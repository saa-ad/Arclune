import { describe, it, expect, vi, beforeEach } from 'vitest';
import { AudiusApiClient } from '../services/api/AudiusApiClient';
import { ITunesApiClient } from '../services/api/ITunesApiClient';
import { Track } from '../types';

describe('Search & Discovery Extensions', () => {
  let audiusClient: AudiusApiClient;
  let itunesClient: ITunesApiClient;

  beforeEach(() => {
    vi.restoreAllMocks();
    audiusClient = new AudiusApiClient();
    itunesClient = new ITunesApiClient();
  });

  describe('Audius Trending with Genre Filter', () => {
    it('appends genre parameter to trending query', async () => {
      const fetchSpy = vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => ({
          data: [
            {
              id: 'aud_1',
              title: 'Electronic Beat',
              user: { name: 'Producer X' },
              duration: 210,
              genre: 'Electronic'
            }
          ]
        })
      } as any);

      const tracks = await audiusClient.getTrending(5, 'Electronic');
      expect(tracks).toHaveLength(1);
      expect(tracks[0].title).toBe('Electronic Beat');
      expect(tracks[0].provider).toBe('audius');

      // Verify URL called contained genre=Electronic
      const calledUrl = fetchSpy.mock.calls[0][0] as string;
      expect(calledUrl).toContain('genre=Electronic');
      expect(calledUrl).toContain('limit=5');
    });
  });

  describe('iTunes Top Charts RSS Feed', () => {
    it('parses Apple Music RSS JSON into normalized preview tracks', async () => {
      const mockRssPayload = {
        feed: {
          entry: [
            {
              id: { attributes: { 'im:id': '987654' } },
              'im:name': { label: 'Chart Topper' },
              'im:artist': { label: 'Pop Star' },
              'im:collection': { 'im:name': { label: 'Hit Album' } },
              'im:image': [
                { label: 'https://example.com/100x100bb.jpg' }
              ],
              'im:duration': { label: '195000' },
              category: { attributes: { label: 'Pop' } },
              link: [
                {
                  attributes: {
                    rel: 'enclosure',
                    href: 'https://audio-ssl.itunes.apple.com/preview.m4a'
                  }
                }
              ]
            }
          ]
        }
      };

      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: true,
        json: async () => mockRssPayload
      } as any);

      const charts = await itunesClient.getTopCharts(10);
      expect(charts).toHaveLength(1);
      expect(charts[0].id).toBe('itunes:987654');
      expect(charts[0].title).toBe('Chart Topper');
      expect(charts[0].artist).toBe('Pop Star');
      expect(charts[0].album).toBe('Hit Album');
      expect(charts[0].previewUrl).toBe('https://audio-ssl.itunes.apple.com/preview.m4a');
      expect(charts[0].playbackType).toBe('preview');
      expect(charts[0].genre).toBe('Pop');
    });

    it('returns empty list gracefully if chart fetch fails or returns bad format', async () => {
      vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce({
        ok: false,
        status: 500
      } as any);

      const charts = await itunesClient.getTopCharts(5);
      expect(charts).toEqual([]);
    });
  });

  describe('Search Filtering & Sorting Logic', () => {
    const rawSearchResults: Track[] = [
      { id: '1', title: 'Bravo', artist: 'Charlie', album: 'Alb', durationMs: 120000 }, // 2m (short)
      { id: '2', title: 'Alpha', artist: 'Echo', album: 'Alb', durationMs: 240000 },    // 4m (medium)
      { id: '3', title: 'Delta', artist: 'Alpha', album: 'Alb', durationMs: 360000 },   // 6m (long)
    ];

    it('filters tracks by duration categories accurately', () => {
      // Short: < 3 min (180,000 ms)
      const short = rawSearchResults.filter(t => t.durationMs > 0 && t.durationMs < 180000);
      expect(short.map(t => t.id)).toEqual(['1']);

      // Medium: 3 - 5 min (180,000 - 300,000 ms)
      const medium = rawSearchResults.filter(t => t.durationMs >= 180000 && t.durationMs <= 300000);
      expect(medium.map(t => t.id)).toEqual(['2']);

      // Long: > 5 min (300,000 ms)
      const long = rawSearchResults.filter(t => t.durationMs > 300000);
      expect(long.map(t => t.id)).toEqual(['3']);
    });

    it('sorts tracks accurately by title, artist, and duration', () => {
      // Title A-Z
      const byTitle = [...rawSearchResults].sort((a, b) => a.title.localeCompare(b.title));
      expect(byTitle.map(t => t.title)).toEqual(['Alpha', 'Bravo', 'Delta']);

      // Artist A-Z
      const byArtist = [...rawSearchResults].sort((a, b) => a.artist.localeCompare(b.artist));
      expect(byArtist.map(t => t.artist)).toEqual(['Alpha', 'Charlie', 'Echo']);

      // Duration Ascending
      const byDurationAsc = [...rawSearchResults].sort((a, b) => a.durationMs - b.durationMs);
      expect(byDurationAsc.map(t => t.id)).toEqual(['1', '2', '3']);

      // Duration Descending
      const byDurationDesc = [...rawSearchResults].sort((a, b) => b.durationMs - a.durationMs);
      expect(byDurationDesc.map(t => t.id)).toEqual(['3', '2', '1']);
    });
  });
});
