import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { PlaybackController } from '../services/player/PlaybackController';
import { ProviderService } from '../services/api/ProviderService';
import {
  evaluateProviderFreshness,
  isResolverIdentityValid,
  mergeResolvedTrackStream
} from '../services/player/ProviderFreshnessPolicy';
import { Track } from '../types';

class MockAudioElement {
  public src = '';
  public crossOrigin: string | null = null;
  public currentTime = 0;
  public duration = 180;
  public volume = 1;
  public muted = false;
  public paused = true;
  public ended = false;
  public readyState = 4;
  public error: any = null;

  private listeners: Record<string, Function[]> = {};

  addEventListener(event: string, cb: Function) {
    if (!this.listeners[event]) this.listeners[event] = [];
    this.listeners[event].push(cb);
  }

  removeEventListener(event: string, cb: Function) {
    if (this.listeners[event]) {
      this.listeners[event] = this.listeners[event].filter(l => l !== cb);
    }
  }

  dispatchEvent(event: string) {
    this.listeners[event]?.forEach(cb => cb());
  }

  load() {
    this.dispatchEvent('loadedmetadata');
    this.dispatchEvent('canplay');
  }

  async play() {
    this.paused = false;
    this.dispatchEvent('play');
    this.dispatchEvent('playing');
  }

  pause() {
    this.paused = true;
    this.dispatchEvent('pause');
  }
}

describe('ProviderFreshnessPolicy Unit Suite', () => {
  it('classifies JioSaavn, KuGou, and NetEase as refresh_required even with existing streamUri due to ephemeral signed tokens', () => {
    const jio: Track = { id: 'jio:1', title: 'T', artist: 'A', album: 'Al', durationMs: 1000, provider: 'jiosaavn', streamUri: 'https://aac.saavncdn.com/1.mp4' };
    const kugou: Track = { id: 'kugou:2', title: 'T', artist: 'A', album: 'Al', durationMs: 1000, provider: 'kugou', streamUri: 'https://fs.open.kugou.com/2.mp3' };
    const netease: Track = { id: 'netease:3', title: 'T', artist: 'A', album: 'Al', durationMs: 1000, provider: 'netease', streamUri: 'https://m701.music.126.net/3.mp3' };

    expect(evaluateProviderFreshness(jio).category).toBe('refresh_required');
    expect(evaluateProviderFreshness(kugou).category).toBe('refresh_required');
    expect(evaluateProviderFreshness(netease).category).toBe('refresh_required');
  });

  it('classifies Jamendo and Audius with existing streamUri as stable_direct, and without streamUri as refresh_required', () => {
    const jamendoDirect: Track = { id: 'jamendo:4', title: 'T', artist: 'A', album: 'Al', durationMs: 1000, provider: 'jamendo', streamUri: 'https://prod-1.storage.jamendo.com/4.mp3' };
    const jamendoMissing: Track = { id: 'jamendo:4', title: 'T', artist: 'A', album: 'Al', durationMs: 1000, provider: 'jamendo' };
    const audiusDirect: Track = { id: 'audius:5', title: 'T', artist: 'A', album: 'Al', durationMs: 1000, provider: 'audius', streamUri: 'https://discoveryprovider.audius.co/v1/tracks/5/stream' };
    const audiusMissing: Track = { id: 'audius:5', title: 'T', artist: 'A', album: 'Al', durationMs: 1000, provider: 'audius' };

    expect(evaluateProviderFreshness(jamendoDirect).category).toBe('stable_direct');
    expect(evaluateProviderFreshness(jamendoMissing).category).toBe('refresh_required');
    expect(evaluateProviderFreshness(audiusDirect).category).toBe('stable_direct');
    expect(evaluateProviderFreshness(audiusMissing).category).toBe('refresh_required');
  });

  it('classifies Archive.org with direct download URL as stable_direct, and without streamUri as refresh_required', () => {
    const archiveWithUrl: Track = {
      id: 'archiveorg:rec1',
      title: 'History',
      artist: 'Archive',
      album: 'Oldies',
      durationMs: 50000,
      provider: 'archiveorg',
      streamUri: 'https://archive.org/download/rec1/file.mp3'
    };
    const archiveWithoutUrl: Track = {
      id: 'archiveorg:rec2',
      title: 'History 2',
      artist: 'Archive',
      album: 'Oldies',
      durationMs: 50000,
      provider: 'archiveorg'
    };

    expect(evaluateProviderFreshness(archiveWithUrl).category).toBe('stable_direct');
    expect(evaluateProviderFreshness(archiveWithoutUrl).category).toBe('refresh_required');
  });

  it('classifies iTunes as preview_only', () => {
    const itunes: Track = {
      id: 'itunes:pop1',
      title: 'Hit',
      artist: 'Artist',
      album: 'Album',
      durationMs: 30000,
      provider: 'itunes',
      playbackType: 'preview',
      previewUrl: 'https://audio-ssl.itunes.apple.com/preview.m4a'
    };
    expect(evaluateProviderFreshness(itunes).category).toBe('preview_only');
  });

  it('classifies local and direct audio URIs as stable_direct', () => {
    const localTrack: Track = {
      id: 'local:song1',
      title: 'Local',
      artist: 'Me',
      album: 'My Album',
      durationMs: 60000,
      provider: 'local',
      streamUri: 'blob:http://localhost/uuid-1234'
    };
    expect(evaluateProviderFreshness(localTrack).category).toBe('stable_direct');
  });
});

