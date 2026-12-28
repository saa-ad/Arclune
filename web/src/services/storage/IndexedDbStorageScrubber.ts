import { IndexedDbClient, indexedDbClient } from './IndexedDbClient';
import { sanitizeTrackForStorage, sanitizeTracksForStorage } from './TrackStorageSanitizer';
import { StoredTrack, StoredPlaylist, HistoryTrack } from './StorageTypes';

export const SCRUBBER_FLAG_KEY = 'arclune_storage_scrubbed_v1';
export const SCRUBBER_LOCK_NAME = 'arclune_storage_scrubber_lock';

export interface ScrubbingStats {
  favoritesScrubbed: number;
  playlistsScrubbed: number;
  historyScrubbed: number;
  durationMs: number;
}

/**
 * IndexedDbStorageScrubber
 *
 * Background scrubber that physically removes legacy `streamUri` fields from existing
 * records encountered during its scan of `favorites`, `playlists`, and `history`.
 *
 * Precise Guarantees & Operational Boundaries:
 * - Operates under existing DB_VERSION = 2 without triggering disruptive schema upgrades.
 * - Idempotent: Can be safely repeated across multiple sessions or after interruptions.
 * - Non-destructive: Preserves all metadata, IDs, timestamps, playlist ordering, and user state.
 * - Injected Client Scoping: Operates on the provided repository IndexedDbClient instance.
 * - Authoritative Completion Marker: The persistent `settings` record `SCRUBBER_FLAG_KEY`
 *   is authoritative. localStorage mirrors this as a convenience; memory mode never reports
 *   persistent scrubbing as complete.
 * - Scrubber Coordination: Web Locks API coordinates modern scrubber instances so only one
 *   tab executes the pass at a time.
 *
 * Concurrency & Compatibility Limitations:
 * - Web Locks coordinate scrubber instances only, not ordinary repository writes or older application tabs.
 * - Cursor transactions update records encountered during the pass, but do not prevent an older application
 *   tab (running pre-Slice-1.3 code) from subsequently writing a legacy `streamUri` to an already-visited record.
 * - While current Slice 1.3A repository ingress/egress sanitizers prevent modern tabs from writing or exposing
 *   `streamUri`, cross-tab writes from obsolete open tabs remain a compatibility limitation.
 * - Stores are not permanently guaranteed to remain clean against legacy clients, and records are not
 *   separately verified after the transaction commits.
 */
export class IndexedDbStorageScrubber {
  private client: IndexedDbClient;
  private isRunning: boolean = false;

  constructor(client: IndexedDbClient = indexedDbClient) {
    this.client = client;
  }

  /**
   * Checks whether the legacy stream scrubber has already completed successfully.
   *
   * Authority Rules:
   * - When persistent IndexedDB is available, the `settings` store's `SCRUBBER_FLAG_KEY` record is authoritative.
   * - Never returns `true` solely because localStorage contains the completion flag.
   * - If the IndexedDB marker is missing, returns `false` (triggering a scrub), even if localStorage says `true`.
   * - localStorage may mirror the authoritative IndexedDB marker as a convenience only.
   * - Memory mode never reports persistent scrubbing as complete.
   * - Inability to read settings or unavailable IndexedDB returns `false`.
   */
  public async isScrubbed(): Promise<boolean> {
    const status = this.client.getStatus();
    if (status.mode === 'memory' || !status.isAvailable) {
      // Memory mode or unavailable storage never represents completed persistent IndexedDB scrubbing
      return false;
    }

    try {
      const setting = await this.client.get<{ key: string; value: boolean }>('settings', SCRUBBER_FLAG_KEY);
      const storage = typeof window !== 'undefined' ? window.localStorage : (typeof localStorage !== 'undefined' ? localStorage : null);

      if (setting?.value === true) {
        // localStorage may mirror the authoritative IndexedDB marker as a convenience only
        if (storage) {
          try {
            storage.setItem(SCRUBBER_FLAG_KEY, 'true');
          } catch (_e) {}
        }
        return true;
      } else {
        // If the authoritative IndexedDB marker is missing, clear stale localStorage mirror if present
        if (storage) {
          try {
            storage.removeItem(SCRUBBER_FLAG_KEY);
          } catch (_e) {}
        }
        return false;
      }
    } catch (_err) {
      // Inability to read settings indicates incomplete/unverified scrub or unavailable IndexedDB
      return false;
    }
  }

  /**
   * Non-blocking entry point to initiate background scrubbing.
   */
  public async startScrubbing(): Promise<void> {
    if (this.isRunning) return;

    try {
      const alreadyScrubbed = await this.isScrubbed();
      if (alreadyScrubbed) return;

      if (
        typeof navigator !== 'undefined' &&
        'locks' in navigator &&
        typeof (navigator as any).locks?.request === 'function'
      ) {
        await (navigator as any).locks.request(
          SCRUBBER_LOCK_NAME,
          { ifAvailable: true },
          async (lock: any) => {
            if (!lock) {
              // Another tab is currently scrubbing; avoid concurrent conflict
              return;
            }
            await this.performScrub();
          }
        );
      } else {
        await this.performScrub();
      }
    } catch (err: any) {
      console.warn('[IndexedDbStorageScrubber] Background scrub failed (will retry on next launch):', err.message);
    }
  }

