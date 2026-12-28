import { Playlist, Track } from '../../types';
import { IPlaylistsRepository, StoredPlaylist } from './StorageTypes';
import { IndexedDbClient, indexedDbClient } from './IndexedDbClient';
import { sanitizeTrackForStorage, sanitizeTracksForStorage } from './TrackStorageSanitizer';
import {
  DEV_GIFT_PLAYLIST_1_ID,
  DEV_GIFT_PLAYLIST_2_ID,
  DEV_GIFT_PLAYLIST_IDS,
  INITIAL_DEVELOPER_GIFT_PLAYLIST_1,
  INITIAL_DEVELOPER_GIFT_PLAYLIST_2
} from './DeveloperGiftPlaylists';

const STOCK_DEMO_PLAYLIST_IDS = new Set(['pl-1', 'pl-2', 'pl-3', 'pl-liked']);

export class PlaylistsRepository implements IPlaylistsRepository {
  private client: IndexedDbClient;
  private seedingPromise: Promise<void> | null = null;

  constructor(client: IndexedDbClient = indexedDbClient) {
    this.client = client;
  }

  /**
   * Idempotent seeding and migration for developer gift collections.
   * Ensures new users receive both curated playlists automatically, while existing
   * user libraries and playlists are fully preserved without duplicates.
   */
  async ensureCuratedPlaylistsSeeded(): Promise<void> {
    if (this.seedingPromise) return this.seedingPromise;

    this.seedingPromise = (async () => {
      try {
        const [existing1, existing2] = await Promise.all([
          this.client.get<StoredPlaylist>('playlists', DEV_GIFT_PLAYLIST_1_ID),
          this.client.get<StoredPlaylist>('playlists', DEV_GIFT_PLAYLIST_2_ID)
        ]);

        if (!existing1) {
          const initial1: StoredPlaylist = {
            ...INITIAL_DEVELOPER_GIFT_PLAYLIST_1,
            tracks: sanitizeTracksForStorage(INITIAL_DEVELOPER_GIFT_PLAYLIST_1.tracks)
          };
          await this.client.put<StoredPlaylist>('playlists', initial1);
        } else {
          // Phase 10F Safe Reconciliation: Prune excluded tracks from existing Dil Se playlist
          const excludedIds = new Set(['dev:bairagi-ashman', 'jiosaavn:fBTGFtki']);
          const hasExcluded = existing1.tracks?.some(t =>
            excludedIds.has(t.id) ||
            t.title?.toLowerCase().includes('bairagi') ||
            t.title?.toLowerCase().includes('par ab jo aayegi tu')
          );

          if (hasExcluded) {
            const prunedTracks = existing1.tracks.filter(t =>
              !excludedIds.has(t.id) &&
              !t.title?.toLowerCase().includes('bairagi') &&
              !t.title?.toLowerCase().includes('par ab jo aayegi tu')
            );
            const reconciled: StoredPlaylist = {
              ...existing1,
              tracks: sanitizeTracksForStorage(prunedTracks),
              updatedAt: Date.now()
            };
            await this.client.put<StoredPlaylist>('playlists', reconciled);
            console.info('[PlaylistsRepository] Phase 10F: Safely reconciled Dil Se playlist (pruned excluded tracks).');
          }
        }

        if (!existing2) {
          const initial2: StoredPlaylist = {
            ...INITIAL_DEVELOPER_GIFT_PLAYLIST_2,
            tracks: sanitizeTracksForStorage(INITIAL_DEVELOPER_GIFT_PLAYLIST_2.tracks)
          };
          await this.client.put<StoredPlaylist>('playlists', initial2);
        }
      } catch (err: any) {
        console.warn('[PlaylistsRepository] Seeding developer gift playlists failed:', err.message);
      }
    })();

    return this.seedingPromise;
  }

