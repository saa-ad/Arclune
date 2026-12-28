import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import { StreamCache } from '../services/player/StreamCache';
import { Track } from '../types';

describe('StreamCache Suite', () => {
  const baseTrack: Track = {
    id: 'jio:12345',
    title: 'Test Song',
    artist: 'Test Artist',
    album: 'Test Album',
    durationMs: 210000,
    provider: 'jiosaavn',
    streamUri: 'https://aac.saavncdn.com/123/stream.mp4'
  };

  beforeEach(() => {
    vi.useRealTimers();
  });

  it('1. successfully caches a full stream track and retrieves it', () => {
    const cache = new StreamCache();
    const success = cache.set(baseTrack, 1);
    expect(success).toBe(true);

    const cached = cache.get(baseTrack.id);
    expect(cached).not.toBeNull();
    expect(cached?.id).toBe(baseTrack.id);
    expect(cached?.streamUri).toBe(baseTrack.streamUri);
    expect(cached?.playbackType).toBe('full');
    expect(cached?.title).toBe('Test Song');
    expect(cached?.artist).toBe('Test Artist');
  });

  it('2. cache hit within TTL returns cached track', () => {
    vi.useFakeTimers();
    const cache = new StreamCache(10 * 60 * 1000); // 10 minutes

    cache.set(baseTrack, 1);

    // Advance 5 minutes
    vi.advanceTimersByTime(5 * 60 * 1000);

    const cached = cache.get(baseTrack.id);
    expect(cached).not.toBeNull();
    expect(cached?.streamUri).toBe(baseTrack.streamUri);
    vi.useRealTimers();
  });

  it('3. cache expires after TTL exceeds window', () => {
    vi.useFakeTimers();
    const cache = new StreamCache(10 * 60 * 1000); // 10 minutes

    cache.set(baseTrack, 1);

    // Advance 10 minutes + 1 second
    vi.advanceTimersByTime(10 * 60 * 1000 + 1000);

    const cached = cache.get(baseTrack.id);
    expect(cached).toBeNull();
    expect(cache.has(baseTrack.id)).toBe(false);
    vi.useRealTimers();
  });

  it('4. strictly enforces LRU capacity and evicts least recently used entry', () => {
    const cache = new StreamCache(60000, 3); // Max capacity 3

    const track1: Track = { ...baseTrack, id: 't1', streamUri: 'https://stream1.mp3' };
    const track2: Track = { ...baseTrack, id: 't2', streamUri: 'https://stream2.mp3' };
    const track3: Track = { ...baseTrack, id: 't3', streamUri: 'https://stream3.mp3' };
    const track4: Track = { ...baseTrack, id: 't4', streamUri: 'https://stream4.mp3' };

    cache.set(track1, 1);
    cache.set(track2, 2);
    cache.set(track3, 3);

    expect(cache.size()).toBe(3);

    // Add 4th track: oldest track (track1) should be evicted
    cache.set(track4, 4);

    expect(cache.get('t1')).toBeNull();
    expect(cache.get('t2')).not.toBeNull();
    expect(cache.get('t3')).not.toBeNull();
    expect(cache.get('t4')).not.toBeNull();
  });

  it('5. refreshing LRU entry via get() prevents its eviction', () => {
    const cache = new StreamCache(60000, 3);

    const track1: Track = { ...baseTrack, id: 't1', streamUri: 'https://stream1.mp3' };
    const track2: Track = { ...baseTrack, id: 't2', streamUri: 'https://stream2.mp3' };
    const track3: Track = { ...baseTrack, id: 't3', streamUri: 'https://stream3.mp3' };
    const track4: Track = { ...baseTrack, id: 't4', streamUri: 'https://stream4.mp3' };

    cache.set(track1, 1);
    cache.set(track2, 2);
    cache.set(track3, 3);

    // Access track1 to make it most recently used
    expect(cache.get('t1')).not.toBeNull();

    // Add track4: track2 should be evicted now because track1 was refreshed
    cache.set(track4, 4);

    expect(cache.get('t1')).not.toBeNull();
    expect(cache.get('t2')).toBeNull();
    expect(cache.get('t3')).not.toBeNull();
    expect(cache.get('t4')).not.toBeNull();
  });

  it('6. rejects preview-only tracks from being cached as full stream', () => {
    const cache = new StreamCache();
    const previewTrack: Track = {
      ...baseTrack,
      playbackType: 'preview',
      previewUrl: 'https://audio-ssl.itunes.apple.com/preview.m4a',
      streamUri: 'https://audio-ssl.itunes.apple.com/preview.m4a'
    };

    const success = cache.set(previewTrack, 1);
    expect(success).toBe(false);
    expect(cache.get(previewTrack.id)).toBeNull();
  });

  it('7. rejects tracks without valid streamUri string', () => {
    const cache = new StreamCache();
    const invalidTrack1 = { ...baseTrack, streamUri: undefined } as any;
    const invalidTrack2 = { ...baseTrack, streamUri: '' } as any;

    expect(cache.set(invalidTrack1, 1)).toBe(false);
    expect(cache.set(invalidTrack2, 1)).toBe(false);
  });

  it('8. rejects out-of-order in-flight resolutions if track was deleted/invalidated', () => {
    const cache = new StreamCache();

    // Controller starts resolving track at requestId 5
    // While resolving, an error or track change invalidates track at generation 6
    cache.delete(baseTrack.id, 6);

    // The in-flight resolution at generation 5 completes late
    const saved = cache.set(baseTrack, 5);
    expect(saved).toBe(false);
    expect(cache.get(baseTrack.id)).toBeNull();

    // A newer resolution at generation 7 should succeed
    const freshSaved = cache.set(baseTrack, 7);
    expect(freshSaved).toBe(true);
    expect(cache.get(baseTrack.id)).not.toBeNull();
  });

  it('9. clear() wipes all entries and rejects stale in-flight resolutions', () => {
    const cache = new StreamCache();
    cache.set(baseTrack, 1);
    expect(cache.size()).toBe(1);

    cache.clear(10);
    expect(cache.size()).toBe(0);
    expect(cache.get(baseTrack.id)).toBeNull();

    // In-flight resolution from generation 9 should be rejected
    const rejected = cache.set(baseTrack, 9);
    expect(rejected).toBe(false);

    // Generation 11 succeeds
    const allowed = cache.set(baseTrack, 11);
    expect(allowed).toBe(true);
  });

  it('10. handles entry inspection and pruneExpired safely', () => {
    vi.useFakeTimers();
    const cache = new StreamCache(5000);
    cache.set(baseTrack, 1);

    const entry = cache.getEntry(baseTrack.id);
    expect(entry).not.toBeNull();
    expect(entry?.generation).toBe(1);

    vi.advanceTimersByTime(6000);
    cache.pruneExpired();

    expect(cache.size()).toBe(0);
    vi.useRealTimers();
  });
});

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

