import { describe, it, expect, beforeEach } from 'vitest';
import { FavoritesRepository } from '../services/storage/FavoritesRepository';
import { IndexedDbClient } from '../services/storage/IndexedDbClient';
import { Track } from '../types';

describe('FavoritesRepository', () => {
  let client: IndexedDbClient;
  let repo: FavoritesRepository;

  const mockTrack1: Track = {
    id: 'jiosaavn:pid_123',
    provider: 'jiosaavn',
    providerTrackId: 'pid_123',
    title: 'Crimson Sky',
    artist: 'Aero Synth',
    album: 'Horizons',
    durationMs: 240000,
    playbackType: 'full',
    streamUri: 'https://example.com/stream.mp4',
    artworkUrl: 'https://example.com/art.jpg'
  };

  const mockTrack2: Track = {
    id: 'audius:aud_456',
    provider: 'audius',
    providerTrackId: 'aud_456',
    title: 'Decentralized Groove',
    artist: 'Node Runner',
    album: 'Chain Sounds',
    durationMs: 195000,
    playbackType: 'full'
  };

  const mockTrack3: Track = {
    id: 'itunes:it_789',
    provider: 'itunes',
    providerTrackId: 'it_789',
    title: 'Apple Preview Song',
    artist: 'Cupertino Artist',
    album: 'M4A Collection',
    durationMs: 30000,
    playbackType: 'preview',
    previewUrl: 'https://example.com/preview.m4a'
  };

  beforeEach(() => {
    // Uses IndexedDbClient which falls back to memory mode in test node environment
    client = new IndexedDbClient();
    repo = new FavoritesRepository(client);
  });

  it('starts with empty favorites', async () => {
    const all = await repo.getAll();
    expect(all).toEqual([]);
  });

  it('adds and verifies track is liked', async () => {
    await repo.add(mockTrack1);
    expect(await repo.isLiked(mockTrack1.id)).toBe(true);

    const all = await repo.getAll();
    expect(all.length).toBe(1);
    expect(all[0].id).toBe('jiosaavn:pid_123');
    expect(all[0].title).toBe('Crimson Sky');
    expect(all[0].isLiked).toBe(true);
  });

  it('handles duplicate additions safely without duplicating records', async () => {
    await repo.add(mockTrack1);
    await repo.add(mockTrack1);
    const all = await repo.getAll();
    expect(all.length).toBe(1);
  });

  it('supports cross-provider track identities (JioSaavn, Audius, iTunes)', async () => {
    await repo.add(mockTrack1);
    await repo.add(mockTrack2);
    await repo.add(mockTrack3);

    expect(await repo.isLiked('jiosaavn:pid_123')).toBe(true);
    expect(await repo.isLiked('audius:aud_456')).toBe(true);
    expect(await repo.isLiked('itunes:it_789')).toBe(true);
    expect(await repo.isLiked('non_existent')).toBe(false);

    const all = await repo.getAll();
    expect(all.length).toBe(3);
  });

  it('removes a track from favorites', async () => {
    await repo.add(mockTrack1);
    await repo.add(mockTrack2);
    expect(await repo.isLiked(mockTrack1.id)).toBe(true);

    await repo.remove(mockTrack1.id);
    expect(await repo.isLiked(mockTrack1.id)).toBe(false);
    expect(await repo.isLiked(mockTrack2.id)).toBe(true);
  });

  it('toggles favorite status cleanly', async () => {
    const firstToggle = await repo.toggle(mockTrack1);
    expect(firstToggle).toBe(true);
    expect(await repo.isLiked(mockTrack1.id)).toBe(true);

    const secondToggle = await repo.toggle(mockTrack1);
    expect(secondToggle).toBe(false);
    expect(await repo.isLiked(mockTrack1.id)).toBe(false);
  });

  it('preserves essential metadata when saving favorites', async () => {
    await repo.add(mockTrack1);
    const all = await repo.getAll();
    const saved = all[0];
    expect(saved.artworkUrl).toBe('https://example.com/art.jpg');
    expect(saved.durationMs).toBe(240000);
    expect(saved.album).toBe('Horizons');
    expect(saved.artist).toBe('Aero Synth');
    expect(saved.provider).toBe('jiosaavn');
  });

  describe('Storage Ingress & Egress Sanitization (Slice 1.3A)', () => {
    it('omits streamUri on write to persistent storage', async () => {
      expect(mockTrack1.streamUri).toBe('https://example.com/stream.mp4');
      await repo.add(mockTrack1);

      // Inspect underlying raw record in IndexedDB client
      const raw = await client.get<any>('favorites', mockTrack1.id);
      expect(raw).not.toBeNull();
      expect(raw.streamUri).toBeUndefined();
      expect('streamUri' in raw).toBe(false);
      expect(raw.id).toBe(mockTrack1.id);
      expect(raw.title).toBe(mockTrack1.title);
      expect(raw.isLiked).toBe(true);
      expect(typeof raw.addedAt).toBe('number');
    });

    it('removes legacy streamUri from records on read (egress sanitization)', async () => {
      // Directly seed a legacy record containing an expired CDN streamUri
      const legacyRecord = {
        id: 'jiosaavn:legacy_999',
        title: 'Legacy Song',
        artist: 'Old Artist',
        album: 'Old Album',
        durationMs: 200000,
        provider: 'jiosaavn',
        providerTrackId: 'legacy_999',
        streamUri: 'https://aac.saavncdn.com/legacy_expired_url.mp4',
        previewUrl: 'https://apple.com/preview.m4a',
        addedAt: Date.now() - 100000,
        isLiked: true
      };
      await client.put('favorites', legacyRecord);

      const all = await repo.getAll();
      const fetched = all.find(t => t.id === 'jiosaavn:legacy_999');
      expect(fetched).toBeDefined();
      expect(fetched!.streamUri).toBeUndefined();
      expect('streamUri' in fetched!).toBe(false);
      // Essential metadata and previewUrl remain intact
      expect(fetched!.title).toBe('Legacy Song');
      expect(fetched!.previewUrl).toBe('https://apple.com/preview.m4a');
      expect(fetched!.isLiked).toBe(true);
    });

    it('does not mutate the input track passed to add()', async () => {
      const originalTrack: Track = {
        id: 'jiosaavn:no_mutate',
        title: 'Unmutated Track',
        artist: 'Artist',
        album: 'Album',
        durationMs: 120000,
        streamUri: 'https://saavn.com/active.mp4'
      };

      await repo.add(originalTrack);
      expect(originalTrack.streamUri).toBe('https://saavn.com/active.mp4');
    });
  });
});