  /**
   * Retrieves all playlists, ordered with pinned/curated playlists first, then by updatedAt descending.
   * Filters out legacy stock demo playlists to maintain a clean user library.
   */
  async getAll(): Promise<Playlist[]> {
    try {
      await this.ensureCuratedPlaylistsSeeded();

      const stored = await this.client.getAll<StoredPlaylist>('playlists');
      return stored
        .filter(p => !STOCK_DEMO_PLAYLIST_IDS.has(p.id))
        .map(p => this.toPlaylistModel(p))
        .sort((a, b) => {
          // Dev gift playlist 1 always first
          if (a.id === DEV_GIFT_PLAYLIST_1_ID) return -1;
          if (b.id === DEV_GIFT_PLAYLIST_1_ID) return 1;
          // Dev gift playlist 2 always second
          if (a.id === DEV_GIFT_PLAYLIST_2_ID) return -1;
          if (b.id === DEV_GIFT_PLAYLIST_2_ID) return 1;
          // Then other pinned playlists
          if (a.isPinned && !b.isPinned) return -1;
          if (!a.isPinned && b.isPinned) return 1;
          return 0;
        });
    } catch (err: any) {
      console.warn('[PlaylistsRepository] Failed to retrieve playlists:', err.message);
      return [];
    }
  }

  /**
   * Retrieves a single playlist by ID.
   */
  async getById(id: string): Promise<Playlist | null> {
    if (!id || STOCK_DEMO_PLAYLIST_IDS.has(id)) return null;
    try {
      let stored = await this.client.get<StoredPlaylist>('playlists', id);
      if (!stored) {
        if (id === DEV_GIFT_PLAYLIST_1_ID) stored = INITIAL_DEVELOPER_GIFT_PLAYLIST_1;
        if (id === DEV_GIFT_PLAYLIST_2_ID) stored = INITIAL_DEVELOPER_GIFT_PLAYLIST_2;
      }
      return stored ? this.toPlaylistModel(stored) : null;
    } catch (_err) {
      return null;
    }
  }

  /**
   * Creates a new user-defined playlist.
   */
  async create(title: string, description: string = 'Personal custom playlist.'): Promise<Playlist> {
    const cleanTitle = title.trim() || 'Untitled Playlist';
    const id = `pl-${Date.now()}-${Math.random().toString(36).substring(2, 7)}`;
    const now = Date.now();

    const record: StoredPlaylist = {
      id,
      title: cleanTitle,
      description: description.trim(),
      isPinned: false,
      createdAt: now,
      updatedAt: now,
      tracks: []
    };

    await this.client.put<StoredPlaylist>('playlists', record);
    return this.toPlaylistModel(record);
  }

  /**
   * Updates playlist metadata (title, description, coverUrl).
   */
  async update(
    id: string,
    updates: Partial<Pick<StoredPlaylist, 'title' | 'description' | 'coverUrl'>>
  ): Promise<Playlist> {
    const existing = await this.client.get<StoredPlaylist>('playlists', id);
    if (!existing) {
      throw new Error(`Playlist with ID "${id}" does not exist.`);
    }

    const updated: StoredPlaylist = {
      ...existing,
      title: updates.title !== undefined ? updates.title.trim() : existing.title,
      description: updates.description !== undefined ? updates.description.trim() : existing.description,
      coverUrl: updates.coverUrl !== undefined ? updates.coverUrl : existing.coverUrl,
      tracks: sanitizeTracksForStorage(existing.tracks || []),
      updatedAt: Date.now()
    };

    await this.client.put<StoredPlaylist>('playlists', updated);
    return this.toPlaylistModel(updated);
  }

  /**
   * Deletes a playlist by ID. System-pinned and developer gift playlists cannot be deleted.
   */
  async delete(id: string): Promise<boolean> {
    if (DEV_GIFT_PLAYLIST_IDS.has(id)) {
      throw new Error('Cannot delete a system-curated or pinned playlist.');
    }

    const existing = await this.client.get<StoredPlaylist>('playlists', id);
    if (!existing) return false;

    if (existing.isPinned || existing.isCurated) {
      throw new Error('Cannot delete a system-curated or pinned playlist.');
    }

    await this.client.delete('playlists', id);
    return true;
  }

