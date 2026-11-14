import crypto from 'crypto';
import { BaseMusicProvider } from './BaseMusicProvider';
import { ProviderCapability, ProviderTrack } from '../types';
import { cleanHtmlText } from '../utils/htmlEntities';

export class NetEaseProvider implements BaseMusicProvider {
  readonly providerId = 'netease';
  readonly providerName = 'NetEase Cloud Music';
  readonly supportedCapabilities: ProviderCapability[] = ['SEARCH', 'METADATA', 'STREAM'];

  private readonly eapiKey = Buffer.from('e82ckenh8dichen8', 'utf8');
  private readonly searchApiUrl = 'https://music.163.com/api/search/get/web';
  private readonly songDetailApiUrl = 'https://music.163.com/api/song/detail';
  private readonly eapiPlayerUrl = 'https://interface3.music.163.com/eapi/song/enhance/player/url/v1';

  private readonly userAgent =
    'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36';

  /**
   * Search NetEase catalog.
   */
  async search(query: string, limit: number = 20): Promise<ProviderTrack[]> {
    const trimmed = query.trim();
    if (!trimmed) return [];

    const boundedLimit = Math.max(1, Math.min(limit, 50));
    const formData = new URLSearchParams({
      s: trimmed,
      type: '1',
      offset: '0',
      limit: String(boundedLimit)
    });

    try {
      const response = await fetch(this.searchApiUrl, {
        method: 'POST',
        headers: {
          'User-Agent': this.userAgent,
          'Content-Type': 'application/x-www-form-urlencoded',
          'Referer': 'https://music.163.com',
          'Cookie': 'appver=1.5.0.75771;'
        },
        body: formData.toString()
      });

      if (!response.ok) return [];

      const data = await response.json();
      const songs = data?.result?.songs;
      if (!Array.isArray(songs)) return [];

      return songs.map((s: any) => this.mapSearchSongToTrack(s)).filter(Boolean) as ProviderTrack[];
    } catch (err: any) {
      console.error(`[NetEaseProvider] Search error: ${err.message}`);
      return [];
    }
  }

  /**
   * Fetch song detail and resolve stream URL via EAPI player endpoint.
   */
  async getTrack(trackId: string): Promise<ProviderTrack | null> {
    const trimmed = trackId.trim();
    if (!trimmed) return null;

    try {
      // 1. Fetch metadata from song detail endpoint
      const detailUrl = `${this.songDetailApiUrl}?id=${encodeURIComponent(trimmed)}&ids=[${encodeURIComponent(trimmed)}]`;
      const detailResp = await fetch(detailUrl, {
        headers: {
          'User-Agent': this.userAgent,
          'Referer': 'https://music.163.com'
        }
      });

      if (!detailResp.ok) return null;

      const detailData = await detailResp.json();
      const song = detailData?.songs?.[0];
      if (!song) return null;

      const title = cleanHtmlText(song.name || 'Unknown Title');
      const artist = Array.isArray(song.artists)
        ? song.artists.map((a: any) => cleanHtmlText(a.name)).filter(Boolean).join(', ') || 'Unknown Artist'
        : 'Unknown Artist';
      const album = cleanHtmlText(song.album?.name || '');
      const durationMs = song.duration || 0;
      const rawPic = song.album?.picUrl;
      const artworkUrl = rawPic ? `${rawPic.split('?')[0]}?param=500y500` : '';

      // 2. Resolve audio stream URL using encrypted EAPI player endpoint
      const streamUri = await this.resolveStream(trimmed);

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
      console.error(`[NetEaseProvider] getTrack error: ${err.message}`);
      return null;
    }
  }

  /**
   * Resolve audio stream URL via encrypted NetEase EAPI player endpoint.
   */
  async resolveStream(trackId: string): Promise<string | null> {
    const trimmed = trackId.trim();
    if (!trimmed) return null;

    try {
      const eapiPath = '/api/song/enhance/player/url/v1';
      const payload = JSON.stringify({
        ids: `[${trimmed}]`,
        level: 'standard',
        encodeType: 'mp3'
      });

      const params = this.buildEapiParams(eapiPath, payload);
      const postBody = new URLSearchParams({ params }).toString();

      const response = await fetch(this.eapiPlayerUrl, {
        method: 'POST',
        headers: {
          'User-Agent': this.userAgent,
          'Content-Type': 'application/x-www-form-urlencoded',
          'Referer': 'https://music.163.com',
          'Cookie': 'appver=8.9.70; os=android; channel=netease;'
        },
        body: postBody
      });

      if (!response.ok) return null;

      const buffer = Buffer.from(await response.arrayBuffer());
      const decryptedText = this.decryptEapiResponse(buffer);
      if (!decryptedText) return null;

      const json = JSON.parse(decryptedText);
      const streamData = json?.data?.[0];
      const url = streamData?.url;

      if (!url) return null;
      return url.startsWith('http://') ? url.replace('http://', 'https://') : url;
    } catch (err: any) {
      console.warn(`[NetEaseProvider] resolveStream failed for id ${trimmed}: ${err.message}`);
      return null;
    }
  }

  private mapSearchSongToTrack(s: any): ProviderTrack | null {
    const id = s?.id ? String(s.id) : null;
    if (!id) return null;

    const title = cleanHtmlText(s.name || 'Unknown Title');
    const artist = Array.isArray(s.artists)
      ? s.artists.map((a: any) => cleanHtmlText(a.name)).filter(Boolean).join(', ') || 'Unknown Artist'
      : 'Unknown Artist';
    const album = cleanHtmlText(s.album?.name || '');
    const durationMs = s.duration || 0;
    const rawPic = s.album?.picUrl;
    const artworkUrl = rawPic ? `${rawPic.split('?')[0]}?param=500y500` : '';

    return {
      providerId: this.providerId,
      providerTrackId: id,
      title,
      artist,
      album,
      durationMs,
      artworkUrl,
      streamUri: null,
      capabilities: ['SEARCH', 'METADATA', 'STREAM']
    };
  }

  /**
   * AES-128-ECB encryption and MD5 signature for NetEase EAPI requests.
   */
  private buildEapiParams(path: string, payloadJson: string): string {
    const message = `nobody${path}use${payloadJson}md5forencrypt`;
    const digest = crypto.createHash('md5').update(message, 'utf8').digest('hex');
    const dataStr = `${path}-36cd479b6b5-${payloadJson}-36cd479b6b5-${digest}`;

    const cipher = crypto.createCipheriv('aes-128-ecb', this.eapiKey, null);
    const encrypted = Buffer.concat([cipher.update(dataStr, 'utf8'), cipher.final()]);
    return encrypted.toString('hex').toUpperCase();
  }

  /**
   * Decrypts EAPI response buffer using AES-128-ECB.
   */
  private decryptEapiResponse(buffer: Buffer): string {
    if (buffer.length === 0) return '';
    // If response is already plaintext JSON, return directly
    const firstChar = buffer[0];
    if (firstChar === 0x7b /* '{' */ || firstChar === 0x5b /* '[' */) {
      return buffer.toString('utf8');
    }

    try {
      const decipher = crypto.createDecipheriv('aes-128-ecb', this.eapiKey, null);
      const decrypted = Buffer.concat([decipher.update(buffer), decipher.final()]);
      return decrypted.toString('utf8');
    } catch {
      return buffer.toString('utf8');
    }
  }
}
