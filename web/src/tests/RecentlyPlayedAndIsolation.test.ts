import { describe, it, expect, beforeEach } from 'vitest';
import { HistoryRepository, MAX_HISTORY_ITEMS } from '../services/storage/HistoryRepository';
import { FavoritesRepository } from '../services/storage/FavoritesRepository';
import { PlaylistsRepository } from '../services/storage/PlaylistsRepository';
import { IndexedDbClient } from '../services/storage/IndexedDbClient';
import { PlaybackController } from '../services/player/PlaybackController';
import { Track } from '../types';
import {
  DEV_GIFT_PLAYLIST_1_ID,
  DEV_GIFT_PLAYLIST_2_ID
} from '../services/storage/DeveloperGiftPlaylists';

// Mock Track Factory
const createMockTrack = (id: string, title: string = 'Test Song'): Track => ({
  id,
  title,
  artist: 'Test Artist',
  album: 'Test Album',
  durationMs: 180000,
  provider: 'jamendo',
  streamUri: `https://example.com/audio-${id}.mp3`,
  playbackType: 'full',
  capabilities: ['STREAM', 'METADATA']
});

describe('Phase 8.8 — Recently Played, Data Isolation & Personal Library Audit Suite', () => {
  let dbClient: IndexedDbClient;
  let historyRepo: HistoryRepository;
  let favoritesRepo: FavoritesRepository;
  let playlistsRepo: PlaylistsRepository;

  beforeEach(() => {
    // In test environment, IndexedDbClient falls back to memory mode
    dbClient = new IndexedDbClient();
    historyRepo = new HistoryRepository(dbClient);
    favoritesRepo = new FavoritesRepository(dbClient);
    playlistsRepo = new PlaylistsRepository(dbClient);
  });

  // ── 1. Recently Played Genuine History System ─────────────────────────

  describe('1. Genuine Listening History System', () => {
    it('starts completely empty for a new visitor without placeholder data', async () => {
      const history = await historyRepo.getAll();
      expect(history).toEqual([]);
      expect(history.length).toBe(0);
    });

    it('records a track into history when playback successfully starts', async () => {
      const track1 = createMockTrack('jamendo:101', 'Atmospheric Reverie');
      await historyRepo.record(track1);

      const history = await historyRepo.getAll();
      expect(history.length).toBe(1);
      expect(history[0].id).toBe('jamendo:101');
      expect(history[0].title).toBe('Atmospheric Reverie');
      expect(history[0].playedAt).toBeGreaterThan(0);
    });

    it('sorts history newest first (playedAt descending)', async () => {
      const track1 = createMockTrack('jamendo:1', 'First Track');
      const track2 = createMockTrack('jamendo:2', 'Second Track');
      const track3 = createMockTrack('jamendo:3', 'Third Track');

      await historyRepo.record(track1);
      // Small artificial delay to guarantee timestamp ordering
      await new Promise(r => setTimeout(r, 10));
      await historyRepo.record(track2);
      await new Promise(r => setTimeout(r, 10));
      await historyRepo.record(track3);

      const history = await historyRepo.getAll();
      expect(history.map(t => t.id)).toEqual(['jamendo:3', 'jamendo:2', 'jamendo:1']);
    });

    it('deduplicates repeated plays and moves the track to the top with an updated timestamp', async () => {
      const track1 = createMockTrack('jamendo:1', 'Repeated Song');
      const track2 = createMockTrack('jamendo:2', 'Intervening Song');

      await historyRepo.record(track1);
      await new Promise(r => setTimeout(r, 10));
      await historyRepo.record(track2);
      await new Promise(r => setTimeout(r, 10));

      // Re-play track1
      await historyRepo.record(track1);

      const history = await historyRepo.getAll();
      expect(history.length).toBe(2);
      expect(history[0].id).toBe('jamendo:1'); // Track 1 back on top!
      expect(history[1].id).toBe('jamendo:2');
    });

    it('enforces history bound of MAX_HISTORY_ITEMS (50 unique tracks) without memory leakage', async () => {
      // Record 55 tracks
      for (let i = 1; i <= 55; i++) {
        await historyRepo.record(createMockTrack(`jamendo:${i}`, `Song ${i}`));
      }

      const history = await historyRepo.getAll();
      expect(history.length).toBe(MAX_HISTORY_ITEMS); // Exactly 50!
      expect(history[0].id).toBe('jamendo:55'); // Newest
      expect(history[history.length - 1].id).toBe('jamendo:6'); // Oldest surviving
    });

    it('reactively notifies subscribers when a new track is recorded or cleared', async () => {
      const notifications: number[] = [];
      const unsub = historyRepo.subscribe((tracks) => {
        notifications.push(tracks.length);
      });

      await historyRepo.record(createMockTrack('jamendo:alpha', 'Alpha'));
      await historyRepo.record(createMockTrack('jamendo:beta', 'Beta'));
      await historyRepo.clear();

      unsub();
      expect(notifications).toEqual([1, 2, 0]);
    });

    it('clears all history cleanly', async () => {
      await historyRepo.record(createMockTrack('jamendo:1', 'Song 1'));
      expect((await historyRepo.getAll()).length).toBe(1);

      await historyRepo.clear();
      expect((await historyRepo.getAll()).length).toBe(0);
    });

    it('omits streamUri on write to history (ingress sanitization)', async () => {
      const trackWithStream = createMockTrack('jiosaavn:hist_1', 'Streamed Song');
      trackWithStream.streamUri = 'https://aac.saavncdn.com/streamed_hist.mp4';
      trackWithStream.previewUrl = 'https://apple.com/preview.m4a';

      await historyRepo.record(trackWithStream);

      // Verify raw record stored in IndexedDbClient
      const rawStored = await dbClient.get<any>('history', 'jiosaavn:hist_1');
      expect(rawStored).not.toBeNull();
      expect(rawStored.streamUri).toBeUndefined();
      expect('streamUri' in rawStored).toBe(false);
      expect(rawStored.previewUrl).toBe('https://apple.com/preview.m4a');
      expect(rawStored.title).toBe('Streamed Song');
      expect(typeof rawStored.playedAt).toBe('number');

      // Verify original track was not mutated
      expect(trackWithStream.streamUri).toBe('https://aac.saavncdn.com/streamed_hist.mp4');
    });

    it('removes legacy streamUri from history records on read (egress sanitization)', async () => {
      // Seed a legacy history record containing an expired streamUri
      await dbClient.put('history', {
        id: 'jiosaavn:legacy_hist',
        title: 'Legacy Played Song',
        artist: 'Legacy Artist',
        album: 'Legacy Album',
        durationMs: 150000,
        provider: 'jiosaavn',
        providerTrackId: 'legacy_hist',
        streamUri: 'https://aac.saavncdn.com/expired_history.mp4',
        previewUrl: 'https://apple.com/preview.m4a',
        playedAt: Date.now() - 50000
      });

      const all = await historyRepo.getAll();
      const found = all.find(t => t.id === 'jiosaavn:legacy_hist');
      expect(found).toBeDefined();
      expect((found as any).streamUri).toBeUndefined();
      expect('streamUri' in found!).toBe(false);
      expect(found!.previewUrl).toBe('https://apple.com/preview.m4a');
      expect(found!.playedAt).toBeGreaterThan(0);
    });
  });

  // ── 2. PlaybackController Integration with History ────────────────────

  describe('2. PlaybackController History Hook Verification', () => {
    it('notifies playback started only when audio engine genuinely begins playing', async () => {
      const recorded: Track[] = [];
      const trackA = createMockTrack('jamendo:track-a', 'Track A');
      const trackB = createMockTrack('jamendo:track-b', 'Track B');

      const controller = new PlaybackController([trackA, trackB]);
      controller.subscribePlaybackStarted((track) => {
        recorded.push(track);
      });

      // Emulate audio engine play event
      (controller as any).handlePlay();
      expect(recorded.length).toBe(1);
      expect(recorded[0].id).toBe('jamendo:track-a');

      // Unpausing / resuming does NOT trigger a duplicate record
      (controller as any).handlePause();
      (controller as any).handlePlay();
      expect(recorded.length).toBe(1); // Still 1!

      // Loading a new track and playing it records the new track
      await controller.playTrack(trackB);
      (controller as any).handlePlay();
      expect(recorded.length).toBe(2);
      expect(recorded[1].id).toBe('jamendo:track-b');
    });

    it('does not record tracks merely queued or failing before play', async () => {
      const recorded: Track[] = [];
      const controller = new PlaybackController([]);
      controller.subscribePlaybackStarted((track) => {
        recorded.push(track);
      });

      // Track merely queued
      controller.addToQueue(createMockTrack('jamendo:queued', 'Queued Track'));
      expect(recorded.length).toBe(0);

      // Track failed before play (handlePlay never called)
      (controller as any).handleError('Audio file corrupted');
      expect(recorded.length).toBe(0);
    });
  });

  // ── 3. Unwanted 4-Track Liked Songs Elimination ──────────────────────

  describe('3. Liked Songs Authenticity & Demo Elimination', () => {
    it('ensures Liked Songs is genuinely empty for new visitors', async () => {
      const favs = await favoritesRepo.getAll();
      expect(favs).toEqual([]);
      expect(favs.length).toBe(0);
    });

    it('filters out legacy pl-liked from PlaylistsRepository', async () => {
      // Simulate legacy pl-liked stored in database
      await dbClient.put('playlists', {
        id: 'pl-liked',
        title: 'Liked Songs',
        description: 'Fake demo collection',
        createdAt: Date.now(),
        updatedAt: Date.now(),
        tracks: [createMockTrack('fake:1')]
      });

      const playlists = await playlistsRepo.getAll();
      const hasPlLiked = playlists.some(p => p.id === 'pl-liked');
      expect(hasPlLiked).toBe(false);
    });

    it('preserves genuine user favorites when tracks are liked and unliked', async () => {
      const song1 = createMockTrack('jamendo:real1', 'Real Liked Track 1');
      const song2 = createMockTrack('jamendo:real2', 'Real Liked Track 2');

      expect(await favoritesRepo.isLiked(song1.id)).toBe(false);

      // User likes song1
      await favoritesRepo.toggle(song1);
      expect(await favoritesRepo.isLiked(song1.id)).toBe(true);
      expect((await favoritesRepo.getAll()).length).toBe(1);

      // User likes song2
      await favoritesRepo.toggle(song2);
      expect((await favoritesRepo.getAll()).length).toBe(2);

      // User unlikes song1
      await favoritesRepo.toggle(song1);
      expect(await favoritesRepo.isLiked(song1.id)).toBe(false);
      expect((await favoritesRepo.getAll()).length).toBe(1);
      expect((await favoritesRepo.getAll())[0].id).toBe('jamendo:real2');
    });

    it('preserves developer gift playlists alongside genuine user playlists', async () => {
      const playlists = await playlistsRepo.getAll();
      const ids = playlists.map(p => p.id);

      expect(ids).toContain(DEV_GIFT_PLAYLIST_1_ID);
      expect(ids).toContain(DEV_GIFT_PLAYLIST_2_ID);

      // User creates custom playlist
      const userPlaylist = await playlistsRepo.create('Late Night Synthwave', 'Custom user collection');
      const updatedList = await playlistsRepo.getAll();

      expect(updatedList.some(p => p.id === userPlaylist.id)).toBe(true);
      expect(updatedList.some(p => p.id === DEV_GIFT_PLAYLIST_1_ID)).toBe(true);
      expect(updatedList.some(p => p.id === DEV_GIFT_PLAYLIST_2_ID)).toBe(true);
    });
  });

  // ── 4. Strict Browser Data Independence (Multi-Profile Audit) ─────────

  describe('4. Mandatory Two-Profile Verification (Browser Profile Isolation)', () => {
    it('guarantees complete isolation between Profile A and Profile B', async () => {
      // Profile A Database & Repositories
      const clientA = new IndexedDbClient();
      const favRepoA = new FavoritesRepository(clientA);
      const histRepoA = new HistoryRepository(clientA);
      const plRepoA = new PlaylistsRepository(clientA);

      // Profile B Database & Repositories (Independent Profile / Sandbox)
      const clientB = new IndexedDbClient();
      const favRepoB = new FavoritesRepository(clientB);
      const histRepoB = new HistoryRepository(clientB);
      const plRepoB = new PlaylistsRepository(clientB);

      // Action in Profile A: Like a song, play a song, create custom playlist
      const trackA = createMockTrack('jamendo:alpha-1', 'Profile A Favorite Song');
      await favRepoA.add(trackA);
      await histRepoA.record(trackA);
      const customPlA = await plRepoA.create('Profile A Workout Beats');

      // Assert Profile A state
      expect(await favRepoA.isLiked(trackA.id)).toBe(true);
      expect((await favRepoA.getAll()).length).toBe(1);
      expect((await histRepoA.getAll()).length).toBe(1);
      expect((await plRepoA.getAll()).some(p => p.id === customPlA.id)).toBe(true);

      // Assert Profile B is completely pristine and unaffected!
      expect(await favRepoB.isLiked(trackA.id)).toBe(false);
      expect(await favRepoB.getAll()).toEqual([]);
      expect(await histRepoB.getAll()).toEqual([]);
      const plB = await plRepoB.getAll();
      expect(plB.some(p => p.id === customPlA.id)).toBe(false);

      // Action in Profile B: Like a completely different song
      const trackB = createMockTrack('jamendo:beta-1', 'Profile B Jazz Chill');
      await favRepoB.add(trackB);

      // Verify Profile A is unaffected by Profile B's actions!
      expect(await favRepoA.isLiked(trackB.id)).toBe(false);
      expect((await favRepoA.getAll()).map(t => t.id)).toEqual([trackA.id]);
      expect((await favRepoB.getAll()).map(t => t.id)).toEqual([trackB.id]);
    });
  });
});
