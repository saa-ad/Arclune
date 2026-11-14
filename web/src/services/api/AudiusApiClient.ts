import { API_CONFIG } from './ApiConfig';
import { AudiusSearchResponse, AudiusTrackDto } from './ApiTypes';
import { Track } from '../../types';

export class AudiusApiClient {
  private readonly baseUrl: string;
  private readonly appName: string;
  private readonly timeoutMs: number;

  constructor(
    baseUrl: string = API_CONFIG.audiusBaseUrl,
    appName: string = API_CONFIG.audiusAppName,
    timeoutMs: number = API_CONFIG.defaultTimeoutMs
  ) {
    this.baseUrl = baseUrl.replace(/\/+$/, '');
    this.appName = appName;
    this.timeoutMs = timeoutMs;
  }

  /**
   * Search Audius decentralized catalog.
   */
  async search(query: string, limit: number = 20, signal?: AbortSignal): Promise<Track[]> {
    const trimmed = query.trim();
    if (!trimmed) return [];

    const params = new URLSearchParams({
      query: trimmed,
      app_name: this.appName
    });

    const url = `${this.baseUrl}/tracks/search?${params.toString()}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (!response.ok) {
        throw new Error(`Audius search failed with HTTP ${response.status}`);
      }

      const json: AudiusSearchResponse = await response.json();
      const rawList = Array.isArray(json?.data) ? json.data : [];

      return rawList
        .slice(0, Math.max(1, Math.min(limit, 50)))
        .map(raw => this.normalizeTrack(raw));
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      throw new Error(`Audius search error: ${err.message}`);
    }
  }

  /**
   * Fetch trending tracks on Audius, optionally filtered by genre.
   */
  async getTrending(limit: number = 10, genre?: string, signal?: AbortSignal): Promise<Track[]> {
    const params = new URLSearchParams({
      app_name: this.appName,
      limit: String(Math.max(1, Math.min(limit, 50)))
    });

    if (genre && genre.trim()) {
      params.append('genre', genre.trim());
    }

    const url = `${this.baseUrl}/tracks/trending?${params.toString()}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (!response.ok) {
        throw new Error(`Audius trending failed with HTTP ${response.status}`);
      }

      const json: AudiusSearchResponse = await response.json();
      const rawList = Array.isArray(json?.data) ? json.data : [];

      return rawList.map(raw => this.normalizeTrack(raw));
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      console.warn(`[AudiusApiClient] getTrending error: ${err.message}`);
      return [];
    }
  }

  /**
   * Fetch a single track by Audius ID.
   */
  async getTrack(trackId: string, signal?: AbortSignal): Promise<Track | null> {
    const tId = encodeURIComponent(trackId.trim());
    const url = `${this.baseUrl}/tracks/${tId}?app_name=${encodeURIComponent(this.appName)}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (response.status === 404) return null;
      if (!response.ok) {
        throw new Error(`Audius getTrack failed with HTTP ${response.status}`);
      }

      const json = await response.json();
      const raw = json?.data;
      return raw ? this.normalizeTrack(raw) : null;
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      console.warn(`[AudiusApiClient] getTrack error for ${trackId}: ${err.message}`);
      return null;
    }
  }

  /**
   * Normalize an Audius track payload to the unified Track contract.
   */
  normalizeTrack(dto: AudiusTrackDto): Track {
    const trackId = String(dto.id || dto.track_id || '');
    const title = (dto.title || 'Unknown Title').trim();
    const artist = (dto.user?.name || dto.user?.handle || 'Audius Artist').trim();
    const durationSeconds = typeof dto.duration === 'number' ? dto.duration : 0;
    const durationMs = durationSeconds * 1000;

    // Artwork: prefer 480x480 for desktop, fallback to 1000x1000 or 150x150
    const artworkUrl =
      dto.artwork?.['480x480'] ||
      dto.artwork?.['1000x1000'] ||
      dto.artwork?.['150x150'] ||
      undefined;

    // Stream URL: prefer stream.url if provided, else standard streaming endpoint
    const streamUri =
      dto.stream?.url ||
      (trackId ? `${this.baseUrl}/tracks/${encodeURIComponent(trackId)}/stream?app_name=${encodeURIComponent(this.appName)}` : undefined);

    const capabilities = ['SEARCH', 'METADATA'];
    if (dto.is_streamable !== false && streamUri) {
      capabilities.push('STREAM');
    }

    return {
      id: `audius:${trackId}`,
      title,
      artist,
      album: dto.genre ? `Audius • ${dto.genre}` : 'Audius Decentralized',
      durationMs,
      artworkUrl,
      provider: 'audius',
      providerTrackId: trackId,
      streamUri,
      playbackType: dto.is_streamable !== false ? 'full' : 'none',
      capabilities,
      genre: dto.genre
    };
  }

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
        throw new Error(`Audius request timed out after ${this.timeoutMs}ms`);
      }
      throw err;
    }
  }
}
