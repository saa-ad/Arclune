/**
 * Unified Media Provider Data Contract for Arclune.
 */

export type ProviderCapability = 'SEARCH' | 'METADATA' | 'STREAM' | 'LYRICS';

export interface ProviderTrack {
  /** Provider identifier, e.g. "jiosaavn" */
  providerId: string;
  /** Unique upstream track ID */
  providerTrackId: string;
  /** Song title */
  title: string;
  /** Artist / performers */
  artist: string;
  /** Album name */
  album: string;
  /** Track duration in milliseconds */
  durationMs: number;
  /** High-resolution artwork URL */
  artworkUrl: string;
  /** Direct, resolvable audio URL (HTTP 200 / 206 Partial Content compatible), or null if unstreamable */
  streamUri: string | null;
  /** List of supported capabilities for this track */
  capabilities: ProviderCapability[];
}

export interface ProviderInfo {
  providerId: string;
  name: string;
  capabilities: ProviderCapability[];
}
