import { API_CONFIG } from './ApiConfig';
import { BackendHealthResponse, BackendProviderInfo, BackendProviderTrack } from './ApiTypes';
import { Track } from '../../types';

export class BackendApiClient {
  private readonly baseUrl: string;
  private readonly timeoutMs: number;

  constructor(baseUrl: string = API_CONFIG.backendBaseUrl, timeoutMs: number = API_CONFIG.defaultTimeoutMs) {
    this.baseUrl = baseUrl.replace(/\/+$/, '');
    this.timeoutMs = timeoutMs;
  }

  /**
   * Check backend health and connectivity.
   */
  async getHealth(signal?: AbortSignal): Promise<BackendHealthResponse | null> {
    const url = `${this.baseUrl}/health`;
    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (!response.ok) {
        throw new Error(`Backend health check failed with HTTP ${response.status}`);
      }
      return await response.json();
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      console.warn(`[BackendApiClient] Health check failed: ${err.message}`);
      return null;
    }
  }

  /**
   * Discover registered backend providers.
   */
  async getProviders(signal?: AbortSignal): Promise<BackendProviderInfo[]> {
    const url = `${this.baseUrl}/providers`;
    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (!response.ok) {
        throw new Error(`Failed to fetch providers: HTTP ${response.status}`);
      }
      return await response.json();
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      console.warn(`[BackendApiClient] getProviders failed: ${err.message}`);
      return [];
    }
  }

  /**
   * Search registered backend provider catalog (e.g. jiosaavn, kugou, netease).
   */
  async search(
    query: string,
    limit: number = 20,
    signal?: AbortSignal,
    provider: string = 'jiosaavn'
  ): Promise<Track[]> {
    const trimmed = query.trim();
    if (!trimmed) return [];

    const targetProvider = provider.trim().toLowerCase() || 'jiosaavn';
    const params = new URLSearchParams({
      q: trimmed,
      provider: targetProvider,
      limit: String(Math.max(1, Math.min(limit, 50)))
    });

    const url = `${this.baseUrl}/search?${params.toString()}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (!response.ok) {
        const errorText = await response.text().catch(() => '');
        throw new Error(`Backend search failed with HTTP ${response.status}: ${errorText || response.statusText}`);
      }

      const rawTracks: BackendProviderTrack[] = await response.json();
      if (!Array.isArray(rawTracks)) {
        throw new Error('Malformed backend search response: expected array');
      }

      return rawTracks.map(track => this.normalizeTrack(track));
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      const providerLabel = targetProvider.toLowerCase() === 'jiosaavn' ? 'JioSaavn' : targetProvider;
      throw new Error(`${providerLabel} search error: ${err.message}`);
    }
  }

  /**
   * Fetch track details and direct stream URI by provider and track ID.
   */
  async getTrack(providerId: string, trackId: string, signal?: AbortSignal): Promise<Track | null> {
    const pId = encodeURIComponent(providerId.trim());
    const tId = encodeURIComponent(trackId.trim());
    const url = `${this.baseUrl}/track/${pId}/${tId}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (response.status === 404) return null;
      if (!response.ok) {
        throw new Error(`Backend getTrack failed with HTTP ${response.status}`);
      }

      const raw: BackendProviderTrack = await response.json();
      return this.normalizeTrack(raw);
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      console.warn(`[BackendApiClient] getTrack error for ${providerId}:${trackId}: ${err.message}`);
      return null;
    }
  }

  /**
   * Normalize BackendProviderTrack into Arclune unified Track model.
   */
  normalizeTrack(dto: BackendProviderTrack): Track {
    const provider = dto.providerId || 'jiosaavn';
    const providerTrackId = dto.providerTrackId || '';
    const streamUri = dto.streamUri || undefined;

    return {
      id: `${provider}:${providerTrackId}`,
      title: dto.title || 'Unknown Title',
      artist: dto.artist || 'Unknown Artist',
      album: dto.album || '',
      durationMs: dto.durationMs || 0,
      artworkUrl: dto.artworkUrl || undefined,
      provider: provider,
      providerTrackId: providerTrackId,
      streamUri: streamUri,
      playbackType: streamUri ? 'full' : 'none',
      capabilities: dto.capabilities || ['SEARCH', 'METADATA']
    };
  }

  /**
   * Helper that adds timeout handling and abort signal support.
   */
  private async fetchWithTimeout(url: string, externalSignal?: AbortSignal): Promise<Response> {
    const controller = new AbortController();
    let timeoutId: any;

    if (externalSignal) {
      if (externalSignal.aborted) {
        throw new DOMException('Request aborted', 'AbortError');
      }
      externalSignal.addEventListener('abort', () => controller.abort());
    }

    timeoutId = setTimeout(() => {
      controller.abort();
    }, this.timeoutMs);

    try {
      const response = await fetch(url, {
        signal: controller.signal,
        headers: {
          'Accept': 'application/json'
        }
      });
      clearTimeout(timeoutId);
      return response;
    } catch (err: any) {
      clearTimeout(timeoutId);
      if (controller.signal.aborted && !externalSignal?.aborted) {
        throw new Error(`Request timed out after ${this.timeoutMs}ms`);
      }
      throw err;
    }
  }
}
