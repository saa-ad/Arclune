import { BaseMusicProvider } from './BaseMusicProvider';
import { ProviderCapability, ProviderTrack } from '../types';
import { cleanHtmlText } from '../utils/htmlEntities';
import { decryptMediaUrl, selectBitrateUrl, upgradeArtworkUrl } from '../utils/crypto';

export class JioSaavnProvider implements BaseMusicProvider {
  readonly providerId = 'jiosaavn';
  readonly providerName = 'JioSaavn';
  readonly supportedCapabilities: ProviderCapability[] = ['SEARCH', 'METADATA', 'STREAM', 'LYRICS'];

  private readonly baseUrl = 'https://www.jiosaavn.com/api.php';
  private readonly defaultHeaders = {
    'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36',
    'Accept': 'application/json, text/plain, */*'
  };

  /**
   * Resilient upstream fetch with 8s timeout, exponential backoff, and retries on cold/transient TCP/TLS failures.
   */
  private async fetchWithRetry(url: string, maxAttempts: number = 3): Promise<Response> {
    let lastError: any = null;

    for (let attempt = 1; attempt <= maxAttempts; attempt++) {
      try {
        const response = await fetch(url, {
          headers: this.defaultHeaders,
          signal: AbortSignal.timeout(8000)
        });
        return response;
      } catch (err: any) {
        lastError = err;
        const causeCode = (err?.cause as any)?.code || (err?.cause as any)?.message || '';
        const isTransient =
          err.name === 'TimeoutError' ||
          err.name === 'AbortError' ||
          err.message?.includes('fetch failed') ||
          causeCode.includes('ECONNRESET') ||
          causeCode.includes('ETIMEDOUT') ||
          causeCode.includes('UND_ERR_CONNECT_TIMEOUT');

        if (attempt < maxAttempts && isTransient) {
          const delay = attempt * 500;
          console.warn(`[JioSaavnProvider] Upstream request attempt ${attempt} failed (${err.message}${causeCode ? ` - ${causeCode}` : ''}). Retrying in ${delay}ms...`);
          await new Promise(res => setTimeout(res, delay));
        } else {
          break;
        }
      }
    }

    throw lastError;
  }

  /**
   * Search JioSaavn catalog and return normalized ProviderTracks with streamUri resolved.
   */
  async search(query: string, limit: number = 20): Promise<ProviderTrack[]> {
    if (!query || query.trim() === '') {
      return [];
    }

    const boundedLimit = Math.max(1, Math.min(limit, 50));
    const url = new URL(this.baseUrl);
    url.searchParams.set('__call', 'search.getResults');
    url.searchParams.set('_format', 'json');
    url.searchParams.set('_marker', '0');
    url.searchParams.set('api_version', '4');
    url.searchParams.set('ctx', 'web6dot0');
    url.searchParams.set('n', boundedLimit.toString());
    url.searchParams.set('p', '1');
    url.searchParams.set('q', query.trim());

    try {
      const response = await this.fetchWithRetry(url.toString());

      if (!response.ok) {
        throw new Error(`Upstream JioSaavn search returned HTTP ${response.status}`);
      }

      const text = await response.text();
      const data = JSON.parse(text);
      const rawResults = Array.isArray(data?.results) ? data.results : [];

      return rawResults.map((raw: any) => this.mapToProviderTrack(raw));
    } catch (err: any) {
      const cause = (err?.cause as any)?.code || (err?.cause as any)?.message || '';
      console.error(`[JioSaavnProvider] Search error for query "${query}":`, err.message, cause ? `(Cause: ${cause})` : '');
      return [];
    }
  }

  /**
   * Get complete track details and streamUri by trackId (e.g. JioSaavn PID).
   */
  async getTrack(trackId: string): Promise<ProviderTrack | null> {
    if (!trackId || trackId.trim() === '') return null;

    const url = new URL(this.baseUrl);
    url.searchParams.set('__call', 'song.getDetails');
    url.searchParams.set('pids', trackId.trim());
    url.searchParams.set('_format', 'json');
    url.searchParams.set('_marker', '0');
    url.searchParams.set('api_version', '4');
    url.searchParams.set('ctx', 'web6dot0');

    try {
      const response = await this.fetchWithRetry(url.toString());

      if (!response.ok) {
        throw new Error(`Upstream JioSaavn song.getDetails returned HTTP ${response.status}`);
      }

      const text = await response.text();
      const data = JSON.parse(text);

      let rawSong = null;
      if (Array.isArray(data?.songs) && data.songs.length > 0) {
        rawSong = data.songs[0];
      } else if (data?.[trackId]) {
        rawSong = data[trackId];
      }

      return rawSong ? this.mapToProviderTrack(rawSong) : null;
    } catch (err: any) {
      const cause = (err?.cause as any)?.code || (err?.cause as any)?.message || '';
      console.error(`[JioSaavnProvider] getTrack error for id "${trackId}":`, err.message, cause ? `(Cause: ${cause})` : '');
      return null;
    }
  }

  /**
   * Resolves the highest quality direct stream URL for a given trackId.
   */
  async resolveStream(trackId: string): Promise<string | null> {
    const track = await this.getTrack(trackId);
    return track?.streamUri || null;
  }

  /**
   * Pure mapping function transforming JioSaavn raw payload to the unified ProviderTrack contract.
   */
  mapToProviderTrack(raw: any): ProviderTrack {
    const moreInfo = raw?.more_info || {};

    // 1. Title
    const title = cleanHtmlText(raw?.title) || 'Unknown Title';

    // 2. Artist extraction: prefer primary artists, fallback to music, subtitle, or Unknown
    let artist = '';
    const primaryArtists = moreInfo?.artistMap?.primary_artists;
    if (Array.isArray(primaryArtists) && primaryArtists.length > 0) {
      artist = primaryArtists.map((a: any) => cleanHtmlText(a?.name)).filter(Boolean).join(', ');
    }
    if (!artist && moreInfo?.music) {
      artist = cleanHtmlText(moreInfo.music);
    }
    if (!artist && raw?.subtitle) {
      const parts = raw.subtitle.split(' - ');
      artist = cleanHtmlText(parts[0]);
    }
    if (!artist) {
      artist = 'Unknown Artist';
    }

    // 3. Album
    const album = cleanHtmlText(moreInfo?.album || '');

    // 4. Duration in ms
    const durationSeconds = parseInt(moreInfo?.duration || '0', 10) || 0;
    const durationMs = durationSeconds * 1000;

    // 5. High-resolution artwork
    const artworkUrl = upgradeArtworkUrl(raw?.image);

    // 6. Direct media stream resolution
    const encryptedMediaUrl = moreInfo?.encrypted_media_url;
    const decryptedUrl = decryptMediaUrl(encryptedMediaUrl);
    const has320 = moreInfo?.['320kbps'] === 'true' || moreInfo?.['320kbps'] === true;
    const streamUri = selectBitrateUrl(decryptedUrl, has320, 320);

    // 7. Capabilities
    const capabilities: ProviderCapability[] = ['SEARCH', 'METADATA'];
    if (streamUri) {
      capabilities.push('STREAM');
    }
    if (moreInfo?.has_lyrics === 'true' || moreInfo?.has_lyrics === true) {
      capabilities.push('LYRICS');
    }

    return {
      providerId: this.providerId,
      providerTrackId: raw?.id ? String(raw.id) : '',
      title,
      artist,
      album,
      durationMs,
      artworkUrl,
      streamUri,
      capabilities
    };
  }
}
