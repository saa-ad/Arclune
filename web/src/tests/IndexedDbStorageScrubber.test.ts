import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { IndexedDbClient } from '../services/storage/IndexedDbClient';
import {
  IndexedDbStorageScrubber,
  SCRUBBER_FLAG_KEY,
  SCRUBBER_LOCK_NAME
} from '../services/storage/IndexedDbStorageScrubber';
import { FavoritesRepository } from '../services/storage/FavoritesRepository';
import { PlaylistsRepository } from '../services/storage/PlaylistsRepository';
import { HistoryRepository } from '../services/storage/HistoryRepository';
import { StoredTrack, StoredPlaylist, HistoryTrack } from '../services/storage/StorageTypes';

describe('IndexedDbStorageScrubber Suite', () => {
  let client: IndexedDbClient;
  let scrubber: IndexedDbStorageScrubber;
  let mockLocalStorage: Record<string, string>;

  beforeEach(() => {
    mockLocalStorage = {};
    vi.stubGlobal('localStorage', {
      getItem: vi.fn((key: string) => mockLocalStorage[key] || null),
      setItem: vi.fn((key: string, value: string) => {
        mockLocalStorage[key] = value;
      }),
      removeItem: vi.fn((key: string) => {
        delete mockLocalStorage[key];
      }),
      clear: vi.fn(() => {
        mockLocalStorage = {};
      })
    });

    client = new IndexedDbClient();
    scrubber = new IndexedDbStorageScrubber(client);
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('1. memory-mode scrub does not mark persistent IndexedDB complete', async () => {
    const legacyFav: any = {
      id: 'jiosaavn:fav-mem',
      title: 'Memory Fav',
      artist: 'Artist',
      addedAt: 1700000000,
      streamUri: 'https://aac.saavncdn.com/legacy-fav-expired.mp4'
    };

    await client.put('favorites', legacyFav);

    // Client is in memory mode
    expect(client.getStatus().mode).toBe('memory');

    const stats = await scrubber.performScrub();
    expect(stats.favoritesScrubbed).toBe(1);

    // Memory store was scrubbed
    const scrubbed = await client.get<StoredTrack>('favorites', 'jiosaavn:fav-mem');
    expect((scrubbed as any).streamUri).toBeUndefined();

    // CRITICAL: Completion flag must NOT be set in localStorage or settings for memory mode!
    expect(mockLocalStorage[SCRUBBER_FLAG_KEY]).toBeUndefined();
    expect(await scrubber.isScrubbed()).toBe(false);
  });

  it('2. a later IndexedDB-backed session still performs the scrub', async () => {
    // 1. Run memory mode first
    await scrubber.performScrub();
    expect(await scrubber.isScrubbed()).toBe(false);

    // 2. Later session opens with persistent IndexedDB support
    const persistentClient = new IndexedDbClient();
    vi.spyOn(persistentClient, 'getStatus').mockReturnValue({
      isAvailable: true,
      mode: 'indexeddb'
    });

    const mockTx: any = {
      objectStore: vi.fn().mockImplementation(() => {
        const req: any = {
          result: null,
          set onsuccess(fn: Function) {
            setTimeout(() => {
              fn({ target: { result: null } });
              setTimeout(() => {
                mockTx.oncomplete?.();
              }, 0);
            }, 0);
          },
          set onerror(_fn: Function) {}
        };
        return {
          openCursor: vi.fn().mockReturnValue(req)
        };
      })
    };

    const mockDb: any = {
      objectStoreNames: {
        contains: vi.fn().mockReturnValue(true)
      },
      transaction: vi.fn().mockReturnValue(mockTx)
    };
    vi.spyOn(persistentClient, 'getDb').mockResolvedValue(mockDb);
    const putSpy = vi.spyOn(persistentClient, 'put').mockResolvedValue(undefined as any);

    const persistentScrubber = new IndexedDbStorageScrubber(persistentClient);

    // Persistent scrubber sees it was NOT scrubbed yet
    expect(await persistentScrubber.isScrubbed()).toBe(false);

    // Performs persistent scrub and writes completion marker
    await persistentScrubber.performScrub();

    expect(putSpy).toHaveBeenCalledWith('settings', expect.objectContaining({
      key: SCRUBBER_FLAG_KEY,
      value: true
    }));
    expect(mockLocalStorage[SCRUBBER_FLAG_KEY]).toBe('true');
  });

  it('3. an injected dbClient is the one being scrubbed', async () => {
    const defaultClient = new IndexedDbClient();
    const customClient = new IndexedDbClient();

    const customScrubber = new IndexedDbStorageScrubber(customClient);

    const legacyInCustom: any = {
      id: 'jiosaavn:custom-1',
      title: 'Custom Track',
      artist: 'Artist',
      addedAt: 1000,
      streamUri: 'https://aac.saavncdn.com/custom.mp4'
    };
    await customClient.put('favorites', legacyInCustom);

    const stats = await customScrubber.performScrub();
    expect(stats.favoritesScrubbed).toBe(1);

    // customClient record is scrubbed
    const scrubbed = await customClient.get<StoredTrack>('favorites', 'jiosaavn:custom-1');
    expect((scrubbed as any).streamUri).toBeUndefined();

    // defaultClient was completely untouched
    const defaultRecord = await defaultClient.get('favorites', 'jiosaavn:custom-1');
    expect(defaultRecord).toBeNull();
  });

  it('4. a failure partway through stores leaves completion marker unset and allows retry', async () => {
    const failingClient = new IndexedDbClient();
    const failingScrubber = new IndexedDbStorageScrubber(failingClient);

    // Simulate error during playlist scrub
    vi.spyOn(failingScrubber as any, 'scrubMemoryPlaylists').mockImplementation(() => {
      throw new Error('Disk write error in playlists store');
    });

    await expect(failingScrubber.performScrub()).rejects.toThrow('Disk write error in playlists store');

    // Completion flag must NOT be set
    expect(mockLocalStorage[SCRUBBER_FLAG_KEY]).toBeUndefined();
    expect(await failingScrubber.isScrubbed()).toBe(false);

    // Restore and retry successfully
    vi.restoreAllMocks();
    const retryStats = await failingScrubber.performScrub();
    expect(retryStats).toBeDefined();
  });

  it('5. repeated execution remains idempotent and safe', async () => {
    const legacyFav: any = {
      id: 'jiosaavn:repeat-1',
      title: 'Repeat Test',
      artist: 'Artist',
      addedAt: 12345,
      streamUri: 'https://aac.saavncdn.com/exp.mp4'
    };

    await client.put('favorites', legacyFav);

    // Pass 1
    const pass1 = await scrubber.performScrub();
    expect(pass1.favoritesScrubbed).toBe(1);

    // Pass 2
    const pass2 = await scrubber.performScrub();
    expect(pass2.favoritesScrubbed).toBe(0);

    const result = await client.get<StoredTrack>('favorites', 'jiosaavn:repeat-1');
    expect((result as any).streamUri).toBeUndefined();
    expect(result?.title).toBe('Repeat Test');
  });

  it('6. concurrent scrubber attempts with Web Locks do not collide', async () => {
    vi.stubGlobal('navigator', {
      locks: {
        request: vi.fn().mockImplementation((name: string, options: any, cb: Function) => {
          expect(name).toBe(SCRUBBER_LOCK_NAME);
          expect(options.ifAvailable).toBe(true);
          // Simulate lock unavailable (another tab owns it)
          return cb(null);
        })
      }
    });

    const scrubSpy = vi.spyOn(scrubber, 'performScrub');
    await scrubber.startScrubbing();

    // Must not have executed performScrub because lock was busy
    expect(scrubSpy).not.toHaveBeenCalled();
  });

  it('7. a concurrent current-version repository write cannot reintroduce streamUri', async () => {
    const favRepo = new FavoritesRepository(client);
    const plRepo = new PlaylistsRepository(client);
    const histRepo = new HistoryRepository(client);

    const trackWithStream: any = {
      id: 'jiosaavn:incoming-write',
      title: 'Incoming Song',
      artist: 'Artist',
      album: 'Album',
      durationMs: 180000,
      streamUri: 'https://aac.saavncdn.com/leak-attempt.mp4'
    };

    // Current version ingress sanitization strips streamUri on every repository write
    await favRepo.add(trackWithStream);
    const favStored = await client.get<StoredTrack>('favorites', 'jiosaavn:incoming-write');
    expect(favStored).toBeDefined();
    expect('streamUri' in (favStored as any)).toBe(false);

    const pl = await plRepo.create('Test PL');
    await plRepo.addTrack(pl.id, trackWithStream);
    const plStored = await client.get<StoredPlaylist>('playlists', pl.id);
    expect('streamUri' in (plStored?.tracks[0] as any)).toBe(false);

    await histRepo.record(trackWithStream);
    const histStored = await client.get<HistoryTrack>('history', 'jiosaavn:incoming-write');
    expect('streamUri' in (histStored as any)).toBe(false);
  });

  it('8. legacy records retain all fields other than streamUri', async () => {
    const richLegacyTrack: any = {
      id: 'jiosaavn:rich-track-1',
      title: 'Complete Song',
      artist: 'Complete Artist',
      album: 'Complete Album',
      durationMs: 250000,
      addedAt: 1709000000,
      isLiked: true,
      artworkUrl: 'https://cdn.example.com/art.jpg',
      previewUrl: 'https://audio-ssl.itunes.apple.com/preview.m4a',
      playbackType: 'full',
      capabilities: ['STREAM', 'METADATA', 'LYRICS'],
      genre: 'Soundtrack',
      provider: 'jiosaavn',
      providerTrackId: 'rich-track-1',
      streamUri: 'https://aac.saavncdn.com/legacy-token-expired.mp4'
    };

    await client.put('favorites', richLegacyTrack);

    await scrubber.performScrub();

    const clean = await client.get<StoredTrack>('favorites', 'jiosaavn:rich-track-1');
    expect(clean).toBeDefined();
    // streamUri must be completely absent
    expect('streamUri' in (clean as any)).toBe(false);
    expect((clean as any).streamUri).toBeUndefined();

    // All other fields must be preserved exactly
    expect(clean?.id).toBe('jiosaavn:rich-track-1');
    expect(clean?.title).toBe('Complete Song');
    expect(clean?.artist).toBe('Complete Artist');
    expect(clean?.album).toBe('Complete Album');
    expect(clean?.durationMs).toBe(250000);
    expect(clean?.addedAt).toBe(1709000000);
    expect(clean?.isLiked).toBe(true);
    expect(clean?.artworkUrl).toBe('https://cdn.example.com/art.jpg');
    expect(clean?.previewUrl).toBe('https://audio-ssl.itunes.apple.com/preview.m4a');
    expect(clean?.genre).toBe('Soundtrack');
    expect(clean?.provider).toBe('jiosaavn');
    expect(clean?.providerTrackId).toBe('rich-track-1');
  });

  describe('Completion Marker Authority & Scrubber Invariant Suite', () => {
    it('9. localStorage says complete, IndexedDB marker missing -> isScrubbed() returns false and scrubber runs again', async () => {
      mockLocalStorage[SCRUBBER_FLAG_KEY] = 'true';

      const persistentClient = new IndexedDbClient();
      vi.spyOn(persistentClient, 'getStatus').mockReturnValue({
        isAvailable: true,
        mode: 'indexeddb'
      });
      // IndexedDB settings store has no marker
      vi.spyOn(persistentClient, 'get').mockResolvedValue(null);

      const persistentScrubber = new IndexedDbStorageScrubber(persistentClient);
      const performScrubSpy = vi.spyOn(persistentScrubber, 'performScrub').mockResolvedValue({
        favoritesScrubbed: 0,
        playlistsScrubbed: 0,
        historyScrubbed: 0,
        durationMs: 5
      });

      // Must return false because IndexedDB is authoritative
      expect(await persistentScrubber.isScrubbed()).toBe(false);

      // startScrubbing() must NOT early-return and must execute performScrub()
      await persistentScrubber.startScrubbing();
      expect(performScrubSpy).toHaveBeenCalled();
    });

    it('10. IndexedDB marker exists, localStorage missing -> isScrubbed() returns true and mirrors to localStorage', async () => {
      expect(mockLocalStorage[SCRUBBER_FLAG_KEY]).toBeUndefined();

      const persistentClient = new IndexedDbClient();
      vi.spyOn(persistentClient, 'getStatus').mockReturnValue({
        isAvailable: true,
        mode: 'indexeddb'
      });
      // IndexedDB settings store has valid marker
      vi.spyOn(persistentClient, 'get').mockImplementation(async (store, key) => {
        if (store === 'settings' && key === SCRUBBER_FLAG_KEY) {
          return { key: SCRUBBER_FLAG_KEY, value: true, scrubbedAt: 1700000000 };
        }
        return null;
      });

      const persistentScrubber = new IndexedDbStorageScrubber(persistentClient);

      // IndexedDB authoritative marker makes isScrubbed() true
      expect(await persistentScrubber.isScrubbed()).toBe(true);

      // localStorage is now mirrored as a convenience
      expect(mockLocalStorage[SCRUBBER_FLAG_KEY]).toBe('true');
    });

    it('11. memory mode with either marker present never reports persistent scrubbing as complete', async () => {
      const memoryClient = new IndexedDbClient();
      vi.spyOn(memoryClient, 'getStatus').mockReturnValue({
        isAvailable: false,
        mode: 'memory'
      });
      expect(memoryClient.getStatus().mode).toBe('memory');

      const memScrubber = new IndexedDbStorageScrubber(memoryClient);

      // Case A: localStorage has true, memory settings empty
      mockLocalStorage[SCRUBBER_FLAG_KEY] = 'true';
      expect(await memScrubber.isScrubbed()).toBe(false);

      // Case B: localStorage empty, memory settings has true
      delete mockLocalStorage[SCRUBBER_FLAG_KEY];
      await memoryClient.put('settings', { key: SCRUBBER_FLAG_KEY, value: true });
      expect(await memScrubber.isScrubbed()).toBe(false);

      // Case C: both markers present
      mockLocalStorage[SCRUBBER_FLAG_KEY] = 'true';
      expect(await memScrubber.isScrubbed()).toBe(false);
    });

    it('12. IndexedDB settings read failure safely returns false without falsely marking persistent completion', async () => {
      mockLocalStorage[SCRUBBER_FLAG_KEY] = 'true';

      const failingClient = new IndexedDbClient();
      vi.spyOn(failingClient, 'getStatus').mockReturnValue({
        isAvailable: true,
        mode: 'indexeddb'
      });
      // IndexedDB read throws an error
      vi.spyOn(failingClient, 'get').mockRejectedValue(new Error('Transaction inactive or database corrupted'));

      const failingScrubber = new IndexedDbStorageScrubber(failingClient);

      // Read failure must safely return false
      expect(await failingScrubber.isScrubbed()).toBe(false);
    });
  });
});
