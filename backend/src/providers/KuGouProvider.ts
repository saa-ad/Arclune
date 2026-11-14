import { BaseMusicProvider } from './BaseMusicProvider';
import { ProviderCapability, ProviderTrack } from '../types';
import { cleanHtmlText } from '../utils/htmlEntities';

export class KuGouProvider implements BaseMusicProvider {
  readonly providerId = 'kugou';
  readonly providerName = 'KuGou Music';
  readonly supportedCapabilities: ProviderCapability[] = ['SEARCH', 'METADATA', 'STREAM'];

  private readonly searchApiUrl = 'https://mobileservice.kugou.com/api/v3/search/song';
  private readonly searchFallbackUrl = 'http://mobilecdn.kugou.com/api/v3/search/song';
  private readonly songInfoApiUrl = 'https://m.kugou.com/app/i/getSongInfo.php';
  private readonly songInfoFallbackUrl = 'http://m.kugou.com/app/i/getSongInfo.php';

  private readonly userAgent =
    'Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36';

  /**
   * Search KuGou music catalog.
   */
  async search(query: string, limit: number = 20): Promise<ProviderTrack[]> {
    const trimmed = query.trim();
    if (!trimmed) return [];

    const boundedLimit = Math.max(1, Math.min(limit, 50));
    const encoded = encodeURIComponent(trimmed);
    const primaryUrl = `${this.searchApiUrl}?format=json&keyword=${encoded}&page=1&pagesize=${boundedLimit}&showtype=1`;

    let body = await this.executeGet(primaryUrl);
    if (!body && this.searchFallbackUrl) {
      body = await this.executeGet(
        `${this.searchFallbackUrl}?format=json&keyword=${encoded}&page=1&pagesize=${boundedLimit}&showtype=1`
      );
    }

    if (!body) return [];

    try {
      const data = JSON.parse(body);
      const infoList = data?.data?.info;
      if (!Array.isArray(infoList)) return [];

      return infoList.map((item: any) => this.mapSearchItemToTrack(item)).filter(Boolean) as ProviderTrack[];
    } catch (err: any) {
      console.error(`[KuGouProvider] Search parse error: ${err.message}`);
      return [];
    }
  }

  /**
   * Fetch song info and resolve stream URI by KuGou track hash.
   */
  async getTrack(trackId: string): Promise<ProviderTrack | null> {
    const trimmed = trackId.trim();
    if (!trimmed) return null;

    const primaryUrl = `${this.songInfoApiUrl}?cmd=playInfo&hash=${trimmed}`;
    let body = await this.executeGet(primaryUrl);

    if (!body && this.songInfoFallbackUrl) {
      body = await this.executeGet(`${this.songInfoFallbackUrl}?cmd=playInfo&hash=${trimmed}`);
    }

    if (!body) return null;

    try {
      const data = JSON.parse(body);
      if (data?.errcode !== 0 && data?.errcode !== undefined && data?.status !== 1) {
        return null;
      }

      const title = cleanHtmlText(data.songName || data.fileName || data.audio_name || 'Unknown Title');
      const artist = cleanHtmlText(data.singerName || data.author_name || 'Unknown Artist');
      const album = cleanHtmlText(data.album_name || '');
      const durationSec = parseInt(data.timeLength || data.timelength || '0', 10) || 0;
      const durationMs = durationSec * 1000;

      const rawArtwork = data.album_img || data.imgUrl;
      const artworkUrl = this.formatArtworkUrl(rawArtwork);

      let streamUri = data.url ? this.upgradeToHttps(data.url) : null;
      if (!streamUri && Array.isArray(data.backup_url) && data.backup_url.length > 0) {
        streamUri = this.upgradeToHttps(data.backup_url[0]);
      }

      const capabilities: ProviderCapability[] = ['SEARCH', 'METADATA'];
      if (streamUri) capabilities.push('STREAM');

      return {
        providerId: this.providerId,
        providerTrackId: trimmed,
        title,
        artist,
        album,
        durationMs,
        artworkUrl,
        streamUri,
        capabilities
      };
    } catch (err: any) {
      console.error(`[KuGouProvider] getTrack error: ${err.message}`);
      return null;
    }
  }

  /**
   * Resolve highest-quality playable audio stream.
   */
  async resolveStream(trackId: string): Promise<string | null> {
    const track = await this.getTrack(trackId);
    return track?.streamUri || null;
  }

  private mapSearchItemToTrack(raw: any): ProviderTrack | null {
    const hash = raw?.hash?.trim() || raw?.['320hash']?.trim() || raw?.sqhash?.trim();
    if (!hash) return null;

    const songName = raw?.songname || raw?.filename || '';
    const singerName = raw?.singername || '';
    let title = cleanHtmlText(songName) || 'Unknown Title';
    let artist = cleanHtmlText(singerName) || 'Unknown Artist';

    if ((!artist || artist === 'Unknown Artist') && title.includes(' - ')) {
      const parts = title.split(' - ');
      artist = parts[0].trim();
      title = parts.slice(1).join(' - ').trim();
    }

    const album = cleanHtmlText(raw?.album_name || '');
    const durationSec = parseInt(raw?.duration || '0', 10) || 0;
    const durationMs = durationSec * 1000;

    const rawArtwork = raw?.trans_param?.union_cover;
    const artworkUrl = this.formatArtworkUrl(rawArtwork);

    return {
      providerId: this.providerId,
      providerTrackId: hash,
      title,
      artist,
      album,
      durationMs,
      artworkUrl,
      streamUri: null, // Volatile stream resolved on play via getTrack
      capabilities: ['SEARCH', 'METADATA', 'STREAM']
    };
  }

  private formatArtworkUrl(raw?: string): string {
    if (!raw) return '';
    const formatted = raw.replace('{size}', '400');
    return this.upgradeToHttps(formatted);
  }

  private upgradeToHttps(url: string): string {
    if (!url) return '';
    return url.startsWith('http://') ? url.replace('http://', 'https://') : url;
  }

  private async executeGet(url: string): Promise<string | null> {
    try {
      const res = await fetch(url, {
        headers: {
          'User-Agent': this.userAgent,
          'Accept': 'application/json, text/plain, */*'
        }
      });
      if (!res.ok) return null;
      return await res.text();
    } catch {
      return null;
    }
  }
}
