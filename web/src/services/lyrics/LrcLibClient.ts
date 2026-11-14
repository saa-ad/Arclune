import { LrcLibRawResponse, LyricsMetadataQuery } from './LyricsTypes';

export interface LrcLibClientOptions {
  baseUrl?: string;
  userAgent?: string;
  timeoutMs?: number;
}

export class LrcLibClient {
  private readonly baseUrl: string;
  private readonly userAgent: string;
  private readonly timeoutMs: number;

  constructor(options: LrcLibClientOptions = {}) {
    this.baseUrl = (options.baseUrl || 'https://lrclib.net/api').replace(/\/+$/, '');
    this.userAgent = options.userAgent || 'Arclune/1.0 (Web; Music Player)';
    this.timeoutMs = options.timeoutMs || 8000;
  }

  /**
   * Fetch exact lyrics match using track metadata.
   */
  async getExact(query: LyricsMetadataQuery, signal?: AbortSignal): Promise<LrcLibRawResponse | null> {
    if (signal?.aborted) return null;
    const { title, artist, album, durationMs } = query;
    if (!title?.trim() || !artist?.trim()) return null;

    const cleanTitle = title
      .replace(/\s*[\(\[](?:feat\.?|ft\.?|remaster(?:ed)?|official|live|video|deluxe)[^\]\)]*[\)\]]/gi, '')
      .trim();
    const cleanArtist = artist
      .replace(/\s*[\(\[](?:feat\.?|ft\.?)[^\]\)]*[\)\]]/gi, '')
      .trim();

    const params = new URLSearchParams({
      track_name: cleanTitle || title.trim(),
      artist_name: cleanArtist || artist.trim()
    });

    if (album && album.trim() && album.toLowerCase() !== 'single' && album.toLowerCase() !== 'unknown album') {
      params.append('album_name', album.trim());
    }

    if (durationMs && durationMs > 45000) {
      const durationSeconds = Math.round(durationMs / 1000);
      params.append('duration', String(durationSeconds));
    }

    const url = `${this.baseUrl}/get?${params.toString()}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (response.status === 404) {
        // Fallback 1: If query failed with duration, retry once without duration to tolerate duration discrepancies
        if (params.has('duration')) {
          params.delete('duration');
          const fallbackUrl = `${this.baseUrl}/get?${params.toString()}`;
          const fallbackRes = await this.fetchWithTimeout(fallbackUrl, signal);
          if (fallbackRes.ok) {
            return await fallbackRes.json();
          }
          if (fallbackRes.status === 429) {
            const err = new Error('LRCLIB rate limited (HTTP 429)');
            (err as any).statusCode = 429;
            throw err;
          }
        }

        // Fallback 2: If query still failed and has album_name, retry without album_name
        if (params.has('album_name')) {
          params.delete('album_name');
          const fallbackNoAlbumUrl = `${this.baseUrl}/get?${params.toString()}`;
          const fallbackNoAlbumRes = await this.fetchWithTimeout(fallbackNoAlbumUrl, signal);
          if (fallbackNoAlbumRes.ok) {
            return await fallbackNoAlbumRes.json();
          }
          if (fallbackNoAlbumRes.status === 429) {
            const err = new Error('LRCLIB rate limited (HTTP 429)');
            (err as any).statusCode = 429;
            throw err;
          }
        }

        return null;
      }

      if (response.status === 429) {
        const err = new Error('LRCLIB rate limited (HTTP 429)');
        (err as any).statusCode = 429;
        throw err;
      }

      if (!response.ok) {
        const err = new Error(`LRCLIB returned HTTP ${response.status}`);
        (err as any).statusCode = response.status;
        throw err;
      }

      const data: LrcLibRawResponse = await response.json();
      return data;
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      if (err.name === 'TimeoutError' || (err as any).statusCode === 429 || (err as any).statusCode >= 500) {
        throw err;
      }
      return null;
    }
  }

  /**
   * Search LRCLIB candidates with fuzzy fallback and score matching.
   */
  async search(query: LyricsMetadataQuery, signal?: AbortSignal): Promise<LrcLibRawResponse | null> {
    if (signal?.aborted) return null;
    const { title, artist } = query;
    if (!title?.trim()) return null;

    // Clean noisy title tags like (Remastered 2011), [Official Audio], etc.
    const cleanTitle = title
      .replace(/\s*[\(\[](?:feat\.?|ft\.?|remaster(?:ed)?|official|live|video|deluxe)[^\]\)]*[\)\]]/gi, '')
      .trim();

    const cleanArtist = (artist || '')
      .replace(/\s*[\(\[](?:feat\.?|ft\.?)[^\]\)]*[\)\]]/gi, '')
      .trim();

    const searchParams = new URLSearchParams({
      track_name: cleanTitle || title,
      artist_name: cleanArtist || artist
    });

    const url = `${this.baseUrl}/search?${searchParams.toString()}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (response.status === 429) {
        const err = new Error('LRCLIB rate limited (HTTP 429)');
        (err as any).statusCode = 429;
        throw err;
      }
      if (!response.ok) {
        if (response.status === 404) return null;
        const err = new Error(`LRCLIB returned HTTP ${response.status}`);
        (err as any).statusCode = response.status;
        throw err;
      }

      const candidates: LrcLibRawResponse[] = await response.json();
      if (!Array.isArray(candidates) || candidates.length === 0) return null;

      return this.pickBestCandidate(candidates, query);
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      if (err.name === 'TimeoutError' || (err as any).statusCode === 429 || (err as any).statusCode >= 500) {
        throw err;
      }
      return null;
    }
  }

  /**
   * Score and rank candidate items to ensure confidence in track identity.
   */
  pickBestCandidate(candidates: LrcLibRawResponse[], query: LyricsMetadataQuery): LrcLibRawResponse | null {
    const targetTitle = (query.title || '').toLowerCase().trim();
    const targetArtist = (query.artist || '').toLowerCase().trim();
    const targetDurationSec = query.durationMs ? query.durationMs / 1000 : null;

    let bestCandidate: LrcLibRawResponse | null = null;
    let highestScore = -1;

    for (const cand of candidates) {
      let score = 0;
      const candTitle = (cand.trackName || cand.name || '').toLowerCase().trim();
      const candArtist = (cand.artistName || '').toLowerCase().trim();

      // Title match
      if (candTitle === targetTitle) {
        score += 40;
      } else if (candTitle.includes(targetTitle) || targetTitle.includes(candTitle)) {
        score += 25;
      }

      // Artist match
      if (candArtist === targetArtist) {
        score += 30;
      } else if (candArtist.includes(targetArtist) || targetArtist.includes(candArtist)) {
        score += 15;
      }

      // Duration proximity (only evaluate if target track is not a 30s preview)
      if (targetDurationSec && targetDurationSec > 45 && typeof cand.duration === 'number' && cand.duration > 0) {
        const diff = Math.abs(cand.duration - targetDurationSec);
        if (diff <= 2) {
          score += 25;
        } else if (diff <= 5) {
          score += 15;
        } else if (diff <= 12) {
          score += 5;
        } else {
          score -= 20; // Big duration discrepancy penalty
        }
      }

      // Word-level sync preference
      if (cand.hasWordSync) {
        score += 15;
      }

      // Preference for synchronized lyrics
      if (cand.syncedLyrics && cand.syncedLyrics.trim().length > 0) {
        score += 10;
      }

      // Instrumental flag
      if (cand.instrumental) {
        score += 5;
      }

      if (score > highestScore && score >= 30) {
        highestScore = score;
        bestCandidate = cand;
      }
    }

    return bestCandidate;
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
        method: 'GET',
        headers: {
          'Accept': 'application/json',
          'User-Agent': this.userAgent
        },
        signal: controller.signal
      });
      return response;
    } catch (err: any) {
      if (err.name === 'AbortError') {
        if (externalSignal && externalSignal.aborted) {
          throw err; // Genuine external cancellation
        }
        const timeoutErr = new Error(`LRCLIB request timed out after ${this.timeoutMs}ms`);
        (timeoutErr as any).name = 'TimeoutError';
        throw timeoutErr;
      }
      throw err;
    } finally {
      clearTimeout(timeoutId);
    }
  }
}
