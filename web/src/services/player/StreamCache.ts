import { Track } from '../../types';

export interface CachedStreamEntry {
  track: Track;
  streamUri: string;
  resolvedAt: number;
  generation: number;
}

/**
 * StreamCache — Bounded, Concurrency-Safe In-Memory Stream Cache
 *
 * Responsibilities:
 * - Caches dynamically resolved full-stream URLs with strict TTL expiration.
 * - Bounds in-memory storage to maxEntries (50) with genuine LRU eviction.
 * - Prevents preview URLs from masquerading as full streams.
 * - Protects against race conditions: in-flight preload resolutions started before
 *   an invalidation or track switch cannot repopulate the cache.
 * - Supports granular per-track and bulk invalidation.
 */
export class StreamCache {
  private cache: Map<string, CachedStreamEntry> = new Map();
  private invalidatedGenerations: Map<string, number> = new Map();
  private globalInvalidationGeneration: number = 0;
  private readonly ttlMs: number;
  private readonly maxEntries: number;

  constructor(
    ttlMs: number = 10 * 60 * 1000, // 10 minutes defensive TTL
    maxEntries: number = 50 // 50 items maximum capacity
  ) {
    this.ttlMs = ttlMs;
    this.maxEntries = maxEntries;
  }

  /**
   * Retrieves a non-expired full-stream track from cache.
   * Evicts expired entry on access and refreshes LRU recency on hit.
   */
  public get(trackId: string): Track | null {
    if (!trackId) return null;

    const entry = this.cache.get(trackId);
    if (!entry) return null;

    const now = Date.now();
    if (now - entry.resolvedAt > this.ttlMs) {
      this.cache.delete(trackId);
      return null;
    }

    // Refresh LRU recency: delete and re-insert at end of Map
    this.cache.delete(trackId);
    this.cache.set(trackId, entry);

    // Return a clone preserving track metadata and the fresh streamUri
    return {
      ...entry.track,
      streamUri: entry.streamUri,
      playbackType: 'full'
    };
  }

  /**
   * Caches a successfully resolved full stream URL for a track.
   *
   * Rejection criteria:
   * - Must have track.id and a valid streamUri string.
   * - Never caches preview-only tracks as full stream entries.
   * - Rejects stale asynchronous resolutions if a newer generation or invalidation occurred.
   */
  public set(track: Track, generation: number = 0): boolean {
    if (!track || !track.id || !track.streamUri || typeof track.streamUri !== 'string') {
      return false;
    }

    // Never cache preview URLs as full-stream cache entries
    if (track.playbackType === 'preview') {
      return false;
    }

    // Concurrency check: Reject if request generation was started at or before an invalidation
    const lastInvalidated = this.invalidatedGenerations.get(track.id) || 0;
    if (generation > 0) {
      if (generation <= lastInvalidated || generation <= this.globalInvalidationGeneration) {
        return false;
      }
    } else {
      // For untracked calls (generation = 0), reject if an invalidation has occurred
      if (lastInvalidated > 0 || this.globalInvalidationGeneration > 0) {
        return false;
      }
    }

    // If existing entry exists for this track with higher generation, do not overwrite
    const existing = this.cache.get(track.id);
    if (existing && existing.generation > generation) {
      return false;
    }

    // LRU capacity enforcement: evict oldest entry if at capacity
    if (this.cache.has(track.id)) {
      this.cache.delete(track.id);
    } else if (this.cache.size >= this.maxEntries) {
      const oldestKey = this.cache.keys().next().value;
      if (oldestKey) {
        this.cache.delete(oldestKey);
      }
    }

    this.cache.set(track.id, {
      track: { ...track, playbackType: 'full' },
      streamUri: track.streamUri,
      resolvedAt: Date.now(),
      generation
    });

    return true;
  }

  /**
   * Invalidates a specific track stream (e.g. on playback error or manual eviction).
   * Records the invalidation generation so any in-flight request started at or before
   * this invalidation cannot repopulate the cache.
   */
  public delete(trackId: string, currentGeneration: number = 0): void {
    if (!trackId) return;
    this.cache.delete(trackId);
    const effectiveGen = currentGeneration > 0 ? currentGeneration : (this.invalidatedGenerations.get(trackId) || 0) + 1;
    this.invalidatedGenerations.set(trackId, effectiveGen);
  }

  /**
   * Completely clears all cached stream entries (e.g. on clearQueue or controller destruction).
   * Records the invalidation generation so any in-flight request started at or before
   * this clear cannot repopulate the cache.
   */
  public clear(currentGeneration: number = 0): void {
    this.cache.clear();
    this.globalInvalidationGeneration = currentGeneration > 0 ? currentGeneration : this.globalInvalidationGeneration + 1;
    this.invalidatedGenerations.clear();
  }

  /**
   * Checks whether a valid, non-expired cache entry exists for trackId.
   */
  public has(trackId: string): boolean {
    return this.get(trackId) !== null;
  }

  /**
   * Returns current count of cached non-expired tracks.
   */
  public size(): number {
    this.pruneExpired();
    return this.cache.size;
  }

  /**
   * Prunes all expired entries.
   */
  public pruneExpired(): void {
    const now = Date.now();
    for (const [key, entry] of this.cache.entries()) {
      if (now - entry.resolvedAt > this.ttlMs) {
        this.cache.delete(key);
      }
    }
  }

  /**
   * Access underlying entry metadata (for testing and debugging).
   */
  public getEntry(trackId: string): CachedStreamEntry | null {
    return this.cache.get(trackId) || null;
  }
}

export const streamCache = new StreamCache();