  /**
   * Executes the full data scrub across all three stores.
   * Can also be called directly by integration tests to obtain exact stats.
   */
  public async performScrub(): Promise<ScrubbingStats> {
    this.isRunning = true;
    const startTime = performance.now();

    try {
      let db: IDBDatabase | null = null;
      try {
        db = await this.client.getDb();
      } catch (_e) {
        // Fallback to memory stores when IndexedDB is not available
      }
      const status = this.client.getStatus();

      let favoritesScrubbed = 0;
      let playlistsScrubbed = 0;
      let historyScrubbed = 0;

      if (status.mode === 'memory' || !status.isAvailable || !db) {
        // In-memory fallback mode or unavailable IndexedDB: clean memory stores without setting persistent completion flag
        favoritesScrubbed = this.scrubMemoryFavorites();
        playlistsScrubbed = this.scrubMemoryPlaylists();
        historyScrubbed = this.scrubMemoryHistory();
        const durationMs = Math.round(performance.now() - startTime);
        return {
          favoritesScrubbed,
          playlistsScrubbed,
          historyScrubbed,
          durationMs
        };
      }

      // True IndexedDB mode using atomic cursor readwrite transactions
      favoritesScrubbed = await this.scrubIndexedDbStore<StoredTrack>(
        db,
        'favorites',
        (track) => {
          if ('streamUri' in track) {
            return { changed: true, cleanValue: sanitizeTrackForStorage(track as any) as StoredTrack };
          }
          return { changed: false, cleanValue: track };
        }
      );

      playlistsScrubbed = await this.scrubIndexedDbStore<StoredPlaylist>(
        db,
        'playlists',
        (playlist) => {
          if (Array.isArray(playlist.tracks) && playlist.tracks.some((t: any) => 'streamUri' in t)) {
            return {
              changed: true,
              cleanValue: {
                ...playlist,
                tracks: sanitizeTracksForStorage(playlist.tracks)
              }
            };
          }
          return { changed: false, cleanValue: playlist };
        }
      );

      historyScrubbed = await this.scrubIndexedDbStore<HistoryTrack>(
        db,
        'history',
        (entry) => {
          if ('streamUri' in entry) {
            return { changed: true, cleanValue: sanitizeTrackForStorage(entry as any) as HistoryTrack };
          }
          return { changed: false, cleanValue: entry };
        }
      );

      // Mark completed ONLY after ALL three persistent stores succeeded in real IndexedDB
      await this.client.put('settings', {
        key: SCRUBBER_FLAG_KEY,
        value: true,
        scrubbedAt: Date.now()
      });

      const storage = typeof window !== 'undefined' ? window.localStorage : (typeof localStorage !== 'undefined' ? localStorage : null);
      if (storage) {
        try {
          storage.setItem(SCRUBBER_FLAG_KEY, 'true');
        } catch (_e) {}
      }

      const durationMs = Math.round(performance.now() - startTime);
      return {
        favoritesScrubbed,
        playlistsScrubbed,
        historyScrubbed,
        durationMs
      };
    } finally {
      this.isRunning = false;
    }
  }

  private scrubIndexedDbStore<T>(
    db: IDBDatabase,
    storeName: string,
    scrubberFn: (record: T) => { changed: boolean; cleanValue: T }
  ): Promise<number> {
    return new Promise<number>((resolve, reject) => {
      try {
        if (!db.objectStoreNames.contains(storeName)) {
          return resolve(0);
        }

        const tx = db.transaction(storeName, 'readwrite');
        const store = tx.objectStore(storeName);
        const req = store.openCursor();
        let modifiedCount = 0;

        req.onsuccess = () => {
          const cursor = req.result;
          if (cursor) {
            const current = cursor.value as T;
            const { changed, cleanValue } = scrubberFn(current);
            if (changed) {
              cursor.update(cleanValue);
              modifiedCount++;
            }
            cursor.continue();
          }
        };

        req.onerror = () => reject(req.error || new Error(`Cursor error in ${storeName}`));
        tx.oncomplete = () => resolve(modifiedCount);
        tx.onerror = () => reject(tx.error || new Error(`Transaction error in ${storeName}`));
        tx.onabort = () => reject(tx.error || new Error(`Transaction aborted in ${storeName}`));
      } catch (err) {
        reject(err);
      }
    });
  }

  private scrubMemoryFavorites(): number {
    const store = (this.client as any).memoryStores?.get('favorites') as Map<string, StoredTrack> | undefined;
    if (!store) return 0;
    let count = 0;
    for (const [key, value] of store.entries()) {
      if ('streamUri' in value) {
        store.set(key, sanitizeTrackForStorage(value as any) as StoredTrack);
        count++;
      }
    }
    return count;
  }

  private scrubMemoryPlaylists(): number {
    const store = (this.client as any).memoryStores?.get('playlists') as Map<string, StoredPlaylist> | undefined;
    if (!store) return 0;
    let count = 0;
    for (const [key, value] of store.entries()) {
      if (Array.isArray(value.tracks) && value.tracks.some((t: any) => 'streamUri' in t)) {
        store.set(key, {
          ...value,
          tracks: sanitizeTracksForStorage(value.tracks)
        });
        count++;
      }
    }
    return count;
  }

  private scrubMemoryHistory(): number {
    const store = (this.client as any).memoryStores?.get('history') as Map<string, HistoryTrack> | undefined;
    if (!store) return 0;
    let count = 0;
    for (const [key, value] of store.entries()) {
      if ('streamUri' in value) {
        store.set(key, sanitizeTrackForStorage(value as any) as HistoryTrack);
        count++;
      }
    }
    return count;
  }
}

export const indexedDbStorageScrubber = new IndexedDbStorageScrubber();