describe('Resolver Identity Validation Suite', () => {
  const reqTrack: Track = {
    id: 'jiosaavn:song-100',
    title: 'Original Title',
    artist: 'Original Artist',
    album: 'Original Album',
    durationMs: 240000,
    provider: 'jiosaavn',
    providerTrackId: 'song-100'
  };

  it('1. accepts correct provider and correct providerTrackId', () => {
    const resolved: Track = {
      id: 'jiosaavn:song-100',
      title: 'Upstream Formatted Title',
      artist: 'Upstream Formatted Artist',
      album: 'Upstream Album',
      durationMs: 241000,
      provider: 'jiosaavn',
      providerTrackId: 'song-100',
      streamUri: 'https://aac.saavncdn.com/stream-100.mp4'
    };
    expect(isResolverIdentityValid(reqTrack, resolved)).toBe(true);
  });

  it('2. rejects wrong provider with matching providerTrackId', () => {
    const resolved: Track = {
      id: 'kugou:song-100',
      title: 'Unrelated KuGou Song',
      artist: 'KuGou Artist',
      album: 'KuGou Album',
      durationMs: 200000,
      provider: 'kugou',
      providerTrackId: 'song-100',
      streamUri: 'https://fs.open.kugou.com/stream-100.mp3'
    };
    expect(isResolverIdentityValid(reqTrack, resolved)).toBe(false);
  });

  it('3. rejects correct provider but wrong providerTrackId', () => {
    const resolved: Track = {
      id: 'jiosaavn:song-999',
      title: 'Different JioSaavn Song',
      artist: 'Artist',
      album: 'Album',
      durationMs: 180000,
      provider: 'jiosaavn',
      providerTrackId: 'song-999',
      streamUri: 'https://aac.saavncdn.com/stream-999.mp4'
    };
    expect(isResolverIdentityValid(reqTrack, resolved)).toBe(false);
  });

  it('4. rejects missing identity (no id and no providerTrackId)', () => {
    const resolved = {
      title: 'No Identity Song',
      streamUri: 'https://aac.saavncdn.com/unknown.mp4'
    } as any;
    expect(isResolverIdentityValid(reqTrack, resolved)).toBe(false);
  });

  it('5. rejects resolver returning a different track ID', () => {
    const resolved: Track = {
      id: 'jiosaavn:completely-different-id',
      title: 'Mismatch',
      artist: 'Artist',
      album: 'Album',
      durationMs: 200000,
      provider: 'jiosaavn',
      providerTrackId: 'different-id',
      streamUri: 'https://aac.saavncdn.com/diff.mp4'
    };
    expect(isResolverIdentityValid(reqTrack, resolved)).toBe(false);
  });

  describe('Strict Provider Identity Validation Regressions', () => {
    it('rejects matching ID but missing resolved provider', () => {
      const resolved: Track = {
        id: 'jiosaavn:song-100',
        title: 'Missing Provider Song',
        artist: 'Artist',
        album: 'Album',
        durationMs: 240000,
        provider: undefined as any,
        streamUri: 'https://aac.saavncdn.com/stream-100.mp4'
      };
      expect(isResolverIdentityValid(reqTrack, resolved)).toBe(false);
    });

    it('rejects matching providerTrackId but missing resolved provider', () => {
      const resolved: Track = {
        id: 'diff:song-100',
        title: 'Matching ProviderTrackId',
        artist: 'Artist',
        album: 'Album',
        durationMs: 240000,
        provider: undefined as any,
        providerTrackId: 'song-100',
        streamUri: 'https://aac.saavncdn.com/stream-100.mp4'
      };
      expect(isResolverIdentityValid(reqTrack, resolved)).toBe(false);
    });

    it('accepts correct provider and matching identity', () => {
      const resolved: Track = {
        id: 'jiosaavn:song-100',
        title: 'Authentic Resolution',
        artist: 'Artist',
        album: 'Album',
        durationMs: 240000,
        provider: 'jiosaavn',
        providerTrackId: 'song-100',
        streamUri: 'https://aac.saavncdn.com/stream-100.mp4'
      };
      expect(isResolverIdentityValid(reqTrack, resolved)).toBe(true);
    });

    it('rejects different provider despite matching track identity', () => {
      const resolved: Track = {
        id: 'kugou:song-100',
        title: 'Cross Provider Song',
        artist: 'Artist',
        album: 'Album',
        durationMs: 240000,
        provider: 'kugou',
        providerTrackId: 'song-100',
        streamUri: 'https://fs.open.kugou.com/stream-100.mp3'
      };
      expect(isResolverIdentityValid(reqTrack, resolved)).toBe(false);
    });
  });

  it('6. mergeResolvedTrackStream preserves original selected track metadata and identity', () => {
    const resolved: Track = {
      id: 'jiosaavn:song-100',
      title: 'Modified Upstream Title [From Album Special Edition]',
      artist: 'Artist Extra Feat',
      album: 'Special Edition Album',
      durationMs: 242000,
      artworkUrl: 'https://aac.saavncdn.com/artwork-highres.jpg',
      provider: 'jiosaavn',
      providerTrackId: 'song-100',
      streamUri: 'https://aac.saavncdn.com/stream-100.mp4'
    };

    const merged = mergeResolvedTrackStream(reqTrack, resolved);

    // Identity and user-facing title/artist/album are preserved from reqTrack
    expect(merged.id).toBe('jiosaavn:song-100');
    expect(merged.provider).toBe('jiosaavn');
    expect(merged.providerTrackId).toBe('song-100');
    expect(merged.title).toBe('Original Title');
    expect(merged.artist).toBe('Original Artist');
    expect(merged.album).toBe('Original Album');

    // Fresh transport and updated duration/artwork are adopted
    expect(merged.streamUri).toBe('https://aac.saavncdn.com/stream-100.mp4');
    expect(merged.durationMs).toBe(242000);
    expect(merged.artworkUrl).toBe('https://aac.saavncdn.com/artwork-highres.jpg');
    expect(merged.playbackType).toBe('full');
  });
});

