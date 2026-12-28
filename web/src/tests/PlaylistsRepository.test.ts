import { describe, it, expect, beforeEach } from 'vitest';
import { PlaylistsRepository } from '../services/storage/PlaylistsRepository';
import { IndexedDbClient } from '../services/storage/IndexedDbClient';
import { Track } from '../types';

describe('PlaylistsRepository', () => {
  let client: IndexedDbClient;
  let repo: PlaylistsRepository;

  const trackA: Track = {
    id: 'jiosaavn:pid_a',
    provider: 'jiosaavn',
    providerTrackId: 'pid_a',
    title: 'Track Alpha',
    artist: 'Artist A',
    album: 'Album A',
    durationMs: 180000,
    artworkUrl: 'https://example.com/cover_a.jpg'
  };

  const trackB: Track = {
    id: 'audius:aud_b',
    provider: 'audius',
    providerTrackId: 'aud_b',
    title: 'Track Beta',
    artist: 'Artist B',
    album: 'Album B',
    durationMs: 220000,
    artworkUrl: 'https://example.com/cover_b.jpg'
  };

  const trackC: Track = {
    id: 'itunes:it_c',
    provider: 'itunes',
    providerTrackId: 'it_c',
    title: 'Track Gamma',
    artist: 'Artist C',
    album: 'Album C',
    durationMs: 30000
  };

  beforeEach(() => {
    client = new IndexedDbClient();
    repo = new PlaylistsRepository(client);
  });

  it('creates a new empty playlist with accurate metadata', async () => {
    const pl = await repo.create('Late Night Synth', 'Atmospheric nocturnal beats');
    expect(pl.id).toBeDefined();
    expect(pl.title).toBe('Late Night Synth');
    expect(pl.description).toBe('Atmospheric nocturnal beats');
    expect(pl.trackCount).toBe(0);
    expect(pl.durationMs).toBe(0);
    expect(pl.tracks).toEqual([]);
    expect(pl.isPinned).toBe(false);
  });

  it('updates playlist title and description', async () => {
    const pl = await repo.create('Old Name', 'Old Description');
    const updated = await repo.update(pl.id, {
      title: 'New Name',
      description: 'New Description'
    });

    expect(updated.title).toBe('New Name');
    expect(updated.description).toBe('New Description');

    const fetched = await repo.getById(pl.id);
    expect(fetched?.title).toBe('New Name');
  });

  it('adds cross-provider tracks and recalculates total duration and track count', async () => {
    const pl = await repo.create('Cross Provider Mix');
    const withA = await repo.addTrack(pl.id, trackA);
    expect(withA.trackCount).toBe(1);
    expect(withA.durationMs).toBe(180000);
    expect(withA.coverUrl).toBe('https://example.com/cover_a.jpg');

    const withB = await repo.addTrack(pl.id, trackB);
    expect(withB.trackCount).toBe(2);
    expect(withB.durationMs).toBe(400000);

    const withC = await repo.addTrack(pl.id, trackC);
    expect(withC.trackCount).toBe(3);
    expect(withC.durationMs).toBe(430000);
    expect(withC.tracks.map(t => t.id)).toEqual(['jiosaavn:pid_a', 'audius:aud_b', 'itunes:it_c']);
  });

  it('removes track from playlist by index and recalculates duration', async () => {
    const pl = await repo.create('Test Remove');
    await repo.addTrack(pl.id, trackA);
    await repo.addTrack(pl.id, trackB);
    await repo.addTrack(pl.id, trackC);

    const afterRemove = await repo.removeTrack(pl.id, 1); // remove trackB
    expect(afterRemove.trackCount).toBe(2);
    expect(afterRemove.durationMs).toBe(210000);
    expect(afterRemove.tracks.map(t => t.id)).toEqual(['jiosaavn:pid_a', 'itunes:it_c']);
  });

  it('reorders tracks in playlist preserving order', async () => {
    const pl = await repo.create('Test Reorder');
    await repo.addTrack(pl.id, trackA);
    await repo.addTrack(pl.id, trackB);
    await repo.addTrack(pl.id, trackC);

    // Current: [trackA, trackB, trackC]. Move index 0 to index 2
    const reordered = await repo.reorderTracks(pl.id, 0, 2);
    expect(reordered.tracks.map(t => t.id)).toEqual(['audius:aud_b', 'itunes:it_c', 'jiosaavn:pid_a']);

    const fetched = await repo.getById(pl.id);
    expect(fetched?.tracks.map(t => t.id)).toEqual(['audius:aud_b', 'itunes:it_c', 'jiosaavn:pid_a']);
  });

  it('deletes user playlist without affecting other playlists', async () => {
    const pl1 = await repo.create('Playlist One');
    const pl2 = await repo.create('Playlist Two');
    await repo.addTrack(pl1.id, trackA);
    await repo.addTrack(pl2.id, trackA); // shared track

    const deleted = await repo.delete(pl1.id);
    expect(deleted).toBe(true);

    expect(await repo.getById(pl1.id)).toBeNull();
    const stillThere = await repo.getById(pl2.id);
    expect(stillThere).not.toBeNull();
    expect(stillThere?.tracks[0].id).toBe(trackA.id); // track in pl2 unaffected
  });

  it('protects pinned system playlists from deletion', async () => {
    const all = await repo.getAll();
    const pinned = all.find(p => p.isPinned);
    if (pinned) {
      await expect(repo.delete(pinned.id)).rejects.toThrow('Cannot delete a system-curated');
    }
  });

  describe('Dil Se For You — Safe Database Reconciliation', () => {
    const unwanted1: Track = {
      id: 'dev:bairagi-ashman',
      title: 'Bairagi',
      artist: 'a.Ashman',
      album: 'Bairagi',
      durationMs: 210000
    };

    const unwanted2: Track = {
      id: 'jiosaavn:fBTGFtki',
      title: 'Par Ab Jo Aayegi Tu',
      artist: 'AUR Group',
      album: 'Par Ab Jo Aayegi Tu',
      durationMs: 200000
    };

    it('Scenario 1: Fresh installation seeds Dil Se without unwanted tracks', async () => {
      await repo.ensureCuratedPlaylistsSeeded();
      const dilSe = await repo.getById('dev-gift-dil-se');
      expect(dilSe).not.toBeNull();
      const ids = dilSe!.tracks.map(t => t.id);
      expect(ids).not.toContain('dev:bairagi-ashman');
      expect(ids).not.toContain('jiosaavn:fBTGFtki');
    });

    it('Scenario 2: Existing installation containing both unwanted tracks is safely reconciled', async () => {
      // Simulate existing stored playlist with both tracks
      await client.put('playlists', {
        id: 'dev-gift-dil-se',
        title: 'Dil Se, For You',
        subtitle: 'A gift from the developer.',
        description: 'A little collection',
        isPinned: true,
        isCurated: true,
        createdAt: 1700000000000,
        updatedAt: 1700000000000,
        tracks: [trackA, unwanted1, trackB, unwanted2, trackC]
      });

      // Run reconciliation
      await repo.ensureCuratedPlaylistsSeeded();

      const reconciled = await repo.getById('dev-gift-dil-se');
      expect(reconciled).not.toBeNull();
      expect(reconciled!.tracks.map(t => t.id)).toEqual([trackA.id, trackB.id, trackC.id]);
    });

    it('Scenario 3: Existing installation containing only one unwanted track is pruned', async () => {
      await client.put('playlists', {
        id: 'dev-gift-dil-se',
        title: 'Dil Se, For You',
        isPinned: true,
        isCurated: true,
        createdAt: 1700000000000,
        updatedAt: 1700000000000,
        tracks: [trackA, unwanted1, trackB]
      });

      await repo.ensureCuratedPlaylistsSeeded();

      const reconciled = await repo.getById('dev-gift-dil-se');
      expect(reconciled!.tracks.map(t => t.id)).toEqual([trackA.id, trackB.id]);
    });

    it('Scenario 4: Existing installation where neither is present remains untouched', async () => {
      await client.put('playlists', {
        id: 'dev-gift-dil-se',
        title: 'Dil Se, For You',
        isPinned: true,
        isCurated: true,
        createdAt: 1700000000000,
        updatedAt: 1700000000000,
        tracks: [trackA, trackB]
      });

      await repo.ensureCuratedPlaylistsSeeded();

      const reconciled = await repo.getById('dev-gift-dil-se');
      expect(reconciled!.tracks.map(t => t.id)).toEqual([trackA.id, trackB.id]);
    });

    it('Scenario 5: User-created playlist containing either track is never touched', async () => {
      const userPl = await repo.create('My Custom Mix', 'User personal playlist');
      await repo.addTrack(userPl.id, unwanted1);
      await repo.addTrack(userPl.id, trackA);

      await repo.ensureCuratedPlaylistsSeeded();

      const userFetched = await repo.getById(userPl.id);
      expect(userFetched).not.toBeNull();
      expect(userFetched!.tracks.map(t => t.id)).toEqual([unwanted1.id, trackA.id]);
    });

    it('Scenario 6: Another curated playlist containing either track is not altered', async () => {
      await client.put('playlists', {
        id: 'dev-gift-somewhere-between',
        title: 'Somewhere Between',
        isPinned: true,
        isCurated: true,
        createdAt: 1700000000001,
        updatedAt: 1700000000001,
        tracks: [trackA, unwanted2]
      });

      await repo.ensureCuratedPlaylistsSeeded();

      const other = await repo.getById('dev-gift-somewhere-between');
      expect(other!.tracks.map(t => t.id)).toEqual([trackA.id, unwanted2.id]);
    });

    it('Scenario 7: Migration runs twice idempotently without corrupting data', async () => {
      await client.put('playlists', {
        id: 'dev-gift-dil-se',
        title: 'Dil Se, For You',
        isPinned: true,
        isCurated: true,
        createdAt: 1700000000000,
        updatedAt: 1700000000000,
        tracks: [trackA, unwanted1, trackB, unwanted2]
      });

      // Pass 1
      await repo.ensureCuratedPlaylistsSeeded();
      const pass1 = await repo.getById('dev-gift-dil-se');

      // Reset repo instance to simulate next page load
      const repo2 = new PlaylistsRepository(client);
      await repo2.ensureCuratedPlaylistsSeeded();
      const pass2 = await repo2.getById('dev-gift-dil-se');

      expect(pass1!.tracks.map(t => t.id)).toEqual([trackA.id, trackB.id]);
      expect(pass2!.tracks.map(t => t.id)).toEqual([trackA.id, trackB.id]);
    });
  });

  describe('Storage Ingress & Egress Sanitization (Slice 1.3A)', () => {
    it('omits streamUri from playlist tracks on write (ingress sanitization)', async () => {
      const pl = await repo.create('Ingress Test Playlist');
      const trackWithStream: Track = {
        ...trackA,
        streamUri: 'https://aac.saavncdn.com/ingress_test.mp4',
        previewUrl: 'https://apple.com/preview.m4a'
      };

      await repo.addTrack(pl.id, trackWithStream);

      // Verify raw stored playlist in IndexedDbClient
      const rawStored = await client.get<any>('playlists', pl.id);
      expect(rawStored).not.toBeNull();
      expect(rawStored.tracks.length).toBe(1);
      expect(rawStored.tracks[0].streamUri).toBeUndefined();
      expect('streamUri' in rawStored.tracks[0]).toBe(false);
      expect(rawStored.tracks[0].previewUrl).toBe('https://apple.com/preview.m4a');
      expect(rawStored.tracks[0].title).toBe('Track Alpha');

      // Verify original track object was not mutated
      expect(trackWithStream.streamUri).toBe('https://aac.saavncdn.com/ingress_test.mp4');
    });

    it('removes legacy streamUri from every track on read (egress sanitization)', async () => {
      // Seed a playlist with multiple tracks containing legacy streamUri
      await client.put('playlists', {
        id: 'pl-legacy-test',
        title: 'Legacy Playlist',
        description: 'Contains expired streams',
        isPinned: false,
        createdAt: Date.now(),
        updatedAt: Date.now(),
        tracks: [
          { ...trackA, streamUri: 'https://aac.saavncdn.com/old_a.mp4' },
          { ...trackB, streamUri: 'https://audius.co/stream/old_b.mp4', previewUrl: 'https://preview.com/b.mp3' }
        ]
      });

      // getById
      const fetched = await repo.getById('pl-legacy-test');
      expect(fetched).not.toBeNull();
      expect(fetched!.tracks[0].streamUri).toBeUndefined();
      expect('streamUri' in fetched!.tracks[0]).toBe(false);
      expect(fetched!.tracks[1].streamUri).toBeUndefined();
      expect('streamUri' in fetched!.tracks[1]).toBe(false);
      expect(fetched!.tracks[1].previewUrl).toBe('https://preview.com/b.mp3');

      // getAll
      const all = await repo.getAll();
      const inAll = all.find(p => p.id === 'pl-legacy-test');
      expect(inAll).toBeDefined();
      expect(inAll!.tracks[0].streamUri).toBeUndefined();
      expect(inAll!.tracks[1].streamUri).toBeUndefined();
    });

    it('unrelated playlist updates do not reintroduce legacy URLs', async () => {
      // Seed a playlist with a legacy track containing streamUri
      await client.put('playlists', {
        id: 'pl-update-scrub',
        title: 'Initial Title',
        description: 'Initial Desc',
        isPinned: false,
        createdAt: Date.now(),
        updatedAt: Date.now(),
        tracks: [
          { ...trackA, streamUri: 'https://aac.saavncdn.com/legacy_persist.mp4' }
        ]
      });

      // Perform an unrelated metadata update
      await repo.update('pl-update-scrub', { title: 'Updated Title' });

      // Directly inspect raw stored record on disk
      const rawOnDisk = await client.get<any>('playlists', 'pl-update-scrub');
      expect(rawOnDisk.title).toBe('Updated Title');
      expect(rawOnDisk.tracks[0].streamUri).toBeUndefined();
      expect('streamUri' in rawOnDisk.tracks[0]).toBe(false);
    });

    it('reorderTracks and removeTrack sanitize residual legacy URLs', async () => {
      await client.put('playlists', {
        id: 'pl-reorder-scrub',
        title: 'Reorder Test',
        description: 'Testing',
        isPinned: false,
        createdAt: Date.now(),
        updatedAt: Date.now(),
        tracks: [
          { ...trackA, streamUri: 'https://old.com/a.mp4' },
          { ...trackB, streamUri: 'https://old.com/b.mp4' },
          { ...trackC, streamUri: 'https://old.com/c.mp4' }
        ]
      });

      // Reorder
      await repo.reorderTracks('pl-reorder-scrub', 0, 1);
      const rawAfterReorder = await client.get<any>('playlists', 'pl-reorder-scrub');
      expect(rawAfterReorder.tracks[0].streamUri).toBeUndefined();
      expect(rawAfterReorder.tracks[1].streamUri).toBeUndefined();

      // Remove
      await repo.removeTrack('pl-reorder-scrub', 0);
      const rawAfterRemove = await client.get<any>('playlists', 'pl-reorder-scrub');
      expect(rawAfterRemove.tracks[0].streamUri).toBeUndefined();
    });
  });
});