  /**
   * Appends a track to the playlist.
   * Sanitizes input track and cleans existing tracks before saving.
   */
  async addTrack(playlistId: string, track: Track): Promise<Playlist> {
    const existing = await this.client.get<StoredPlaylist>('playlists', playlistId);
    if (!existing) {
      throw new Error(`Playlist with ID "${playlistId}" does not exist.`);
    }

    const sanitizedTrack = sanitizeTrackForStorage(track);

    // Duplicate prevention: if track is already in playlist, return existing
    if (existing.tracks.some(t => t.id === sanitizedTrack.id)) {
      return this.toPlaylistModel(existing);
    }

    const newTracks = [...sanitizeTracksForStorage(existing.tracks || []), sanitizedTrack];
    const updated: StoredPlaylist = {
      ...existing,
      tracks: newTracks,
      coverUrl: existing.coverUrl || sanitizedTrack.artworkUrl,
      updatedAt: Date.now()
    };

    await this.client.put<StoredPlaylist>('playlists', updated);
    return this.toPlaylistModel(updated);
  }

  /**
   * Removes a track from the playlist at specified index.
   * Cleans residual streamUri from remaining tracks on write.
   */
  async removeTrack(playlistId: string, trackIndex: number): Promise<Playlist> {
    const existing = await this.client.get<StoredPlaylist>('playlists', playlistId);
    if (!existing) {
      throw new Error(`Playlist with ID "${playlistId}" does not exist.`);
    }

    if (trackIndex < 0 || trackIndex >= existing.tracks.length) {
      return this.toPlaylistModel(existing);
    }

    const newTracks = [...sanitizeTracksForStorage(existing.tracks || [])];
    newTracks.splice(trackIndex, 1);

    const updated: StoredPlaylist = {
      ...existing,
      tracks: newTracks,
      updatedAt: Date.now()
    };

    await this.client.put<StoredPlaylist>('playlists', updated);
    return this.toPlaylistModel(updated);
  }

  /**
   * Reorders a track within a playlist.
   * Cleans residual streamUri from tracks on write.
   */
  async reorderTracks(playlistId: string, fromIndex: number, toIndex: number): Promise<Playlist> {
    const existing = await this.client.get<StoredPlaylist>('playlists', playlistId);
    if (!existing) {
      throw new Error(`Playlist with ID "${playlistId}" does not exist.`);
    }

    if (
      fromIndex < 0 ||
      fromIndex >= existing.tracks.length ||
      toIndex < 0 ||
      toIndex >= existing.tracks.length ||
      fromIndex === toIndex
    ) {
      return this.toPlaylistModel(existing);
    }

    const newTracks = [...sanitizeTracksForStorage(existing.tracks || [])];
    const [moved] = newTracks.splice(fromIndex, 1);
    newTracks.splice(toIndex, 0, moved);

    const updated: StoredPlaylist = {
      ...existing,
      tracks: newTracks,
      updatedAt: Date.now()
    };

    await this.client.put<StoredPlaylist>('playlists', updated);
    return this.toPlaylistModel(updated);
  }

  private toPlaylistModel(stored: StoredPlaylist): Playlist {
    const rawTracks = stored.tracks || [];
    const tracks = sanitizeTracksForStorage(rawTracks);
    const durationMs = tracks.reduce((sum, t) => sum + (t.durationMs || 0), 0);
    return {
      id: stored.id,
      title: stored.title,
      description: stored.description || '',
      subtitle: stored.subtitle,
      trackCount: tracks.length,
      durationMs,
      coverUrl: stored.coverUrl || tracks[0]?.artworkUrl,
      isPinned: stored.isPinned,
      isCurated: stored.isCurated,
      tracks
    };
  }
}

export const playlistsRepository = new PlaylistsRepository();
