import { API_CONFIG } from './ApiConfig';
import { BackendHealthResponse, BackendProviderInfo, BackendProviderTrack } from './ApiTypes';
import { Track } from '../../types';

export interface BackendApiClientOptions {
  jiosaavnSearchTimeoutMs?: number;
  jiosaavnTrackTimeoutMs?: number;
}

export class BackendApiClient {
  private readonly baseUrl: string;
  private readonly timeoutMs: number;
  private readonly jiosaavnSearchTimeoutMs: number;
  private readonly jiosaavnTrackTimeoutMs: number;

  constructor(
    baseUrl: string = API_CONFIG.backendBaseUrl,
    timeoutMs: number = API_CONFIG.defaultTimeoutMs,
    options?: BackendApiClientOptions
  ) {
    this.baseUrl = baseUrl.replace(/\/+$/, '');
    this.timeoutMs = timeoutMs;
    this.jiosaavnSearchTimeoutMs = options?.jiosaavnSearchTimeoutMs ?? API_CONFIG.jiosaavnSearchTimeoutMs;
    this.jiosaavnTrackTimeoutMs = options?.jiosaavnTrackTimeoutMs ?? API_CONFIG.jiosaavnTrackTimeoutMs;
  }

  /**
   * Check backend health and connectivity.
   */
  async getHealth(signal?: AbortSignal): Promise<BackendHealthResponse | null> {
    const url = `${this.baseUrl}/health`;
    try {
      const response = await this.fetchWithTimeout(url, signal, this.timeoutMs);
      try {
        if (!response.ok) {
          throw new Error(`Backend health check failed with HTTP ${response.status}`);
        }
        return await response.json();
      } finally {
        (response as any).cleanup?.();
      }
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
      const response = await this.fetchWithTimeout(url, signal, this.timeoutMs);
      try {
        if (!response.ok) {
          throw new Error(`Failed to fetch providers: HTTP ${response.status}`);
        }
        return await response.json();
      } finally {
        (response as any).cleanup?.();
      }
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
    const isJioSaavn = targetProvider === 'jiosaavn';
    const requestTimeoutMs = isJioSaavn ? this.jiosaavnSearchTimeoutMs : this.timeoutMs;

    const params = new URLSearchParams({
      q: trimmed,
      provider: targetProvider,
      limit: String(Math.max(1, Math.min(limit, 50)))
    });

    const url = `${this.baseUrl}/search?${params.toString()}`;

    try {
      const response = await this.fetchWithTimeout(url, signal, requestTimeoutMs);
      try {
        if (!response.ok) {
          const errorText = typeof response.text === 'function' ? await response.text().catch(() => '') : '';
          throw new Error(`Backend search failed with HTTP ${response.status}: ${errorText || response.statusText}`);
        }

        const rawTracks: BackendProviderTrack[] = await response.json();
        if (!Array.isArray(rawTracks)) {
          throw new Error('Malformed backend search response: expected array');
        }

        return rawTracks.map(track => this.normalizeTrack(track));
      } finally {
        (response as any).cleanup?.();
      }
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
    const targetProvider = providerId.trim().toLowerCase();
    const isJioSaavn = targetProvider === 'jiosaavn';
    const requestTimeoutMs = isJioSaavn ? this.jiosaavnTrackTimeoutMs : this.timeoutMs;
    const url = `${this.baseUrl}/track/${pId}/${tId}`;

    try {
      const response = await this.fetchWithTimeout(url, signal, requestTimeoutMs);
      try {
        if (response.status === 404) return null;
        if (!response.ok) {
          throw new Error(`Backend getTrack failed with HTTP ${response.status}`);
        }

        const raw: BackendProviderTrack = await response.json();
        return this.normalizeTrack(raw);
      } finally {
        (response as any).cleanup?.();
      }
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      console.warn(`[BackendApiClient] getTrack error for ${providerId}:${trackId}: ${err.message}`);
      return null;
    }
  }

  /**
   * Fetch plain lyrics for a JioSaavn track by exact provider track ID.
   * Returns null if lyrics are confirmed not found (HTTP 404).
   * Throws if an upstream network error, timeout, HTTP 5xx/504 error,
   * malformed JSON, or unexpected payload structure occurs.
   * Re-throws AbortError if cancelled.
   */
  async getLyrics(
    providerId: string,
    trackId: string,
    signal?: AbortSignal
  ): Promise<string | null> {
    const trimmedProvider = providerId ? providerId.trim().toLowerCase() : '';
    const trimmedTrackId = trackId ? trackId.trim() : '';
    if (trimmedProvider !== 'jiosaavn' || !trimmedTrackId) {
      return null;
    }

    const url = `${this.baseUrl}/lyrics/jiosaavn/${encodeURIComponent(trimmedTrackId)}`;
    try {
      const response = await this.fetchWithTimeout(url, signal, this.timeoutMs);
      try {
        if (!response.ok) {
          if (response.status === 404) {
            return null;
          }
          const err = new Error(`Backend lyrics request failed with HTTP ${response.status}`);
          (err as any).statusCode = response.status;
          throw err;
        }

        let data: any;
        try {
          data = await response.json();
        } catch {
          throw new Error('Malformed JSON received from backend lyrics endpoint');
        }

        if (
          !data ||
          typeof data !== 'object' ||
          Array.isArray(data) ||
          typeof data.lyrics !== 'string' ||
          !data.lyrics.trim()
        ) {
          throw new Error('Unexpected response payload received from backend lyrics endpoint');
        }

        return data.lyrics.trim();
      } finally {
        (response as any).cleanup?.();
      }
    } catch (err: any) {
      if (err.name === 'AbortError') {
        throw err;
      }
      console.warn(`[BackendApiClient] getLyrics error for ${providerId}:${trackId}: ${err.message}`);
      throw err;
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
   * Keeps timeout active across both initial network fetch and body consumption (json/text/arrayBuffer/blob).
   * Ensures timers and abort listeners are cleaned up reliably without memory leaks.
   */
  private async fetchWithTimeout(
    url: string,
    externalSignal?: AbortSignal,
    timeoutMs: number = this.timeoutMs
  ): Promise<Response> {
    const controller = new AbortController();
    let timeoutId: ReturnType<typeof setTimeout> | undefined;
    let isCleanedUp = false;

    const cleanup = () => {
      if (isCleanedUp) return;
      isCleanedUp = true;
      if (timeoutId !== undefined) {
        clearTimeout(timeoutId);
        timeoutId = undefined;
      }
      if (externalSignal && onAbort) {
        externalSignal.removeEventListener('abort', onAbort);
      }
    };

    const onAbort = () => {
      controller.abort();
      cleanup();
    };

    if (externalSignal) {
      if (externalSignal.aborted) {
        cleanup();
        throw new DOMException('Request aborted', 'AbortError');
      }
      externalSignal.addEventListener('abort', onAbort);
    }

    timeoutId = setTimeout(() => {
      controller.abort();
    }, timeoutMs);

    const translateError = (err: any) => {
      if (externalSignal?.aborted) {
        return new DOMException('Request aborted', 'AbortError');
      }
      if (controller.signal.aborted) {
        return new Error(`Request timed out after ${timeoutMs}ms`);
      }
      return err;
    };

    try {
      const response = await fetch(url, {
        signal: controller.signal,
        headers: {
          'Accept': 'application/json'
        }
      });

      // Wrap body consumption methods so timeout covers body read as well
      const wrappedResponse = new Proxy(response, {
        get(target, prop) {
          if (
            (prop === 'json' || prop === 'text' || prop === 'arrayBuffer' || prop === 'blob') &&
            typeof (target as any)[prop] === 'function'
          ) {
            const originalMethod = (target as any)[prop].bind(target);
            return async () => {
              let abortListener: (() => void) | undefined;
              const abortPromise = new Promise<never>((_, reject) => {
                if (controller.signal.aborted) {
                  reject(translateError(new DOMException('The operation was aborted.', 'AbortError')));
                  return;
                }
                abortListener = () => {
                  try {
                    if (target.body && typeof target.body.cancel === 'function') {
                      target.body.cancel().catch(() => {});
                    }
                  } catch {}
                  reject(translateError(new DOMException('The operation was aborted.', 'AbortError')));
                };
                controller.signal.addEventListener('abort', abortListener, { once: true });
              });

              try {
                return await Promise.race([originalMethod(), abortPromise]);
              } catch (err: any) {
                throw translateError(err);
              } finally {
                if (abortListener) {
                  controller.signal.removeEventListener('abort', abortListener);
                }
                cleanup();
              }
            };
          }
          if (prop === 'cleanup') {
            return cleanup;
          }
          // Use original target as receiver to preserve native getter slots and method binding
          const val = Reflect.get(target, prop, target);
          return typeof val === 'function' ? val.bind(target) : val;
        }
      });

      return wrappedResponse;
    } catch (err: any) {
      cleanup();
      throw translateError(err);
    }
  }
}
