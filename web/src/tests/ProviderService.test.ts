import { describe, it, expect, vi, beforeEach } from 'vitest';
import { ProviderService } from '../services/api/ProviderService';
import { BackendApiClient } from '../services/api/BackendApiClient';
import { AudiusApiClient } from '../services/api/AudiusApiClient';
import { ITunesApiClient } from '../services/api/ITunesApiClient';
import { JamendoApiClient } from '../services/api/JamendoApiClient';
import { ArchiveOrgApiClient } from '../services/api/ArchiveOrgApiClient';
import { Track } from '../types';

describe('ProviderService', () => {
  let backendClient: BackendApiClient;
  let audiusClient: AudiusApiClient;
  let itunesClient: ITunesApiClient;
  let jamendoClient: JamendoApiClient;
  let archiveOrgClient: ArchiveOrgApiClient;
  let service: ProviderService;

  beforeEach(() => {
    backendClient = new BackendApiClient();
    audiusClient = new AudiusApiClient();
    itunesClient = new ITunesApiClient();
    jamendoClient = new JamendoApiClient();
    archiveOrgClient = new ArchiveOrgApiClient();
    service = new ProviderService(
      backendClient,
      audiusClient,
      itunesClient,
      jamendoClient,
      archiveOrgClient
    );
  });

  const mockTrack = (provider: string, id: string, title: string): Track => ({
    id: `${provider}:${id}`,
    provider,
    providerTrackId: id,
    title,
    artist: 'Test Artist',
    album: 'Test Album',
    durationMs: 180000,
    playbackType: 'full',
    capabilities: ['SEARCH', 'STREAM']
  });

  it('aggregates search results across all providers concurrently', async () => {
    vi.spyOn(backendClient, 'search').mockResolvedValueOnce([mockTrack('jiosaavn', 'j1', 'Song A')]);
    vi.spyOn(audiusClient, 'search').mockResolvedValueOnce([mockTrack('audius', 'a1', 'Song B')]);
    vi.spyOn(itunesClient, 'search').mockResolvedValueOnce([mockTrack('itunes', 'i1', 'Song C')]);
    vi.spyOn(jamendoClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(archiveOrgClient, 'search').mockResolvedValueOnce([]);

    const result = await service.searchAll('test');

    expect(result.tracks).toHaveLength(3);
    expect(result.totalCount).toBe(3);
    expect(result.isPartial).toBe(false);
    expect(result.providerStatuses.jiosaavn.success).toBe(true);
    expect(result.providerStatuses.audius.success).toBe(true);
    expect(result.providerStatuses.itunes.success).toBe(true);
  });

  it('isolates provider failures: when backend fails, other providers still succeed', async () => {
    // Backend rejects (e.g., backend service offline or connection refused)
    vi.spyOn(backendClient, 'search').mockRejectedValueOnce(new Error('Backend offline'));
    // Audius and iTunes succeed
    vi.spyOn(audiusClient, 'search').mockResolvedValueOnce([mockTrack('audius', 'a1', 'Song B')]);
    vi.spyOn(itunesClient, 'search').mockResolvedValueOnce([mockTrack('itunes', 'i1', 'Song C')]);
    vi.spyOn(jamendoClient, 'search').mockResolvedValueOnce([]);
    vi.spyOn(archiveOrgClient, 'search').mockResolvedValueOnce([]);

    const result = await service.searchAll('test');

    // Total tracks should still be 2 from the surviving providers!
    expect(result.tracks).toHaveLength(2);
    expect(result.isPartial).toBe(true);
    expect(result.providerStatuses.jiosaavn.success).toBe(false);
    expect(result.providerStatuses.jiosaavn.error).toBe('Backend offline');
    expect(result.providerStatuses.audius.success).toBe(true);
    expect(result.providerStatuses.itunes.success).toBe(true);
  });

  it('respects providerFilter option', async () => {
    const backendSpy = vi.spyOn(backendClient, 'search').mockResolvedValueOnce([]);
    const audiusSpy = vi.spyOn(audiusClient, 'search').mockResolvedValueOnce([mockTrack('audius', 'a1', 'Solo')]);
    const itunesSpy = vi.spyOn(itunesClient, 'search').mockResolvedValueOnce([]);

    const result = await service.searchAll('solo', { providerFilter: 'audius' });

    expect(audiusSpy).toHaveBeenCalled();
    expect(backendSpy).not.toHaveBeenCalled();
    expect(itunesSpy).not.toHaveBeenCalled();
    expect(result.tracks).toHaveLength(1);
    expect(result.providerStatuses.audius).toBeDefined();
    expect(result.providerStatuses.jiosaavn).toBeUndefined();
  });

  it('returns empty result immediately for blank queries', async () => {
    const result = await service.searchAll('   ');
    expect(result.tracks).toEqual([]);
    expect(result.totalCount).toBe(0);
  });
});
