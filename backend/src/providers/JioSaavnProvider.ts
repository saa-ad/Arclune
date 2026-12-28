import { BaseMusicProvider } from './BaseMusicProvider';
import { ProviderCapability, ProviderTrack } from '../types';
import { cleanHtmlText } from '../utils/htmlEntities';
import { decryptMediaUrl, selectBitrateUrl, upgradeArtworkUrl } from '../utils/crypto';

export class JioSaavnProvider implements BaseMusicProvider {
  readonly providerId = 'jiosaavn';
  readonly providerName = 'JioSaavn';
  readonly supportedCapabilities: ProviderCapability[] = ['SEARCH', 'METADATA', 'STREAM', 'LYRICS'];

  static readonly RETRY_CONFIG = {
    maxAttempts: 2,
    timeoutMs: 7000,
    delayMs: 500
  };

  private readonly baseUrl = 'https://www.jiosaavn.com/api.php';
  private readonly defaultHeaders = {
    'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36',
    'Accept': 'application/json, text/plain, */*'
  };

  /**
   * Resilient upstream fetch with 7s timeout per attempt, bounded retries (max 2 attempts),
   * and 500ms backoff on transient TCP/TLS or 5xx/429 failures.
   */
  async fetchWithRetry(
    url: string,
    options: {
      maxAttempts?: number;
      timeoutMs?: number;
      delayMs?: number;
      fetchFn?: typeof fetch;
      signal?: AbortSignal;
    } = {}
  ): Promise<Response> {
    const maxAttempts = options.maxAttempts ?? JioSaavnProvider.RETRY_CONFIG.maxAttempts;
    const timeoutMs = options.timeoutMs ?? JioSaavnProvider.RETRY_CONFIG.timeoutMs;
    const delayMs = options.delayMs ?? JioSaavnProvider.RETRY_CONFIG.delayMs;
    const customFetch = options.fetchFn ?? fetch;

    let lastError: any = null;

    for (let attempt = 1; attempt <= maxAttempts; attempt++) {
      if (options.signal?.aborted) {
        const abortErr = new Error('This operation was aborted');
        abortErr.name = 'AbortError';
        throw abortErr;
      }

      try {
        const timeoutSignal = AbortSignal.timeout(timeoutMs);
        const combinedSignal = options.signal
          ? AbortSignal.any([options.signal, timeoutSignal])
          : timeoutSignal;

        const response = await customFetch(url, {
          headers: this.defaultHeaders,
          signal: combinedSignal
        });

        // Check for transient server errors: HTTP 429 and complete HTTP 5xx range (500–599)
        const isRetryableStatus =
          response.status === 429 ||
          (response.status >= 500 && response.status <= 599);

        if (isRetryableStatus && attempt < maxAttempts) {
          console.warn(`[JioSaavnProvider] Upstream request attempt ${attempt} returned HTTP ${response.status}. Retrying in ${delayMs}ms...`);

          // Safely dispose of abandoned response body to release underlying socket and connection resources
          try {
            if (response.body && typeof response.body.cancel === 'function') {
              await response.body.cancel().catch(() => {});
            } else if (typeof (response as any).arrayBuffer === 'function') {
              await (response as any).arrayBuffer().catch(() => {});
            } else if (typeof response.text === 'function') {
              await response.text().catch(() => {});
            }
          } catch {
            // Ignore disposal errors
          }

          await new Promise(res => setTimeout(res, delayMs));
          continue;
        }

        // Return non-retryable responses (2xx, 3xx, 4xx client errors like 400/404, or after exhausting attempts)
        return response;
      } catch (err: any) {
        lastError = err;
        if (options.signal?.aborted) {
          throw err;
        }
        const causeCode = (err?.cause as any)?.code || (err?.cause as any)?.message || '';
        const isTransient =
          err.name === 'TimeoutError' ||
          err.name === 'AbortError' ||
          err.message?.includes('fetch failed') ||
          causeCode.includes('ECONNRESET') ||
          causeCode.includes('ETIMEDOUT') ||
          causeCode.includes('ECONNREFUSED') ||
          causeCode.includes('UND_ERR_CONNECT_TIMEOUT') ||
          causeCode.includes('UND_ERR_SOCKET') ||
          causeCode.includes('EAI_AGAIN');

        if (attempt < maxAttempts && isTransient) {
          console.warn(`[JioSaavnProvider] Upstream request attempt ${attempt} failed (${err.message}${causeCode ? ` - ${causeCode}` : ''}). Retrying in ${delayMs}ms...`);
          await new Promise(res => setTimeout(res, delayMs));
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
   * Retrieve plain lyrics for a JioSaavn track by exact track ID.
   * Resolves plain text with HTML tags converted to newlines and HTML entities unescaped.
   * Returns null if track has no lyrics, upstream returns failure, or ID is invalid.
   */
  async getLyrics(
    trackId: string,
    options: {
      timeoutMs?: number;
      fetchFn?: typeof fetch;
      signal?: AbortSignal;
    } = {}
  ): Promise<string | null> {
    if (!trackId || typeof trackId !== 'string') return null;
    const trimmedId = trackId.trim();
    if (!trimmedId || trimmedId.length > 64 || !/^[a-zA-Z0-9_-]+$/.test(trimmedId)) {
      return null;
    }

    const url = new URL(this.baseUrl);
    url.searchParams.set('__call', 'lyrics.getLyrics');
    url.searchParams.set('lyrics_id', trimmedId);
    url.searchParams.set('ctx', 'web6dot0');
    url.searchParams.set('api_version', '4');
    url.searchParams.set('_format', 'json');
    url.searchParams.set('_marker', '0');

    try {
      const response = await this.fetchWithRetry(url.toString(), {
        timeoutMs: options.timeoutMs,
        fetchFn: options.fetchFn,
        signal: options.signal
      });

      if (!response.ok) {
        if (response.status === 404) {
          return null;
        }
        if (response.status === 429) {
          const rateErr = new Error(`Upstream JioSaavn rate limit reached (HTTP 429)`);
          (rateErr as any).statusCode = 429;
          throw rateErr;
        }
        throw new Error(`Upstream JioSaavn lyrics returned HTTP ${response.status}`);
      }

      // Read text first to parse JSON regardless of Content-Type (which may be text/html)
      const rawBody = await response.text();
      let data: any;
      try {
        data = JSON.parse(rawBody);
      } catch {
        throw new Error('Malformed JSON received from upstream JioSaavn lyrics');
      }

      // Validate JSON shape
      if (!data || typeof data !== 'object' || Array.isArray(data)) {
        throw new Error('Unexpected response structure received from upstream JioSaavn lyrics');
      }

      // Treat status: "failure" as confirmed absence of lyrics
      if (data.status === 'failure') {
        return null;
      }

      // Validate lyrics field
      if (typeof data.lyrics === 'string') {
        const trimmed = data.lyrics.trim();
        if (!trimmed) {
          return null;
        }
        const cleaned = this.cleanLyrics(data.lyrics);
        return cleaned || null;
      }

      // Status success with missing/null lyrics field is also confirmed absence of lyrics
      if (data.status === 'success' && (data.lyrics === undefined || data.lyrics === null)) {
        return null;
      }

      // Any other unexpected payload structure without lyrics or failure status
      throw new Error('Unexpected response structure received from upstream JioSaavn lyrics');
    } catch (err: any) {
      if (err.name === 'TimeoutError' || err.message?.includes('timeout')) {
        const timeoutErr = new Error(`JioSaavn lyrics request timed out for id "${trimmedId}"`);
        timeoutErr.name = 'TimeoutError';
        throw timeoutErr;
      }
      if (err.name === 'AbortError' || err.message?.includes('aborted')) {
        const abortErr = new Error(`JioSaavn lyrics request aborted for id "${trimmedId}"`);
        abortErr.name = 'AbortError';
        throw abortErr;
      }
      throw err;
    }
  }

  /**
   * Sanitizes raw JioSaavn lyrics by converting <br> tags to newlines and decoding HTML entities.
   */
  cleanLyrics(raw: string): string {
    if (!raw) return '';
    const withNewlines = raw.replace(/<br\s*\/?>/gi, '\n');
    return cleanHtmlText(withNewlines);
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