describe('PlaybackController Provider Freshness Integration Suite', () => {
  let mockAudio: MockAudioElement;

  beforeEach(() => {
    mockAudio = new MockAudioElement();
    const MockAudioConstructor = vi.fn(function () {
      return mockAudio;
    });
    vi.stubGlobal('Audio', MockAudioConstructor);
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it('forces fresh resolution for JioSaavn, KuGou, and NetEase even if track has incoming streamUri', async () => {
    const tracks: Track[] = [
      { id: 'jiosaavn:1', title: 'T1', artist: 'A', album: 'Al', durationMs: 1000, provider: 'jiosaavn', providerTrackId: '1', streamUri: 'https://aac.saavncdn.com/stale1.mp4' },
      { id: 'kugou:2', title: 'T2', artist: 'A', album: 'Al', durationMs: 1000, provider: 'kugou', providerTrackId: '2', streamUri: 'https://kugou.com/stale2.mp3' },
      { id: 'netease:3', title: 'T3', artist: 'A', album: 'Al', durationMs: 1000, provider: 'netease', providerTrackId: '3', streamUri: 'https://163.com/stale3.mp3' }
    ];

    for (const t of tracks) {
      const resolver = vi.fn().mockImplementation((track: Track) => {
        return Promise.resolve({
          ...track,
          streamUri: `https://fresh.stream/${track.id}.mp4`
        });
      });

      const controller = new PlaybackController([t], 0, resolver);
      await controller.playTrack(t);
      // Fresh resolution must be called for each dynamic provider track
      expect(resolver).toHaveBeenCalledWith(expect.objectContaining({ id: t.id }));
      expect(mockAudio.src).toBe(`https://fresh.stream/${t.id}.mp4`);
      controller.destroy();
    }
  });

  it('plays Jamendo and Audius directly if streamUri exists, but resolves when streamUri is missing', async () => {
    const jamendoWithUrl: Track = { id: 'jamendo:4', title: 'T4', artist: 'A', album: 'Al', durationMs: 1000, provider: 'jamendo', providerTrackId: '4', streamUri: 'https://prod-1.storage.jamendo.com/direct4.mp3' };
    const jamendoNoUrl: Track = { id: 'jamendo:4', title: 'T4', artist: 'A', album: 'Al', durationMs: 1000, provider: 'jamendo', providerTrackId: '4' };

    const resolver = vi.fn().mockImplementation((track: Track) => {
      return Promise.resolve({
        ...track,
        streamUri: 'https://prod-1.storage.jamendo.com/fresh4.mp3'
      });
    });

    // 1. With URL -> direct play
    const c1 = new PlaybackController([jamendoWithUrl], 0, resolver);
    await c1.playTrack(jamendoWithUrl);
    expect(resolver).not.toHaveBeenCalled();
    expect(mockAudio.src).toBe('https://prod-1.storage.jamendo.com/direct4.mp3');
    c1.destroy();

    // 2. Without URL -> dynamic resolution invoked
    const c2 = new PlaybackController([jamendoNoUrl], 0, resolver);
    await c2.playTrack(jamendoNoUrl);
    expect(resolver).toHaveBeenCalledWith(expect.objectContaining({ id: 'jamendo:4' }));
    expect(mockAudio.src).toBe('https://prod-1.storage.jamendo.com/fresh4.mp3');
    c2.destroy();
  });

  it('stable direct stream track (Archive.org) plays directly without invoking resolver', async () => {
    const archiveTrack: Track = {
      id: 'archiveorg:audio-record-55',
      title: 'Historical Broadcast',
      artist: 'Archive Artist',
      album: 'Archive Collection',
      durationMs: 300000,
      provider: 'archiveorg',
      providerTrackId: 'audio-record-55',
      streamUri: 'https://archive.org/download/audio-record-55/audio.mp3'
    };

    const resolver = vi.fn();
    const controller = new PlaybackController([archiveTrack], 0, resolver);
    await controller.play();

    expect(resolver).not.toHaveBeenCalled();
    expect(mockAudio.src).toBe('https://archive.org/download/audio-record-55/audio.mp3');

    controller.destroy();
  });

  it('preview-only track plays previewUrl directly with preview playbackType', async () => {
    const itunesPreviewTrack: Track = {
      id: 'itunes:98765',
      title: 'Preview Pop',
      artist: 'Pop Star',
      album: 'Pop Hits',
      durationMs: 30000,
      provider: 'itunes',
      playbackType: 'preview',
      previewUrl: 'https://audio-ssl.itunes.apple.com/preview-98765.m4a'
    };

    const resolver = vi.fn();
    const controller = new PlaybackController([itunesPreviewTrack], 0, resolver);
    await controller.play();

    expect(resolver).not.toHaveBeenCalled();
    expect(mockAudio.src).toBe('https://audio-ssl.itunes.apple.com/preview-98765.m4a');
    expect(controller.getState().playbackType).toBe('preview');

    controller.destroy();
  });

  it('caches resolved stream so second playback within TTL avoids re-resolving', async () => {
    const track: Track = {
      id: 'jiosaavn:cache-test-1',
      title: 'Cache Song',
      artist: 'Artist',
      album: 'Album',
      durationMs: 190000,
      provider: 'jiosaavn',
      providerTrackId: 'cache-test-1'
    };

    const resolver = vi.fn().mockResolvedValue({
      ...track,
      streamUri: 'https://aac.saavncdn.com/cached-stream.mp4'
    });

    const controller = new PlaybackController([track], 0, resolver);

    await controller.playTrack(track);
    expect(resolver).toHaveBeenCalledTimes(1);

    resolver.mockClear();
    await controller.playTrack(track);
    expect(resolver).not.toHaveBeenCalled();
    expect(mockAudio.src).toBe('https://aac.saavncdn.com/cached-stream.mp4');

    controller.destroy();
  });

  it('rejects mismatched track identity from buggy or malicious resolver', async () => {
    const originalTrack: Track = {
      id: 'jiosaavn:song-A',
      title: 'Song Alpha',
      artist: 'Artist Alpha',
      album: 'Album Alpha',
      durationMs: 200000,
      provider: 'jiosaavn',
      providerTrackId: 'song-A'
    };

    const resolver = vi.fn().mockResolvedValue({
      id: 'jiosaavn:unrelated-song-Z',
      title: 'Completely Wrong Song',
      artist: 'Wrong Artist',
      album: 'Wrong Album',
      durationMs: 120000,
      provider: 'jiosaavn',
      providerTrackId: 'unrelated-song-Z',
      streamUri: 'https://aac.saavncdn.com/wrong-audio.mp4'
    });

    const controller = new PlaybackController([originalTrack], 0, resolver);
    await controller.playTrack(originalTrack);

    expect(controller.getState().error).toContain('No audio stream available');
    expect(controller.getState().currentTrack?.id).toBe('jiosaavn:song-A');

    controller.destroy();
  });

  it('ProviderService prevents cross-provider substitution when primary resolution fails', async () => {
    const mockBackendClient: any = {
      getTrack: vi.fn().mockRejectedValue(new Error('Upstream JioSaavn 404'))
    };

    const providerService = new ProviderService(mockBackendClient);
    const searchAllSpy = vi.spyOn(providerService, 'searchAll');

    const failingJioTrack: Track = {
      id: 'jiosaavn:nonexistent',
      title: 'Nonexistent Song',
      artist: 'Nonexistent Artist',
      album: 'Nonexistent Album',
      durationMs: 180000,
      provider: 'jiosaavn',
      providerTrackId: 'nonexistent'
    };

    const resolved = await providerService.resolveTrackStream(failingJioTrack);

    expect(resolved).toBeNull();
    expect(mockBackendClient.getTrack).toHaveBeenCalledWith('jiosaavn', 'nonexistent', undefined);
    expect(searchAllSpy).not.toHaveBeenCalled();
  });
});
