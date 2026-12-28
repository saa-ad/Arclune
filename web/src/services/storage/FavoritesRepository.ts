import { Track } from '../../types';
import { IFavoritesRepository, StoredTrack } from './StorageTypes';
import { IndexedDbClient, indexedDbClient } from './IndexedDbClient';
import { sanitizeTrackForStorage } from './TrackStorageSanitizer';

export class FavoritesRepository implements IFavoritesRepository {
  private client: IndexedDbClient;

  constructor(client: IndexedDbClient = indexedDbClient) {
    this.client = client;
  }

  /**
   * Retrieves all favorite tracks sorted by addedAt descending (most recently liked first).
   * Sanitizes returned records to ensure legacy streamUri properties never escape.
   */
  async getAll(): Promise<Track[]> {
    try {
      const records = await this.client.getAll<StoredTrack>('favorites');
      return records
        .sort((a, b) => (b.addedAt || 0) - (a.addedAt || 0))
        .map(stored => {
          const sanitized = sanitizeTrackForStorage(stored);
          return {
            ...sanitized,
            isLiked: true
          };
        });
    } catch (err: any) {
      console.warn('[FavoritesRepository] Failed to get favorites:', err.message);
      return [];
    }
  }

  /**
   * Checks whether a track is currently favorited.
   */
  async isLiked(trackId: string): Promise<boolean> {
    if (!trackId) return false;
    try {
      const found = await this.client.get<StoredTrack>('favorites', trackId);
      return found !== null;
    } catch (_err) {
      return false;
    }
  }

  /**
   * Adds a track to favorites with timestamp.
   * Sanitizes track before writing to prevent ephemeral streamUri persistence.
   */
  async add(track: Track): Promise<void> {
    if (!track || !track.id) return;

    const sanitized = sanitizeTrackForStorage(track);
    const record: StoredTrack = {
      ...sanitized,
      isLiked: true,
      addedAt: Date.now()
    };

    await this.client.put<StoredTrack>('favorites', record);
  }

  /**
   * Removes a track from favorites.
   */
  async remove(trackId: string): Promise<void> {
    if (!trackId) return;
    await this.client.delete('favorites', trackId);
  }

  /**
   * Toggles favorite status. Returns true if now liked, false if unliked.
   */
  async toggle(track: Track): Promise<boolean> {
    if (!track || !track.id) return false;

    const exists = await this.isLiked(track.id);
    if (exists) {
      await this.remove(track.id);
      return false;
    } else {
      await this.add(track);
      return true;
    }
  }
}

export const favoritesRepository = new FavoritesRepository();
