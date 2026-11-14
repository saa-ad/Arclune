import { API_CONFIG } from './ApiConfig';
import { JamendoResponse, JamendoTrackDto } from './ApiTypes';
import { Track } from '../../types';

export class JamendoApiClient {
  private readonly baseUrl: string;
  private readonly clientId: string;
  private readonly timeoutMs: number;

  constructor(
    baseUrl: string = API_CONFIG.jamendoBaseUrl,
    clientId: string = API_CONFIG.jamendoClientId,
    timeoutMs: number = API_CONFIG.defaultTimeoutMs
  ) {
    this.baseUrl = baseUrl.replace(/\/+$/, '');
    this.clientId = clientId;
    this.timeoutMs = timeoutMs;
  }

  /**
   * Search Jamendo licensed catalog for tracks with full streaming audio.
   */
  async search(query: string, limit: number = 20, signal?: AbortSignal): Promise<Track[]> {
    const trimmed = query.trim();
    if (!trimmed) return [];

    const boundedLimit = Math.max(1, Math.min(limit, 50));
    const params = new URLSearchParams({
      client_id: this.clientId,
      format: 'json',
      limit: String(boundedLimit),
      namesearch: trimmed,
      include: 'musicinfo',
      audioformat: 'mp32'
    });

    const url = `${this.baseUrl}/tracks/?${params.toString()}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (!response.ok) {
        throw new Error(`Jamendo search failed with HTTP ${response.status}`);
      }

      const json: JamendoResponse = await response.json();
      if (json.headers?.code !== 0 && json.headers?.error_message) {
        throw new Error(`Jamendo API error: ${json.headers.error_message}`);
      }

      const rawList = Array.isArray(json?.results) ? json.results : [];
      return rawList.map(raw => this.normalizeTrack(raw));
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      throw new Error(`Jamendo search error: ${err.message}`);
    }
  }

  /**
   * Retrieve track details and audio stream URL by Jamendo track ID.
   */
  async getTrack(trackId: string, signal?: AbortSignal): Promise<Track | null> {
    const trimmed = trackId.trim();
    if (!trimmed) return null;

    const params = new URLSearchParams({
      client_id: this.clientId,
      format: 'json',
      id: trimmed,
      include: 'musicinfo',
      audioformat: 'mp32'
    });

    const url = `${this.baseUrl}/tracks/?${params.toString()}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (response.status === 404) return null;
      if (!response.ok) {
        throw new Error(`Jamendo getTrack failed with HTTP ${response.status}`);
      }

      const json: JamendoResponse = await response.json();
      const first = json?.results?.[0];
      return first ? this.normalizeTrack(first) : null;
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      console.warn(`[JamendoApiClient] getTrack error for ID ${trimmed}: ${err.message}`);
      return null;
    }
  }

  /**
   * Fetch popular / trending tracks ordered by total popularity.
   */
  async getTrending(limit: number = 10, signal?: AbortSignal): Promise<Track[]> {
    const boundedLimit = Math.max(1, Math.min(limit, 50));
    const params = new URLSearchParams({
      client_id: this.clientId,
      format: 'json',
      limit: String(boundedLimit),
      order: 'popularity_total',
      include: 'musicinfo',
      audioformat: 'mp32'
    });

    const url = `${this.baseUrl}/tracks/?${params.toString()}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (!response.ok) {
        throw new Error(`Jamendo trending failed with HTTP ${response.status}`);
      }

      const json: JamendoResponse = await response.json();
      const rawList = Array.isArray(json?.results) ? json.results : [];
      return rawList.map(raw => this.normalizeTrack(raw));
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      console.warn(`[JamendoApiClient] getTrending error: ${err.message}`);
      return [];
    }
  }

  /**
   * Normalize Jamendo DTO into Arclune unified Track model.
   */
  normalizeTrack(dto: JamendoTrackDto): Track {
    const id = String(dto.id || '');
    const streamUri = dto.audio || undefined;

    return {
      id: `jamendo:${id}`,
      title: dto.name || 'Unknown Title',
      artist: dto.artist_name || 'Jamendo Artist',
      album: dto.album_name || '',
      durationMs: (dto.duration || 0) * 1000,
      artworkUrl: dto.image || dto.album_image || undefined,
      provider: 'jamendo',
      providerTrackId: id,
      playbackType: streamUri ? 'full' : 'none',
      streamUri,
      capabilities: streamUri ? ['SEARCH', 'METADATA', 'STREAM'] : ['SEARCH', 'METADATA']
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
    } catch (err) {
      clearTimeout(timeoutId);
      throw err;
    }
  }
}
