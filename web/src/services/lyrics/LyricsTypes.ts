import { SyncedLyricLine } from '../../types';

export type LyricsStatus =
  | 'idle'
  | 'loading'
  | 'synced'
  | 'word_synced'
  | 'plain'
  | 'instrumental'
  | 'not_found'
  | 'rate_limited'
  | 'error';

export interface LyricsData {
  status: LyricsStatus;
  trackId: string;
  provider: string;
  syncedLines?: SyncedLyricLine[];
  plainLyrics?: string;
  isInstrumental?: boolean;
  errorMessage?: string;
  fetchedAt?: number;
  retryAttempt?: number;
  maxRetries?: number;
}

export interface GetLyricsOptions {
  forceRefresh?: boolean;
  signal?: AbortSignal;
  onRetry?: (attempt: number, maxAttempts: number) => void;
}

export interface LrcLibRawResponse {
  id?: number;
  name?: string;
  trackName?: string;
  artistName?: string;
  albumName?: string;
  duration?: number;
  instrumental?: boolean;
  plainLyrics?: string;
  syncedLyrics?: string;
  hasWordSync?: boolean;
  lyricsfile?: string;
}

export interface LyricsMetadataQuery {
  title: string;
  artist: string;
  album?: string;
  durationMs?: number;
}
