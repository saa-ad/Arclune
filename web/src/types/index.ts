export type NavView =
  | 'home'
  | 'discover'
  | 'search'
  | 'library'
  | 'liked'
  | 'playlist'
  | 'android'
  | 'credits'
  | 'misc';

export type RightPanelTab = 'queue' | 'lyrics';

export type RepeatMode = 'off' | 'all' | 'one';

export type ProviderId =
  | 'jiosaavn'
  | 'audius'
  | 'itunes'
  | 'jamendo'
  | 'internet_archive'
  | 'musopen'
  | 'kugou'
  | 'netease'
  | 'arclune-catalog';

export type PlaybackType = 'full' | 'preview' | 'none';

export interface Track {
  /** Stable composite identifier: `${provider}:${providerTrackId}` */
  id: string;
  /** Song title */
  title: string;
  /** Artist / performers */
  artist: string;
  /** Album / Collection name */
  album: string;
  /** Track duration in milliseconds */
  durationMs: number;
  /** Artwork URL (high-res if available) */
  artworkUrl?: string;
  /** Whether track is marked as favorite */
  isLiked?: boolean;
  /** Music provider identifier */
  provider?: ProviderId | string;
  /** Unique provider-scoped track ID */
  providerTrackId?: string;
  /** Authorized playback type */
  playbackType?: PlaybackType;
  /** 30-second preview URL (e.g. iTunes preview) */
  previewUrl?: string;
  /** Direct audio stream URI (e.g. JioSaavn / Audius / Jamendo) */
  streamUri?: string;
  /** List of supported capabilities: 'SEARCH', 'METADATA', 'STREAM', 'LYRICS' */
  capabilities?: string[];
  /** Genre or category if available */
  genre?: string;
}

export interface Playlist {
  id: string;
  title: string;
  description: string;
  subtitle?: string;
  trackCount: number;
  durationMs: number;
  coverUrl?: string;
  isPinned?: boolean;
  isCurated?: boolean;
  tracks: Track[];
}

export type { PlaybackStatus, PlaybackState } from '../services/player/PlaybackTypes';

export interface SyncedWord {
  text: string;
  timeMs: number;
  endTimeMs?: number;
}

export interface SyncedLyricLine {
  timeMs: number;
  text: string;
  words?: SyncedWord[];
}

export interface GenreCategory {
  id: string;
  name: string;
  gradient: string;
  iconName: string;
}
