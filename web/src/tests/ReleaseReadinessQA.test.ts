import { describe, it, expect, beforeEach } from 'vitest';
import { PlaylistsRepository } from '../services/storage/PlaylistsRepository';
import { SettingsRepository } from '../services/storage/SettingsRepository';
import { IndexedDbClient } from '../services/storage/IndexedDbClient';
import { BackendApiClient } from '../services/api/BackendApiClient';
import { AudiusApiClient } from '../services/api/AudiusApiClient';
import { ITunesApiClient } from '../services/api/ITunesApiClient';
import { LrcLibClient } from '../services/api/../lyrics/LrcLibClient';

describe('Phase 8: Release Readiness & Quality Assurance', () => {
  describe('Security & Input Sanitization', () => {
    it('normalizes base URLs with trailing slashes in all API clients', () => {
      const backend = new BackendApiClient('http://localhost:8080///');
      const audius = new AudiusApiClient('https://discoveryprovider.audius.co/v1/');
      const itunes = new ITunesApiClient('https://itunes.apple.com/');
      const lrclib = new LrcLibClient({ baseUrl: 'https://lrclib.net/api///' });

      expect((backend as any).baseUrl).toBe('http://localhost:8080');
      expect((audius as any).baseUrl).toBe('https://discoveryprovider.audius.co/v1');
      expect((itunes as any).baseUrl).toBe('https://itunes.apple.com');
      expect((lrclib as any).baseUrl).toBe('https://lrclib.net/api');
    });

    it('safely handles special characters and potential XSS strings in playlist creation', async () => {
      const client = new IndexedDbClient();
      const repo = new PlaylistsRepository(client);

      const maliciousTitle = '<script>alert("XSS")</script> Midnight Echoes';
      const maliciousDesc = '<img src=x onerror=alert(1)> Ambient & Focus';

      const playlist = await repo.create(maliciousTitle, maliciousDesc);

      // Verify the string is stored cleanly as text data without execution or stripping
      expect(playlist.title).toBe(maliciousTitle.trim());
      expect(playlist.description).toBe(maliciousDesc.trim());

      // Verify retrieval from storage
      const fetched = await repo.getById(playlist.id);
      expect(fetched?.title).toBe(maliciousTitle.trim());
      expect(fetched?.description).toBe(maliciousDesc.trim());
    });

    it('handles empty or whitespace-only playlist titles gracefully with safe fallback', async () => {
      const client = new IndexedDbClient();
      const repo = new PlaylistsRepository(client);

      const playlist = await repo.create('   ', '   ');
      expect(playlist.title).toBe('Untitled Playlist');
      expect(playlist.description).toBe('');
    });
  });

  describe('Privacy & Data Governance', () => {
    it('stores only local preferences and zero personal tracking data in SettingsRepository', async () => {
      const client = new IndexedDbClient();
      const settingsRepo = new SettingsRepository(client);

      const settings = await settingsRepo.getSettings();
      const keys = Object.keys(settings);

      // Verify only authorized preference keys exist
      const authorizedKeys = ['volume', 'isMuted', 'repeatMode', 'shuffle', 'hasDismissedWelcome', 'sidebarCompact'];
      keys.forEach((k) => {
        expect(authorizedKeys).toContain(k);
      });

      // Confirm absence of user identifiers, tokens, emails, or analytics IDs
      expect((settings as any).userId).toBeUndefined();
      expect((settings as any).token).toBeUndefined();
      expect((settings as any).email).toBeUndefined();
      expect((settings as any).trackingId).toBeUndefined();
    });
  });

  describe('Local Data Integrity & Boundary Safety', () => {
    let client: IndexedDbClient;
    let repo: PlaylistsRepository;

    beforeEach(() => {
      client = new IndexedDbClient();
      repo = new PlaylistsRepository(client);
    });

    it('gracefully ignores out-of-bounds reorder requests without corrupting playlist tracks', async () => {
      const playlist = await repo.create('Boundary Test');
      const track1 = { id: 't1', title: 'Song 1', artist: 'Artist 1', album: 'Album', durationMs: 180000, streamUri: 'http://a.mp3' };
      const track2 = { id: 't2', title: 'Song 2', artist: 'Artist 2', album: 'Album', durationMs: 200000, streamUri: 'http://b.mp3' };

      await repo.addTrack(playlist.id, track1);
      await repo.addTrack(playlist.id, track2);

      // Invalid fromIndex (< 0)
      const r1 = await repo.reorderTracks(playlist.id, -1, 1);
      expect(r1.tracks.map((t) => t.id)).toEqual(['t1', 't2']);

      // Invalid toIndex (>= length)
      const r2 = await repo.reorderTracks(playlist.id, 0, 99);
      expect(r2.tracks.map((t) => t.id)).toEqual(['t1', 't2']);

      // Same index
      const r3 = await repo.reorderTracks(playlist.id, 0, 0);
      expect(r3.tracks.map((t) => t.id)).toEqual(['t1', 't2']);

      // Valid reorder
      const r4 = await repo.reorderTracks(playlist.id, 0, 1);
      expect(r4.tracks.map((t) => t.id)).toEqual(['t2', 't1']);
    });

    it('gracefully handles track removal with invalid indices', async () => {
      const playlist = await repo.create('Removal Test');
      const track = { id: 't1', title: 'Song 1', artist: 'Artist 1', album: 'Album', durationMs: 180000, streamUri: 'http://a.mp3' };
      await repo.addTrack(playlist.id, track);

      // Out of bounds remove
      const r1 = await repo.removeTrack(playlist.id, 99);
      expect(r1.tracks.length).toBe(1);

      const r2 = await repo.removeTrack(playlist.id, -5);
      expect(r2.tracks.length).toBe(1);

      // Valid remove
      const r3 = await repo.removeTrack(playlist.id, 0);
      expect(r3.tracks.length).toBe(0);
    });

    it('prevents deletion of system curated pinned playlists', async () => {
      const all = await repo.getAll();
      const pinned = all.find((p) => p.isPinned);

      if (pinned) {
        await expect(repo.delete(pinned.id)).rejects.toThrow('Cannot delete a system-curated or pinned playlist.');
      }
    });
  });
});
