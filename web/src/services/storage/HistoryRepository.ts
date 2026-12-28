import { Track } from '../../types';
import { IHistoryRepository, HistoryTrack } from './StorageTypes';
import { IndexedDbClient, indexedDbClient } from './IndexedDbClient';
import { sanitizeTrackForStorage } from './TrackStorageSanitizer';

export const MAX_HISTORY_ITEMS = 50;

export class HistoryRepository implements IHistoryRepository {
  private client: IndexedDbClient;
  private listeners: Set<(tracks: HistoryTrack[]) => void> = new Set();
  private lastTimestamp: number = 0;

  constructor(client: IndexedDbClient = indexedDbClient) {
    this.client = client;
  }

  /**
   * Retrieves all listening history tracks sorted newest first (playedAt descending).
   * Bounded to MAX_HISTORY_ITEMS (50).
   * Sanitizes returned records to ensure legacy streamUri properties never escape.
   */
  async getAll(): Promise<HistoryTrack[]> {
    try {
      const records = await this.client.getAll<HistoryTrack>('history');
      return records
        .sort((a, b) => (b.playedAt || 0) - (a.playedAt || 0))
        .slice(0, MAX_HISTORY_ITEMS)
        .map(r => sanitizeTrackForStorage(r));
    } catch (err: any) {
      console.warn('[HistoryRepository] Failed to retrieve history:', err.message);
      return [];
    }
  }

  /**
   * Records a track into listening history when playback successfully begins.
   * - Sanitizes track before writing to prevent ephemeral streamUri persistence.
   * - Deduplicates: If track was played previously, updates playedAt and moves it to the top.
   * - Bounds history: Prunes oldest entries if total items exceed MAX_HISTORY_ITEMS (50).
   * - Notifies subscribers reactively.
   */
  async record(track: Track): Promise<void> {
    if (!track || !track.id) return;

    try {
      const now = Date.now();
      const playedAt = Math.max(now, this.lastTimestamp + 1);
      this.lastTimestamp = playedAt;

      const sanitized = sanitizeTrackForStorage(track);
      const entry: HistoryTrack = {
        ...sanitized,
        playedAt
      };

      await this.client.put<HistoryTrack>('history', entry);

      // Enforce history bound (prune oldest items if > 50)
      const all = await this.client.getAll<HistoryTrack>('history');
      if (all.length > MAX_HISTORY_ITEMS) {
        all.sort((a, b) => (a.playedAt || 0) - (b.playedAt || 0));
        const excessCount = all.length - MAX_HISTORY_ITEMS;
        const toDelete = all.slice(0, excessCount);
        for (const item of toDelete) {
          await this.client.delete('history', item.id);
        }
      }

      // Notify subscribers with latest sorted history
      const updatedList = await this.getAll();
      this.notifySubscribers(updatedList);
    } catch (err: any) {
      console.warn('[HistoryRepository] Failed to record track:', err.message);
    }
  }

  /**
   * Clears all listening history.
   */
  async clear(): Promise<void> {
    try {
      await this.client.clear('history');
      this.notifySubscribers([]);
    } catch (err: any) {
      console.warn('[HistoryRepository] Failed to clear history:', err.message);
    }
  }

  /**
   * Subscribes to history updates.
   */
  subscribe(listener: (tracks: HistoryTrack[]) => void): () => void {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  }

  private notifySubscribers(tracks: HistoryTrack[]): void {
    for (const listener of this.listeners) {
      try {
        listener(tracks);
      } catch (err) {
        console.warn('[HistoryRepository] Error in history subscriber:', err);
      }
    }
  }
}

export const historyRepository = new HistoryRepository();
