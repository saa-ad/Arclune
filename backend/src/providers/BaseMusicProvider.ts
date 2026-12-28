import { ProviderCapability, ProviderTrack } from '../types';

/**
 * Standard Adapter Interface for Arclune Music Providers.
 * Any new provider (e.g. YouTube Music, NepoTune, SoundCloud, local HTTP) implements this contract.
 */
export interface BaseMusicProvider {
  readonly providerId: string;
  readonly providerName: string;
  readonly supportedCapabilities: ProviderCapability[];

  /**
   * Search the provider catalog and return normalized tracks with streamUri resolved.
   */
  search(query: string, limit?: number): Promise<ProviderTrack[]>;

  /**
   * Retrieve a single track by upstream providerTrackId with refreshed streamUri.
   */
  getTrack(trackId: string): Promise<ProviderTrack | null>;

  /**
   * Resolves or refreshes the direct playable stream URL for a given trackId.
   */
  resolveStream(trackId: string): Promise<string | null>;

  /**
   * Resolves plain lyrics for a given trackId if supported by this provider.
   */
  getLyrics?(trackId: string): Promise<string | null>;
}
