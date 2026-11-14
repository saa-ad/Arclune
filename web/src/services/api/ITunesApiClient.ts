import { API_CONFIG } from './ApiConfig';
import { ItunesSearchResponse, ItunesTrackDto } from './ApiTypes';
import { Track } from '../../types';

export class ITunesApiClient {
  private readonly baseUrl: string;
  private readonly timeoutMs: number;

  constructor(
    baseUrl: string = API_CONFIG.itunesBaseUrl,
    timeoutMs: number = API_CONFIG.defaultTimeoutMs
  ) {
    this.baseUrl = baseUrl.replace(/\/+$/, '');
    this.timeoutMs = timeoutMs;
  }

  /**
   * Search iTunes music catalog for 30-second preview tracks and rich metadata.
   */
  async search(query: string, limit: number = 20, signal?: AbortSignal): Promise<Track[]> {
    const trimmed = query.trim();
    if (!trimmed) return [];

    const params = new URLSearchParams({
      term: trimmed,
      media: 'music',
      entity: 'song',
      limit: String(Math.max(1, Math.min(limit, 50)))
    });

    const url = `${this.baseUrl}/search?${params.toString()}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (!response.ok) {
        throw new Error(`iTunes search failed with HTTP ${response.status}`);
      }

      const json: ItunesSearchResponse = await response.json();
      const rawList = Array.isArray(json?.results) ? json.results : [];

      return rawList.map(raw => this.normalizeTrack(raw));
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      throw new Error(`iTunes search error: ${err.message}`);
    }
  }

  /**
   * Fetch top chart hits from Apple Music RSS feed.
   */
  async getTopCharts(limit: number = 10, signal?: AbortSignal): Promise<Track[]> {
    const clampedLimit = Math.max(1, Math.min(limit, 25));
    const url = `https://itunes.apple.com/us/rss/topsongs/limit=${clampedLimit}/json`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (!response.ok) {
        throw new Error(`iTunes charts failed with HTTP ${response.status}`);
      }

      const json = await response.json();
      const rawEntries = json?.feed?.entry;
      if (!rawEntries) return [];

      const entries = Array.isArray(rawEntries) ? rawEntries : [rawEntries];

      return entries.map((entry: any) => {
        const trackId = entry.id?.attributes?.['im:id'] || String(Math.floor(Math.random() * 1000000));
        const title = entry['im:name']?.label || 'Unknown Track';
        const artist = entry['im:artist']?.label || 'Unknown Artist';
        const album = entry['im:collection']?.['im:name']?.label || 'Top Hit Single';

        // Image
        const images = entry['im:image'];
        let rawArtwork: string | undefined;
        if (Array.isArray(images) && images.length > 0) {
          rawArtwork = images[images.length - 1]?.label;
        }
        const artworkUrl = rawArtwork ? rawArtwork.replace(/\/\d+x\d+bb\./, '/600x600bb.') : undefined;

        // Preview audio link
        let previewUrl: string | undefined;
        const links = entry.link;
        if (Array.isArray(links)) {
          const enclosure = links.find((l: any) => l.attributes?.rel === 'enclosure');
          previewUrl = enclosure?.attributes?.href;
        } else if (links?.attributes?.rel === 'enclosure') {
          previewUrl = links.attributes.href;
        }

        // Duration
        const durationRaw = entry['im:duration']?.label;
        const durationMs = durationRaw ? parseInt(durationRaw, 10) : 30000;

        const genre = entry.category?.attributes?.label;

        const capabilities = ['METADATA'];
        if (previewUrl) capabilities.push('PREVIEW');

        return {
          id: `itunes:${trackId}`,
          title,
          artist,
          album,
          durationMs,
          artworkUrl,
          provider: 'itunes',
          providerTrackId: trackId,
          previewUrl,
          streamUri: previewUrl,
          playbackType: previewUrl ? 'preview' : 'none',
          capabilities,
          genre
        } as Track;
      });
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      console.warn(`[ITunesApiClient] getTopCharts error: ${err.message}`);
      return [];
    }
  }

  /**
   * Normalize an iTunes track payload to the unified Track contract.
   * Accurately reflects that iTunes tracks are previews, not unrestricted full streams.
   */
  normalizeTrack(dto: ItunesTrackDto): Track {
    const trackId = String(dto.trackId || '');
    const title = (dto.trackName || 'Unknown Title').trim();
    const artist = (dto.artistName || 'Unknown Artist').trim();
    const album = (dto.collectionName || 'Single').trim();
    const durationMs = typeof dto.trackTimeMillis === 'number' ? dto.trackTimeMillis : 0;

    // High-resolution artwork: upgrade 100x100 to 600x600
    const rawArtwork = dto.artworkUrl100 || dto.artworkUrl60 || dto.artworkUrl30;
    const artworkUrl = rawArtwork ? rawArtwork.replace('100x100bb.jpg', '600x600bb.jpg') : undefined;

    const previewUrl = dto.previewUrl || undefined;

    const capabilities = ['SEARCH', 'METADATA'];
    if (previewUrl) {
      capabilities.push('PREVIEW');
    }

    return {
      id: `itunes:${trackId}`,
      title,
      artist,
      album,
      durationMs,
      artworkUrl,
      provider: 'itunes',
      providerTrackId: trackId,
      previewUrl,
      streamUri: previewUrl, // Preview playback
      playbackType: previewUrl ? 'preview' : 'none',
      capabilities,
      genre: dto.primaryGenreName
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
        throw new Error(`iTunes request timed out after ${this.timeoutMs}ms`);
      }
      throw err;
    }
  }
}
