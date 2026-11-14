import { API_CONFIG } from './ApiConfig';
import { ArchiveOrgDocDto, ArchiveOrgMetadataResponse, ArchiveOrgSearchResponse } from './ApiTypes';
import { Track } from '../../types';

export class ArchiveOrgApiClient {
  private readonly baseUrl: string;
  private readonly timeoutMs: number;

  constructor(
    baseUrl: string = API_CONFIG.archiveOrgBaseUrl,
    timeoutMs: number = API_CONFIG.defaultTimeoutMs
  ) {
    this.baseUrl = baseUrl.replace(/\/+$/, '');
    this.timeoutMs = timeoutMs;
  }

  /**
   * Search Internet Archive audio items.
   */
  async search(query: string, limit: number = 20, signal?: AbortSignal): Promise<Track[]> {
    return this.executeSearch(query, limit, null, signal);
  }

  /**
   * Search specifically within the Musopen curated collection on Internet Archive.
   */
  async searchMusopen(query: string, limit: number = 20, signal?: AbortSignal): Promise<Track[]> {
    return this.executeSearch(query, limit, 'musopen', signal);
  }

  /**
   * Retrieve track details and resolve stream URI from Archive.org metadata endpoint.
   * NOTE: As verified in Android implementation, do NOT append .json to /metadata/<id>!
   */
  async getTrack(identifier: string, providerId: string = 'internet_archive', signal?: AbortSignal): Promise<Track | null> {
    const trimmed = identifier.trim();
    if (!trimmed) return null;

    const url = `${this.baseUrl}/metadata/${encodeURIComponent(trimmed)}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (response.status === 404) return null;
      if (!response.ok) {
        throw new Error(`Archive.org metadata failed with HTTP ${response.status}`);
      }

      const meta: ArchiveOrgMetadataResponse = await response.json();
      return this.mapMetadataToTrack(trimmed, meta, providerId);
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      console.warn(`[ArchiveOrgApiClient] getTrack error for ${trimmed}: ${err.message}`);
      return null;
    }
  }

  /**
   * Fetch most-downloaded audio items (charts / trending).
   */
  async getTrending(limit: number = 10, collection?: string, signal?: AbortSignal): Promise<Track[]> {
    const boundedLimit = Math.max(1, Math.min(limit, 50));
    let q = 'mediatype:audio';
    if (collection) {
      q = `collection:${collection} AND ${q}`;
    }

    const params = new URLSearchParams({
      q,
      rows: String(boundedLimit),
      output: 'json'
    });
    // Add fl[] parameters
    const searchFields = ['identifier', 'title', 'creator', 'album', 'duration', 'year'];
    searchFields.forEach(f => params.append('fl[]', f));
    params.append('sort[]', 'downloads desc');

    const url = `${this.baseUrl}/advancedsearch.php?${params.toString()}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (!response.ok) {
        throw new Error(`Archive.org trending failed with HTTP ${response.status}`);
      }

      const json: ArchiveOrgSearchResponse = await response.json();
      const docs = json?.response?.docs || [];
      return docs.map(doc => this.normalizeSearchDoc(doc, collection ? 'musopen' : 'internet_archive'));
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      console.warn(`[ArchiveOrgApiClient] getTrending error: ${err.message}`);
      return [];
    }
  }

  private async executeSearch(
    query: string,
    limit: number,
    collectionFilter: string | null,
    signal?: AbortSignal
  ): Promise<Track[]> {
    const trimmed = query.trim();
    if (!trimmed) return [];

    const boundedLimit = Math.max(1, Math.min(limit, 50));
    let q = `mediatype:audio AND (${trimmed})`;
    if (collectionFilter) {
      q = `collection:${collectionFilter} AND ${q}`;
    }

    const params = new URLSearchParams({
      q,
      rows: String(boundedLimit),
      output: 'json'
    });
    const searchFields = ['identifier', 'title', 'creator', 'album', 'duration', 'year'];
    searchFields.forEach(f => params.append('fl[]', f));

    const url = `${this.baseUrl}/advancedsearch.php?${params.toString()}`;

    try {
      const response = await this.fetchWithTimeout(url, signal);
      if (!response.ok) {
        throw new Error(`Archive.org search failed with HTTP ${response.status}`);
      }

      const json: ArchiveOrgSearchResponse = await response.json();
      const docs = json?.response?.docs || [];
      const providerId = collectionFilter === 'musopen' ? 'musopen' : 'internet_archive';
      return docs.map(doc => this.normalizeSearchDoc(doc, providerId));
    } catch (err: any) {
      if (err.name === 'AbortError') throw err;
      throw new Error(`Archive.org search error: ${err.message}`);
    }
  }

  private normalizeSearchDoc(doc: ArchiveOrgDocDto, providerId: string): Track {
    const id = doc.identifier || '';
    let artist = 'Internet Archive';
    if (Array.isArray(doc.creator)) {
      artist = doc.creator.join(', ') || artist;
    } else if (doc.creator) {
      artist = String(doc.creator);
    }

    let durationMs = 0;
    if (doc.duration) {
      const parsed = parseFloat(String(doc.duration));
      if (!isNaN(parsed) && parsed > 0) {
        durationMs = Math.round(parsed * 1000);
      }
    }

    const artworkUrl = `${this.baseUrl}/services/img/${encodeURIComponent(id)}`;

    return {
      id: `${providerId}:${id}`,
      title: doc.title || id || 'Untitled Audio',
      artist,
      album: doc.album || (providerId === 'musopen' ? 'Musopen Classical Collection' : 'Archive.org Audio'),
      durationMs,
      artworkUrl,
      provider: providerId,
      providerTrackId: id,
      playbackType: 'full',
      streamUri: undefined, // Volatile stream URL resolved lazily on demand
      capabilities: ['SEARCH', 'METADATA', 'STREAM']
    };
  }

  private mapMetadataToTrack(identifier: string, meta: ArchiveOrgMetadataResponse, providerId: string): Track | null {
    const metadata = meta.metadata || {};
    const files = meta.files || [];

    // Find best playable audio file
    const audioFile = this.selectBestAudioFile(files);
    if (!audioFile) {
      return null;
    }

    const streamUri = `${this.baseUrl}/download/${encodeURIComponent(identifier)}/${encodeURIComponent(audioFile.name)}`;
    const title = audioFile.title || metadata.title || identifier;
    let artist = 'Internet Archive';
    if (audioFile.creator) {
      artist = audioFile.creator;
    } else if (Array.isArray(metadata.creator)) {
      artist = metadata.creator.join(', ');
    } else if (metadata.creator) {
      artist = String(metadata.creator);
    }

    let durationMs = 0;
    const durRaw = audioFile.length || metadata.description;
    if (durRaw) {
      const sec = parseFloat(String(durRaw));
      if (!isNaN(sec) && sec > 0) durationMs = Math.round(sec * 1000);
    }

    const artworkUrl = `${this.baseUrl}/services/img/${encodeURIComponent(identifier)}`;

    return {
      id: `${providerId}:${identifier}`,
      title,
      artist,
      album: audioFile.album || metadata.album || (providerId === 'musopen' ? 'Musopen Classical' : 'Internet Archive'),
      durationMs,
      artworkUrl,
      provider: providerId,
      providerTrackId: identifier,
      playbackType: 'full',
      streamUri,
      capabilities: ['SEARCH', 'METADATA', 'STREAM']
    };
  }

  private selectBestAudioFile(files: any[]): any | null {
    if (!Array.isArray(files) || files.length === 0) return null;

    // Prioritize MP3 (VBR MP3, 128Kbps MP3, MP3) then Ogg, then other formats
    const isPlayableFormat = (f: any) => {
      const name = String(f.name || '').toLowerCase();
      const format = String(f.format || '').toLowerCase();
      return (
        name.endsWith('.mp3') ||
        name.endsWith('.m4a') ||
        name.endsWith('.ogg') ||
        name.endsWith('.wav') ||
        format.includes('mp3') ||
        format.includes('vorbis') ||
        format.includes('audio')
      );
    };

    const playable = files.filter(isPlayableFormat);
    if (playable.length === 0) return null;

    // Sort preference: VBR MP3 > 128Kbps MP3 > .mp3 > others
    const score = (f: any) => {
      const format = String(f.format || '').toLowerCase();
      const name = String(f.name || '').toLowerCase();
      if (format.includes('vbr mp3')) return 100;
      if (format.includes('128kbps mp3')) return 90;
      if (format.includes('mp3') || name.endsWith('.mp3')) return 80;
      if (name.endsWith('.m4a')) return 70;
      if (name.endsWith('.ogg')) return 60;
      return 10;
    };

    playable.sort((a, b) => score(b) - score(a));
    return playable[0];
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
