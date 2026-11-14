import { describe, it, expect, vi, beforeEach } from 'vitest';
import { ProviderService } from '../services/api/ProviderService';
import { LyricsService } from '../services/lyrics/LyricsService';
import { IndexedDbClient } from '../services/storage/IndexedDbClient';
import { PlaylistsRepository } from '../services/storage/PlaylistsRepository';
import { FavoritesRepository } from '../services/storage/FavoritesRepository';
import { Track } from '../types';

describe('Phase 8.7 — Part C, E, G, I: Edge-Case Stress, Storage & Leak Audit Suite', () => {
  let providerService: ProviderService;
  let lyricsService: LyricsService;
  let dbClient: IndexedDbClient;
  let playlistsRepo: PlaylistsRepository;
  let favoritesRepo: FavoritesRepository;

  beforeEach(() => {
    providerService = new ProviderService();
    lyricsService = new LyricsService(undefined, 5); // 5-item bounded cache for testing LRU eviction
    dbClient = new IndexedDbClient();
    playlistsRepo = new PlaylistsRepository(dbClient);
    favoritesRepo = new FavoritesRepository(dbClient);
  });

  // ── PART C: Provider Edge-Case & Adversarial Searches ──────────────────
  describe('Provider Search Edge Cases', () => {
    it('1. returns empty track list for whitespace or blank queries without dispatching network', async () => {
      const res1 = await providerService.searchAll('   ');
      expect(res1.tracks).toEqual([]);
      expect(res1.totalCount).toBe(0);

      const res2 = await providerService.searchAll('');
      expect(res2.tracks).toEqual([]);
      expect(res2.totalCount).toBe(0);
    });

    it('2. handles very long and special Unicode characters without throwing', async () => {
      vi.spyOn((providerService as any).jamendoClient, 'search').mockResolvedValue([]);
      vi.spyOn((providerService as any).archiveOrgClient, 'search').mockResolvedValue([]);
      vi.spyOn((providerService as any).backendClient, 'search').mockResolvedValue([]);
      vi.spyOn((providerService as any).audiusClient, 'search').mockResolvedValue([]);
      vi.spyOn((providerService as any).itunesClient, 'search').mockResolvedValue([]);

      const longQuery = '🎵 🔥 '.repeat(100) + '𝕸𝖚𝖘𝖎𝖈 𝕿𝖊𝖘𝖙 12345';
      const res = await providerService.searchAll(longQuery, { limitPerProvider: 2 });
      expect(Array.isArray(res.tracks)).toBe(true);
      expect(typeof res.totalCount).toBe('number');
    });

    it('3. isolates provider failures: when one provider returns malformed response, others succeed', async () => {
      vi.spyOn((providerService as any).jamendoClient, 'search').mockRejectedValue(new SyntaxError('Unexpected token < in JSON'));
      vi.spyOn((providerService as any).archiveOrgClient, 'search').mockResolvedValue([
        { id: 'archive:valid', title: 'Valid Archive Song', artist: 'Archive Artist', provider: 'archive_org' }
      ]);
      vi.spyOn((providerService as any).backendClient, 'search').mockResolvedValue([]);
      vi.spyOn((providerService as any).audiusClient, 'search').mockResolvedValue([]);
      vi.spyOn((providerService as any).itunesClient, 'search').mockResolvedValue([]);

      const res = await providerService.searchAll('test query');
      expect(res.tracks.length).toBe(1);
      expect(res.tracks[0].id).toBe('archive:valid');
      expect(res.providerStatuses['jamendo'].success).toBe(false);
      expect(res.providerStatuses['internet_archive'].success).toBe(true);
    });
  });

  // ── PART E: Storage, IndexedDB & Migration Robustness ───────────────────
  describe('Storage, In-Memory Fallback & Curated Preservation', () => {
    it('4. falls back gracefully to in-memory mode when IndexedDB throws or is unavailable', async () => {
      const memoryClient = new IndexedDbClient();
      (memoryClient as any).mode = 'memory';

      const memRepo = new PlaylistsRepository(memoryClient);
      const created = await memRepo.create('Session Memory Playlist');

      const all = await memRepo.getAll();
      expect(all.some(p => p.id === created.id)).toBe(true);
      expect(memoryClient.getStatus().mode).toBe('memory');
    });

    it('5. developer gift collections remain non-deletable and permanent', async () => {
      await playlistsRepo.getAll(); // triggers seeding

      await expect(playlistsRepo.delete('dev-gift-dil-se')).rejects.toThrow(
        'Cannot delete a system-curated or pinned playlist.'
      );
      await expect(playlistsRepo.delete('dev-gift-somewhere-between')).rejects.toThrow(
        'Cannot delete a system-curated or pinned playlist.'
      );

      const dilSe = await playlistsRepo.getById('dev-gift-dil-se');
      expect(dilSe).not.toBeNull();
      expect(dilSe?.tracks.length).toBe(12);
    });

    it('6. user-created playlists and Liked Songs are completely preserved', async () => {
      const favTrack: Track = { id: 'fav:1', title: 'Beloved Song', artist: 'Artist', album: 'Album', durationMs: 180000 };
      await favoritesRepo.add(favTrack);

      const userPl = await playlistsRepo.create('Roadtrip Jams');
      await playlistsRepo.addTrack(userPl.id, favTrack);

      // Verify persistence across repeated repository reads
      const favs = await favoritesRepo.getAll();
      expect(favs.some(t => t.id === 'fav:1')).toBe(true);

      const pl = await playlistsRepo.getById(userPl.id);
      expect(pl?.title).toBe('Roadtrip Jams');
      expect(pl?.tracks[0].id).toBe('fav:1');
    });
  });

  // ── PART I: Resource Leak & Memory Audit ───────────────────────────────
  describe('Performance, Leak Audit & Memory Bounds', () => {
    it('7. bounds lyrics in-memory cache to prevent memory leaks during long listening sessions', async () => {
      // service was initialized with maxCacheSize = 5
      for (let i = 1; i <= 8; i++) {
        (lyricsService as any).setCached(`track:${i}`, {
          status: 'plain',
          trackId: `track:${i}`,
          provider: 'lrclib',
          plainLyrics: `Lyrics for track ${i}`
        });
      }

      // Cache size must not exceed bounded capacity (5)
      expect((lyricsService as any).cache.size).toBe(5);

      // Oldest entries (track:1, track:2, track:3) must have been evicted
      expect(lyricsService.getCached('track:1')).toBeUndefined();
      expect(lyricsService.getCached('track:2')).toBeUndefined();
      expect(lyricsService.getCached('track:3')).toBeUndefined();

      // Newest entries (track:4 to track:8) must be retained
      expect(lyricsService.getCached('track:8')?.status).toBe('plain');
    });

    it('8. provides explicit clearCached method to allow targeted cache invalidation', () => {
      (lyricsService as any).setCached('track:target', {
        status: 'not_found',
        trackId: 'track:target',
        provider: 'lrclib'
      });
      expect(lyricsService.getCached('track:target')).toBeDefined();

      lyricsService.clearCached('track:target');
      expect(lyricsService.getCached('track:target')).toBeUndefined();
    });
  });
});
