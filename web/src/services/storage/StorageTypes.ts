import { Track, Playlist, RepeatMode } from '../../types';

export type StorageMode = 'indexeddb' | 'memory';

export interface StorageStatus {
  mode: StorageMode;
  isAvailable: boolean;
  warning?: string;
}

/**
 * Persistent track representation that omits ephemeral transport URIs (streamUri).
 */
export type PersistentTrack = Omit<Track, 'streamUri'>;

export interface StoredTrack extends PersistentTrack {
  addedAt: number;
}

export interface HistoryTrack extends PersistentTrack {
  playedAt: number;
}

export interface StoredPlaylist {
  id: string;
  title: string;
  description: string;
  subtitle?: string;
  coverUrl?: string;
  isPinned?: boolean;
  isCurated?: boolean;
  createdAt: number;
  updatedAt: number;
  tracks: PersistentTrack[];
}

export interface StoredSettings {
  volume: number;
  isMuted: boolean;
  repeatMode: RepeatMode;
  shuffle: boolean;
  hasDismissedWelcome?: boolean;
  sidebarCompact?: boolean;
}

export interface StoredQueueSession {
  currentTrackId: string | null;
  queueTrackIds: string[];
  updatedAt: number;
}

export interface IFavoritesRepository {
  getAll(): Promise<Track[]>;
  isLiked(trackId: string): Promise<boolean>;
  add(track: Track): Promise<void>;
  remove(trackId: string): Promise<void>;
  toggle(track: Track): Promise<boolean>;
}

export interface IPlaylistsRepository {
  getAll(): Promise<Playlist[]>;
  getById(id: string): Promise<Playlist | null>;
  create(title: string, description?: string): Promise<Playlist>;
  update(id: string, updates: Partial<Pick<StoredPlaylist, 'title' | 'description' | 'coverUrl'>>): Promise<Playlist>;
  delete(id: string): Promise<boolean>;
  addTrack(playlistId: string, track: Track): Promise<Playlist>;
  removeTrack(playlistId: string, trackIndex: number): Promise<Playlist>;
  reorderTracks(playlistId: string, fromIndex: number, toIndex: number): Promise<Playlist>;
}

export interface ISettingsRepository {
  getSettings(): Promise<StoredSettings>;
  saveSetting<K extends keyof StoredSettings>(key: K, value: StoredSettings[K]): Promise<void>;
}

export interface IHistoryRepository {
  getAll(): Promise<HistoryTrack[]>;
  record(track: Track): Promise<void>;
  clear(): Promise<void>;
  subscribe(listener: (tracks: HistoryTrack[]) => void): () => void;
}
