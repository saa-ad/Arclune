import { describe, it, expect, beforeEach } from 'vitest';
import { PlaylistsRepository } from '../services/storage/PlaylistsRepository';
import { IndexedDbClient } from '../services/storage/IndexedDbClient';
import { LrcParser } from '../services/lyrics/LrcParser';
import { LrcLibClient } from '../services/lyrics/LrcLibClient';
import { LyricsService } from '../services/lyrics/LyricsService';
import { Track } from '../types';

describe('Phase 8.5.1 Refinements & Regressions', () => {
  let client: IndexedDbClient;
  let repo: PlaylistsRepository;

  const track1: Track = {
    id: 'test:1',
    provider: 'itunes',
    title: 'Notion',
    artist: 'The Rare Occasions',
    album: 'Notion',
    durationMs: 30000,
    playbackType: 'preview',
    artworkUrl: 'https://example.com/notion.jpg'
  };

  const track2: Track = {
    id: 'test:2',
    provider: 'jiosaavn',
    title: 'Midnight Transmission',
    artist: 'Lunar Static',
    album: 'Frequencies',
    durationMs: 198000,
    playbackType: 'full',
    artworkUrl: 'https://example.com/midnight.jpg'
  };

  beforeEach(() => {
    client = new IndexedDbClient();
    repo = new PlaylistsRepository(client);
  });

  // ── 1. Playlist Addition, Stale State & Duplicate Prevention ───────────
  describe('1. Playlist Reliability & State Freshness', () => {
    it('prevents duplicate track additions in PlaylistsRepository', async () => {
      const pl = await repo.create('Favorites 2026');
      const firstAdd = await repo.addTrack(pl.id, track1);
      expect(firstAdd.trackCount).toBe(1);
      expect(firstAdd.tracks.length).toBe(1);

      // Attempt second add of identical track
      const duplicateAdd = await repo.addTrack(pl.id, track1);
      expect(duplicateAdd.trackCount).toBe(1);
      expect(duplicateAdd.tracks.length).toBe(1);
      expect(duplicateAdd.tracks[0].id).toBe(track1.id);
    });

    it('allows distinct tracks to be added smoothly and updates metadata', async () => {
      const pl = await repo.create('Multi Mix');
      await repo.addTrack(pl.id, track1);
      const withBoth = await repo.addTrack(pl.id, track2);
      expect(withBoth.trackCount).toBe(2);
      expect(withBoth.durationMs).toBe(228000);
      expect(withBoth.tracks.map(t => t.id)).toEqual(['test:1', 'test:2']);
    });
  });

  // ── 2. Demo Playlists Elimination ─────────────────────────────────────
  describe('2. Elimination of Default / Demo Playlists', () => {
    it('initializes clean storage without seeded demo playlists pl-1, pl-2, pl-3', async () => {
      const all = await repo.getAll();
      const userPlaylists = all.filter(p => !p.isCurated);
      expect(userPlaylists.length).toBe(0);
      const pl1 = await repo.getById('pl-1');
      expect(pl1).toBeNull();
      const pl2 = await repo.getById('pl-2');
      expect(pl2).toBeNull();
      const pl3 = await repo.getById('pl-3');
      expect(pl3).toBeNull();
    });

    it('only stores and retrieves genuine user-created playlists', async () => {
      const created = await repo.create('My Private Playlist');
      const all = await repo.getAll();
      const userPlaylists = all.filter(p => !p.isCurated);
      expect(userPlaylists.length).toBe(1);
      expect(userPlaylists[0].id).toBe(created.id);
      expect(userPlaylists[0].title).toBe('My Private Playlist');
    });
  });

  // ── 3. LRCLIB "Notion" & Word-Level Synchronization ───────────────────
  describe('3. LRCLIB Notion Parity & Word-Level Synchronization', () => {
    const rawNotionYaml = `version: '1.0'
metadata:
  title: Notion
  artist: The Rare Occasions
  duration_ms: 195000
lines:
- text: Sure, it's a calming notion, perpetual in motion
  start_ms: 11810
  end_ms: 17770
  words:
  - text: 'Sure, '
    start_ms: 11810
  - text: 'it''s '
    start_ms: 12130
  - text: 'a '
    start_ms: 12330
  - text: 'calming '
    start_ms: 12470
  - text: 'notion, '
    start_ms: 13750
  - text: 'perpetual '
    start_ms: 14890
  - text: 'in '
    start_ms: 16510
  - text: motion
    start_ms: 16790
- text: But I don't need the comfort of any lies
  start_ms: 17840
  end_ms: 23900
  words:
  - text: 'But '
    start_ms: 17840
  - text: 'I '
    start_ms: 18239
  - text: lies
    start_ms: 21514
plain: |
  Sure it's a calming notion
`;

    it('parses LRCLIB lyricsfile YAML format into lines with word timestamps', () => {
      const lines = LrcParser.parseLyricsFile(rawNotionYaml);
      expect(lines.length).toBe(2);
      expect(lines[0].timeMs).toBe(11810);
      expect(lines[0].text).toBe("Sure, it's a calming notion, perpetual in motion");
      expect(lines[0].words).toBeDefined();
      expect(lines[0].words?.length).toBe(8);

      expect(lines[0].words![0].text).toBe('Sure, ');
      expect(lines[0].words![0].timeMs).toBe(11810);
      expect(lines[0].words![1].text).toBe("it's ");
      expect(lines[0].words![1].timeMs).toBe(12130);
      expect(lines[0].words![7].text).toBe('motion');
      expect(lines[0].words![7].timeMs).toBe(16790);
    });

    it('finds active word index accurately as playback position advances', () => {
      const lines = LrcParser.parseLyricsFile(rawNotionYaml);
      const words = lines[0].words!;

      // Before first word
      expect(LrcParser.findActiveWordIndex(words, 10000)).toBe(-1);

      // At first word (11810)
      expect(LrcParser.findActiveWordIndex(words, 11810)).toBe(0);

      // During "a " (12330 - 12470)
      expect(LrcParser.findActiveWordIndex(words, 12400)).toBe(2);

      // At "motion" (16790+)
      expect(LrcParser.findActiveWordIndex(words, 17000)).toBe(7);
    });

    it('processes raw response with hasWordSync and marks status as word_synced', () => {
      const service = new LyricsService();
      const result = service.processRawResponse({
        id: 1872120,
        trackName: 'Notion',
        artistName: 'The Rare Occasions',
        hasWordSync: true,
        lyricsfile: rawNotionYaml,
        syncedLyrics: '[00:11.85] Sure, it\'s a calming notion'
      }, 'test:1');

      expect(result.status).toBe('word_synced');
      expect(result.syncedLines?.length).toBe(2);
      expect(result.syncedLines![0].words?.length).toBe(8);
    });

    it('does not penalize 30-second preview tracks during candidate selection', () => {
      const client = new LrcLibClient();
      const candidate = client.pickBestCandidate([
        {
          id: 1872120,
          trackName: 'Notion',
          artistName: 'The Rare Occasions',
          duration: 195, // full track duration
          syncedLyrics: '[00:11.85] Sure it is a calming notion',
          hasWordSync: true
        }
      ], {
        title: 'Notion',
        artist: 'The Rare Occasions',
        durationMs: 30000 // 30s preview length
      });

      expect(candidate).not.toBeNull();
      expect(candidate?.id).toBe(1872120);
    });
  });

  // ── 4. Enhanced LRC Inline Word Tag Parsing ───────────────────────────
  describe('4. Enhanced LRC Inline Word Tag Support', () => {
    it('parses inline <mm:ss.xx> tags into words for enhanced LRC', () => {
      const rawEnhanced = '[00:05.00]<00:05.00>Hello <00:05.50>world <00:06.00>now';
      const lines = LrcParser.parse(rawEnhanced);

      expect(lines.length).toBe(1);
      expect(lines[0].text).toBe('Hello world now');
      expect(lines[0].words).toBeDefined();
      expect(lines[0].words?.length).toBe(3);
      expect(lines[0].words![0].text).toBe('Hello ');
      expect(lines[0].words![0].timeMs).toBe(5000);
      expect(lines[0].words![1].text).toBe('world ');
      expect(lines[0].words![1].timeMs).toBe(5500);
      expect(lines[0].words![2].text).toBe('now');
      expect(lines[0].words![2].timeMs).toBe(6000);
    });
  });
});
