import { Track } from '../../types';

// ========================================================================
// 1. Backend REST Adapter Schema Contracts
// ========================================================================

export interface BackendHealthResponse {
  status: string;
  service: string;
  uptime: number;
  timestamp: string;
}

export interface BackendProviderInfo {
  providerId: string;
  name: string;
  capabilities: string[];
}

export interface BackendProviderTrack {
  providerId: string;
  providerTrackId: string;
  title: string;
  artist: string;
  album: string;
  durationMs: number;
  artworkUrl: string;
  streamUri: string | null;
  capabilities: string[];
}

// ========================================================================
// 2. Audius Discovery Node API Schema Contracts
// ========================================================================

export interface AudiusUserDto {
  name: string;
  handle: string;
}

export interface AudiusArtworkDto {
  '150x150'?: string;
  '480x480'?: string;
  '1000x1000'?: string;
}

export interface AudiusStreamDto {
  url?: string;
}

export interface AudiusTrackDto {
  id: string;
  track_id: number;
  title: string;
  duration: number; // in seconds
  genre?: string;
  user?: AudiusUserDto;
  artwork?: AudiusArtworkDto;
  stream?: AudiusStreamDto;
  is_streamable?: boolean;
  is_downloadable?: boolean;
}

export interface AudiusSearchResponse {
  data?: AudiusTrackDto[];
}

// ========================================================================
// 3. Apple iTunes Search API Schema Contracts
// ========================================================================

export interface ItunesTrackDto {
  trackId: number;
  trackName: string;
  artistName: string;
  collectionName?: string;
  artworkUrl30?: string;
  artworkUrl60?: string;
  artworkUrl100?: string;
  previewUrl?: string;
  trackTimeMillis?: number;
  primaryGenreName?: string;
  isStreamable?: boolean;
}

export interface ItunesSearchResponse {
  resultCount: number;
  results: ItunesTrackDto[];
}

// ========================================================================
// 4. Jamendo API Schema Contracts
// ========================================================================

export interface JamendoTrackDto {
  id: string;
  name: string;
  duration: number; // in seconds
  artist_id?: string;
  artist_name: string;
  album_id?: string;
  album_name?: string;
  album_image?: string;
  image?: string;
  audio?: string;
  audiodownload?: string;
  audiodownload_allowed?: boolean;
}

export interface JamendoResponse {
  headers: {
    status: string;
    code: number;
    error_message?: string;
    results_count: number;
  };
  results: JamendoTrackDto[];
}

// ========================================================================
// 5. Internet Archive API Schema Contracts
// ========================================================================

export interface ArchiveOrgDocDto {
  identifier: string;
  title?: string;
  creator?: string | string[];
  album?: string;
  duration?: string | number;
  year?: string | number;
  publicdate?: string;
  mediatype?: string;
}

export interface ArchiveOrgSearchResponse {
  response?: {
    numFound: number;
    start: number;
    docs: ArchiveOrgDocDto[];
  };
}

export interface ArchiveOrgFileDto {
  name: string;
  source?: string;
  format?: string;
  title?: string;
  creator?: string;
  album?: string;
  length?: string | number;
  size?: string | number;
}

export interface ArchiveOrgMetadataResponse {
  created?: number;
  server?: string;
  dir?: string;
  metadata?: {
    identifier?: string;
    title?: string;
    creator?: string | string[];
    album?: string;
    year?: string;
    description?: string;
  };
  files?: ArchiveOrgFileDto[];
}

// ========================================================================
// 6. Provider Orchestration & Composite Results
// ========================================================================

export interface ProviderStatus {
  providerId: string;
  providerName: string;
  success: boolean;
  count: number;
  error?: string;
  durationMs: number;
}

export interface CompositeSearchResults {
  tracks: Track[];
  providerStatuses: Record<string, ProviderStatus>;
  totalCount: number;
  isPartial: boolean;
}