describe('PlaybackController & StreamCache Invalidation Lifecycle Suite', () => {
  let mockAudio: MockAudioElement;

  const trackNow: Track = {
    id: 'jiosaavn:now-playing',
    title: 'Now Playing Song',
    artist: 'Artist Now',
    album: 'Album Now',
    durationMs: 200000,
    provider: 'jiosaavn',
    providerTrackId: 'now-playing'
  };

  const trackNext1: Track = {
    id: 'jiosaavn:next-song-1',
    title: 'Next Song One',
    artist: 'Artist One',
    album: 'Album One',
    durationMs: 180000,
    provider: 'jiosaavn',
    providerTrackId: 'next-song-1'
  };

  const trackNext2: Track = {
    id: 'jiosaavn:next-song-2',
    title: 'Next Song Two',
    artist: 'Artist Two',
    album: 'Album Two',
    durationMs: 210000,
    provider: 'jiosaavn',
    providerTrackId: 'next-song-2'
  };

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

  it('1. start preload, remove that track, then resolve old request -> must not repopulate cache or standby deck', async () => {
    let resolveTrackNext1: (t: Track) => void;
    const preloadPromise = new Promise<Track>((res) => {
      resolveTrackNext1 = res;
    });

    const resolver = vi.fn().mockImplementation((t: Track) => {
      if (t.id === trackNow.id) {
        return Promise.resolve({ ...t, streamUri: 'https://aac.saavncdn.com/now.mp4' });
      }
      if (t.id === trackNext1.id) {
        return preloadPromise;
      }
      return Promise.resolve({ ...t, streamUri: `https://aac.saavncdn.com/${t.id}.mp4` });
    });

    const { PlaybackController } = await import('../services/player/PlaybackController');
    const controller = new PlaybackController([trackNow, trackNext1], 0, resolver);
    await controller.play();

    // Upcoming track1 resolution is now pending in background
    const cache = controller.getStreamCache();

    // User removes trackNext1 from queue
    controller.removeFromQueue(0);

    // Old preload completes late
    resolveTrackNext1!({
      ...trackNext1,
      streamUri: 'https://aac.saavncdn.com/stale-resolved.mp4'
    });
    await new Promise(r => setTimeout(r, 20));

    // Stale resolution must NOT repopulate cache
    expect(cache.get(trackNext1.id)).toBeNull();

    controller.destroy();
  });

  it('2. remove a track, then add it again and resolve freshly -> new result must be accepted', async () => {
    const resolver = vi.fn().mockImplementation((t: Track) => {
      return Promise.resolve({ ...t, streamUri: `https://aac.saavncdn.com/${t.id}.mp4` });
    });

    const { PlaybackController } = await import('../services/player/PlaybackController');
    const controller = new PlaybackController([trackNow, trackNext1], 0, resolver);
    await controller.play();

    const cache = controller.getStreamCache();

    // Remove trackNext1
    controller.removeFromQueue(0);
    expect(cache.get(trackNext1.id)).toBeNull();

    // Re-add trackNext1 to queue
    controller.addToQueue(trackNext1);

    // Wait for fresh preload resolution to finish
    await new Promise(r => setTimeout(r, 20));

    // Fresh resolution must be accepted in cache
    expect(cache.get(trackNext1.id)).not.toBeNull();
    expect(cache.get(trackNext1.id)?.streamUri).toBe('https://aac.saavncdn.com/jiosaavn:next-song-1.mp4');

    controller.destroy();
  });

  it('3. clear queue, add a different upcoming track -> fresh resolution can be cached and preloaded', async () => {
    const resolver = vi.fn().mockImplementation((t: Track) => {
      return Promise.resolve({ ...t, streamUri: `https://aac.saavncdn.com/${t.id}.mp4` });
    });

    const { PlaybackController } = await import('../services/player/PlaybackController');
    const controller = new PlaybackController([trackNow, trackNext1], 0, resolver);
    await controller.play();

    const cache = controller.getStreamCache();

    // Clear queue
    controller.clearQueue();

    // Add different track
    controller.addToQueue(trackNext2);

    await new Promise(r => setTimeout(r, 20));

    // Track 2 must be cached
    expect(cache.get(trackNext2.id)).not.toBeNull();
    expect(cache.get(trackNext2.id)?.streamUri).toBe('https://aac.saavncdn.com/jiosaavn:next-song-2.mp4');

    controller.destroy();
  });

  it('4. clear queue while preload is pending, then resolve -> stale result must be rejected', async () => {
    let resolvePendingPreload: (t: Track) => void;
    const pendingPreloadPromise = new Promise<Track>((res) => {
      resolvePendingPreload = res;
    });

    const resolver = vi.fn().mockImplementation((t: Track) => {
      if (t.id === trackNow.id) {
        return Promise.resolve({ ...t, streamUri: 'https://aac.saavncdn.com/now.mp4' });
      }
      return pendingPreloadPromise;
    });

    const { PlaybackController } = await import('../services/player/PlaybackController');
    const controller = new PlaybackController([trackNow, trackNext1], 0, resolver);
    await controller.play();

    const cache = controller.getStreamCache();

    // Clear queue while preload is pending
    controller.clearQueue();

    // Resolve old preload
    resolvePendingPreload!({
      ...trackNext1,
      streamUri: 'https://aac.saavncdn.com/stale-pending.mp4'
    });
    await new Promise(r => setTimeout(r, 20));

    // Must be rejected
    expect(cache.get(trackNext1.id)).toBeNull();

    controller.destroy();
  });

  it('5. reorder or replace upcoming track while prior preload is pending -> only current queue head may be preloaded', async () => {
    let resolvePreload1: (t: Track) => void;
    const preload1Promise = new Promise<Track>((res) => {
      resolvePreload1 = res;
    });

    const resolver = vi.fn().mockImplementation((t: Track) => {
      if (t.id === trackNow.id) {
        return Promise.resolve({ ...t, streamUri: 'https://aac.saavncdn.com/now.mp4' });
      }
      if (t.id === trackNext1.id) {
        return preload1Promise;
      }
      return Promise.resolve({ ...t, streamUri: `https://aac.saavncdn.com/${t.id}.mp4` });
    });

    const { PlaybackController } = await import('../services/player/PlaybackController');
    const controller = new PlaybackController([trackNow, trackNext1, trackNext2], 0, resolver);
    await controller.play();

    // Preload for trackNext1 is pending. Now reorder queue so trackNext2 is at head (index 0)
    controller.reorderQueue(1, 0);

    // Old preload for trackNext1 completes afterwards
    resolvePreload1!({
      ...trackNext1,
      streamUri: 'https://aac.saavncdn.com/trackNext1.mp4'
    });
    await new Promise(r => setTimeout(r, 20));

    // Standby deck must be for trackNext2, NOT trackNext1
    const audioEngine = (controller as any).audioEngine;
    expect(audioEngine.hasPreloadedTrack('https://aac.saavncdn.com/jiosaavn:next-song-2.mp4')).toBe(true);

    controller.destroy();
  });

  it('6. confirm currently playing track is not invalidated merely because upcoming queue is cleared', async () => {
    const resolver = vi.fn().mockImplementation((t: Track) => {
      return Promise.resolve({ ...t, streamUri: `https://aac.saavncdn.com/${t.id}.mp4` });
    });

    const { PlaybackController } = await import('../services/player/PlaybackController');
    const controller = new PlaybackController([trackNow, trackNext1], 0, resolver);
    await controller.play();

    const cache = controller.getStreamCache();
    expect(cache.get(trackNow.id)).not.toBeNull();

    // Clear upcoming queue
    controller.clearQueue();

    // Currently playing track must STILL be cached!
    expect(cache.get(trackNow.id)).not.toBeNull();
    expect(cache.get(trackNow.id)?.streamUri).toBe('https://aac.saavncdn.com/jiosaavn:now-playing.mp4');

    controller.destroy();
  });
});
