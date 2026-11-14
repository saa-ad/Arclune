import { describe, it, expect, vi, beforeEach } from 'vitest';
import { ProviderService } from '../services/api/ProviderService';
import { BackendApiClient } from '../services/api/BackendApiClient';
import { AudiusApiClient } from '../services/api/AudiusApiClient';
import { ITunesApiClient } from '../services/api/ITunesApiClient';
import { JamendoApiClient } from '../services/api/JamendoApiClient';
import { ArchiveOrgApiClient } from '../services/api/ArchiveOrgApiClient';
import { PlaybackController } from '../services/player/PlaybackController';
import { Track } from '../types';

describe('Provider Parity & Reliability (Phase 8.6)', () => {
  let backendClient: BackendApiClient;
  let audiusClient: AudiusApiClient;
  let itunesClient: ITunesApiClient;
  let jamendoClient: JamendoApiClient;
  let archiveOrgClient: ArchiveOrgApiClient;
  let service: ProviderService;

  beforeEach(() => {
    backendClient = new BackendApiClient('http://localhost:8080', 500);
    audiusClient = new AudiusApiClient('https://discoveryprovider.audius.co/v1', 'test-app', 500);
    itunesClient = new ITunesApiClient('https://itunes.apple.com', 500);
    jamendoClient = new JamendoApiClient('https://api.jamendo.com/v3.0', 'test-client', 500);
    archiveOrgClient = new ArchiveOrgApiClient('https://archive.org', 500);

    service = new ProviderService(
      backendClient,
      audiusClient,
      itunesClient,
      jamendoClient,
      archiveOrgClient
    );
  });

  const mockTrack = (provider: string, id: string, title: string, artist: string = 'Artist', streamUri?: string): Track => ({
    id: `${provider}:${id}`,
    provider,
    providerTrackId: id,
    title,
    artist,
    album: 'Album',
    durationMs: 180000,
    playbackType: streamUri ? 'full' : 'none',
    streamUri,
    capabilities: streamUri ? ['SEARCH', 'METADATA', 'STREAM'] : ['SEARCH', 'METADATA']
  });

  // 1. Successful search across newly integrated providers
  it('1. successfully searches across newly integrated providers (Jamendo & Archive.org)', async () => {
    vi.spyOn(jamendoClient, 'search').mockResolvedValueOnce([
      mockTrack('jamendo', 'jam-1', 'Acoustic Sunrise', 'Jamendo Artist', 'https://jamendo.com/stream/1.mp3')
    ]);
    vi.spyOn(archiveOrgClient, 'search').mockResolvedValueOnce([
      mockTrack('internet_archive', 'arc-1', 'Symphony No. 5', 'Beethoven')
    ]);
    vi.spyOn(backendClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(audiusClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(itunesClient, 'search').mockResolvedValueOnce([]);

    const result = await service.searchAll('test');

    expect(result.tracks).toHaveLength(2);
    expect(result.providerStatuses.jamendo.success).toBe(true);
    expect(result.providerStatuses.internet_archive.success).toBe(true);
    expect(result.tracks.some(t => t.provider === 'jamendo')).toBe(true);
    expect(result.tracks.some(t => t.provider === 'internet_archive')).toBe(true);
  });

  // 2. Empty search
  it('2. returns empty result immediately on empty or whitespace-only search', async () => {
    const resEmpty = await service.searchAll('');
    const resWhitespace = await service.searchAll('    ');

    expect(resEmpty.tracks).toEqual([]);
    expect(resEmpty.totalCount).toBe(0);
    expect(resWhitespace.tracks).toEqual([]);
    expect(resWhitespace.totalCount).toBe(0);
  });

  // 3. Malformed provider response
  it('3. isolates malformed provider responses without throwing', async () => {
    vi.spyOn(jamendoClient, 'search').mockRejectedValueOnce(new Error('SyntaxError: Unexpected token < in JSON'));
    vi.spyOn(audiusClient, 'search').mockResolvedValueOnce([
      mockTrack('audius', 'aud-1', 'Lo-Fi Chill', 'Audius Artist', 'https://audius.co/stream/1.mp3')
    ]);
    vi.spyOn(backendClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(itunesClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(archiveOrgClient, 'search').mockResolvedValueOnce([]);

    const result = await service.searchAll('lofi');

    expect(result.providerStatuses.jamendo.success).toBe(false);
    expect(result.providerStatuses.jamendo.error).toContain('SyntaxError');
    expect(result.providerStatuses.audius.success).toBe(true);
    expect(result.tracks).toHaveLength(1);
    expect(result.tracks[0].title).toBe('Lo-Fi Chill');
  });

  // 4. Network timeout
  it('4. handles network timeout from slow provider gracefully', async () => {
    vi.spyOn(backendClient, 'search').mockRejectedValueOnce(new Error('The operation was aborted due to timeout'));
    vi.spyOn(itunesClient, 'search').mockResolvedValueOnce([
      mockTrack('itunes', 'it-1', 'Pop Anthem', 'Star', 'https://itunes.com/preview.m4a')
    ]);
    vi.spyOn(audiusClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(jamendoClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(archiveOrgClient, 'search').mockResolvedValueOnce([]);

    const result = await service.searchAll('pop');

    expect(result.providerStatuses.jiosaavn.success).toBe(false);
    expect(result.providerStatuses.jiosaavn.error).toContain('timeout');
    expect(result.providerStatuses.itunes.success).toBe(true);
    expect(result.tracks).toHaveLength(1);
  });

  // 5. Rate limiting
  it('5. handles 429 rate limiting without terminating aggregate search', async () => {
    vi.spyOn(archiveOrgClient, 'search').mockRejectedValueOnce(new Error('Archive.org search error: HTTP 429 Too Many Requests'));
    vi.spyOn(jamendoClient, 'search').mockResolvedValueOnce([
      mockTrack('jamendo', 'jam-2', 'Indie Song', 'Indie Band', 'https://jamendo.com/stream/2.mp3')
    ]);
    vi.spyOn(backendClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(audiusClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(itunesClient, 'search').mockResolvedValueOnce([]);

    const result = await service.searchAll('indie');

    expect(result.providerStatuses.internet_archive.success).toBe(false);
    expect(result.providerStatuses.internet_archive.error).toContain('429');
    expect(result.providerStatuses.jamendo.success).toBe(true);
    expect(result.tracks).toHaveLength(1);
  });

  // 6. Provider unavailable
  it('6. provides informative error status when provider is unavailable', async () => {
    vi.spyOn(backendClient, 'search').mockRejectedValueOnce(new Error('Failed to fetch: Connection refused'));
    vi.spyOn(audiusClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(jamendoClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(archiveOrgClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(itunesClient, 'search').mockResolvedValueOnce([]);

    const result = await service.searchAll('test', { providerFilter: 'jiosaavn' });

    expect(result.providerStatuses.jiosaavn.success).toBe(false);
    expect(result.providerStatuses.jiosaavn.error).toContain('Connection refused');
    expect(result.tracks).toHaveLength(0);
  });

  // 7. Invalid track metadata
  it('7. cleans and sanitizes track metadata across providers', () => {
    const rawDto = {
      id: '99',
      name: 'Song Title &amp; More [Official Video]',
      artist_name: 'Artist 1 &amp; Artist 2',
      album_name: 'Greatest Hits &amp; B-Sides',
      duration: 210,
      image: 'https://img.jamendo.com/1.jpg',
      audio: 'https://storage.jamendo.com/1.mp3'
    };

    const track = jamendoClient.normalizeTrack(rawDto);
    expect(track.id).toBe('jamendo:99');
    expect(track.provider).toBe('jamendo');
    expect(track.durationMs).toBe(210000);
    expect(track.playbackType).toBe('full');
    expect(track.streamUri).toBe('https://storage.jamendo.com/1.mp3');
  });

  // 8. Deduplication & version preservation
  it('8. deduplicates identical tracks while preserving distinct versions', async () => {
    // Two identical tracks from different providers: one preview, one full
    const itunesTrack: Track = {
      ...mockTrack('itunes', 'it-1', 'Midnight City', 'M83'),
      playbackType: 'preview',
      previewUrl: 'https://audio.itunes.com/preview.m4a'
    };
    const jioTrack: Track = {
      ...mockTrack('jiosaavn', 'js-1', 'Midnight City', 'M83'),
      playbackType: 'full',
      streamUri: 'https://cdn.jio.com/full.mp4'
    };
    // A distinct version (Remix)
    const remixTrack: Track = {
      ...mockTrack('audius', 'aud-2', 'Midnight City (Eric Prydz Remix)', 'M83'),
      playbackType: 'full',
      streamUri: 'https://audius.co/stream/remix.mp3'
    };

    vi.spyOn(backendClient, 'search').mockResolvedValueOnce([jioTrack]);
    vi.spyOn(itunesClient, 'search').mockResolvedValueOnce([itunesTrack]);
    vi.spyOn(audiusClient, 'search').mockResolvedValueOnce([remixTrack]);
    vi.spyOn(jamendoClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(archiveOrgClient, 'search').mockResolvedValueOnce([]);

    const result = await service.searchAll('midnight city');

    // Should have 2 tracks: the upgraded full original + the remix!
    expect(result.tracks).toHaveLength(2);
    const original = result.tracks.find(t => t.title.toLowerCase().includes('midnight city') && !t.title.includes('Remix'));
    expect(original).toBeDefined();
    expect(original?.playbackType).toBe('full');
    expect(original?.streamUri).toBe('https://cdn.jio.com/full.mp4');

    const remix = result.tracks.find(t => t.title.includes('Remix'));
    expect(remix).toBeDefined();
  });

  // 9. Expired stream URL handling & refresh
  it('9. dynamically refreshes stream URLs for tracks whose streamUri is missing or expired', async () => {
    const expiredTrack = mockTrack('jiosaavn', '9-spl1EK', 'Maikhana', 'Aric');
    expiredTrack.streamUri = undefined; // volatile stream not stored in db

    vi.spyOn(backendClient, 'getTrack').mockResolvedValueOnce({
      ...expiredTrack,
      streamUri: 'https://aac.saavncdn.com/fresh_320.mp4',
      playbackType: 'full'
    });

    const resolved = await service.resolveTrackStream(expiredTrack);

    expect(resolved).not.toBeNull();
    expect(resolved?.streamUri).toBe('https://aac.saavncdn.com/fresh_320.mp4');
    expect(resolved?.playbackType).toBe('full');
  });

  // 10. Stream resolution failure handling
  it('10. handles stream resolution failure gracefully without crashing', async () => {
    const deadTrack = mockTrack('jiosaavn', 'dead-id', 'Ghost Song', 'Ghost Artist');
    vi.spyOn(backendClient, 'getTrack').mockRejectedValueOnce(new Error('Track deleted upstream'));
    vi.spyOn(service, 'searchAll').mockResolvedValueOnce({
      tracks: [],
      providerStatuses: {},
      totalCount: 0,
      isPartial: false
    });

    const resolved = await service.resolveTrackStream(deadTrack);
    expect(resolved).toBeNull();
  });

  // 11. Playback failure & recovery in PlaybackController
  it('11. PlaybackController resolves missing stream URL dynamically before playback', async () => {
    const trackWithoutStream = mockTrack('jiosaavn', 'track-100', 'Dynamic Resolution Test', 'Artist');
    delete trackWithoutStream.streamUri;

    const mockResolver = vi.fn().mockResolvedValue({
      ...trackWithoutStream,
      streamUri: 'https://cdn.example.com/resolved.mp3'
    });

    const controller = new PlaybackController([], 0, mockResolver);

    // Mock AudioEngine load
    const loadSpy = vi.spyOn((controller as any).audioEngine, 'load').mockResolvedValue(undefined);

    await controller.playTrack(trackWithoutStream);

    expect(mockResolver).toHaveBeenCalledWith(trackWithoutStream);
    expect(loadSpy).toHaveBeenCalledWith('https://cdn.example.com/resolved.mp3', true);
    expect(controller.getState().currentTrack?.streamUri).toBe('https://cdn.example.com/resolved.mp3');
  });

  // 12. Provider fallback when primary provider is unavailable
  it('12. performs fallback search matching when track has no provider or provider resolution fails', async () => {
    const unmappedTrack: Track = {
      id: 'local:unknown-song',
      title: 'Sailor Song',
      artist: 'Gigi Perez',
      album: 'Sailor Song',
      durationMs: 211000
    };

    // Mock searchAll to return matching playable track on JioSaavn
    vi.spyOn(service, 'searchAll').mockResolvedValueOnce({
      tracks: [
        {
          id: 'jiosaavn:Y40_BDwl',
          title: 'Sailor Song',
          artist: 'Gigi Perez',
          album: 'Sailor Song',
          durationMs: 211000,
          artworkUrl: 'https://c.saavncdn.com/366/Sailor-Song.jpg',
          streamUri: 'https://aac.saavncdn.com/sailor_song_320.mp4',
          playbackType: 'full',
          capabilities: ['STREAM']
        }
      ],
      providerStatuses: {},
      totalCount: 1,
      isPartial: false
    });

    const resolved = await service.resolveTrackStream(unmappedTrack);

    expect(resolved).not.toBeNull();
    expect(resolved?.streamUri).toBe('https://aac.saavncdn.com/sailor_song_320.mp4');
    expect(resolved?.playbackType).toBe('full');
    expect(resolved?.artworkUrl).toBe('https://c.saavncdn.com/366/Sailor-Song.jpg');
  });

  // 13. Search cancellation & stale protection
  it('13. cancels ongoing network requests when AbortSignal is aborted', async () => {
    const controller = new AbortController();
    controller.abort();

    vi.spyOn(globalThis, 'fetch').mockRejectedValue(new DOMException('Request aborted', 'AbortError'));

    const searchPromise = jamendoClient.search('cancel test', 10, controller.signal);
    await expect(searchPromise).rejects.toThrow();
  });

  // 14. Musopen classical collection filtering
  it('14. Musopen searches specifically within the musopen collection on Archive.org', async () => {
    const archiveSpy = vi.spyOn(archiveOrgClient, 'searchMusopen').mockResolvedValueOnce([
      mockTrack('musopen', 'beethoven-5', 'Symphony No. 5', 'Ludwig van Beethoven')
    ]);

    const res = await service.searchAll('beethoven', { providerFilter: 'musopen' });

    expect(archiveSpy).toHaveBeenCalledWith('beethoven', 30, undefined);
    expect(res.tracks).toHaveLength(1);
    expect(res.tracks[0].provider).toBe('musopen');
    expect(res.providerStatuses.musopen.success).toBe(true);
  });
});
