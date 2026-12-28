import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { PlaybackController } from '../services/player/PlaybackController';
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

describe('Phase 8.7 — Part B & D: Stream URL Expiry & Playback Engine Stress Suite', () => {
  let controller: PlaybackController;
  let originalAudio: any;

  const mockTrack1: Track = {
    id: 'track:1',
    title: 'Track One',
    artist: 'Artist One',
    album: 'Album One',
    durationMs: 180000,
    streamUri: 'https://example.com/expired-stream.mp3',
    playbackType: 'full'
  };

  const mockTrack2: Track = {
    id: 'track:2',
    title: 'Track Two',
    artist: 'Artist Two',
    album: 'Album Two',
    durationMs: 210000,
    streamUri: 'https://example.com/stream-2.mp3',
    playbackType: 'full'
  };

  const mockTrack3: Track = {
    id: 'track:3',
    title: 'Track Three',
    artist: 'Artist Three',
    album: 'Album Three',
    durationMs: 150000,
    streamUri: 'https://example.com/stream-3.mp3',
    playbackType: 'full'
  };

  beforeEach(() => {
    originalAudio = globalThis.Audio;
    globalThis.Audio = MockAudioElement as any;
    controller = new PlaybackController([mockTrack1, mockTrack2, mockTrack3], 0);
  });

  afterEach(() => {
    globalThis.Audio = originalAudio;
  });

  // 1. Dynamic resolution before initial playback if stream URL is missing
  it('1. resolves missing stream URI before initial playback begins', async () => {
    const trackWithoutUrl: Track = {
      id: 'track:no-url',
      title: 'Pending Resolution Song',
      artist: 'Band',
      album: 'Album',
      durationMs: 200000
    };

    const resolver = vi.fn().mockResolvedValue({
      ...trackWithoutUrl,
      streamUri: 'https://cdn.example.com/freshly-resolved.mp3',
      playbackType: 'full'
    });

    controller.setTrackResolver(resolver);
    await controller.playTrack(trackWithoutUrl);

    expect(resolver).toHaveBeenCalledWith(trackWithoutUrl);
    expect(controller.getState().currentTrack?.streamUri).toBe('https://cdn.example.com/freshly-resolved.mp3');
    expect(controller.getState().status).toBe('playing');
  });

  // 2. Stream recovery on audio error while playing (JioSaavn)
  it('2. recovers seamlessly when stream URL fails or expires during playback', async () => {
    const expiredTrack: Track = {
      id: 'jiosaavn:expired',
      provider: 'jiosaavn',
      title: 'Expiring Song',
      artist: 'Band',
      album: 'Album',
      durationMs: 180000,
      streamUri: 'https://cdn.example.com/expired-token.mp3',
      playbackType: 'full'
    };

    const resolver = vi.fn().mockResolvedValue({
      ...expiredTrack,
      streamUri: 'https://cdn.example.com/fresh-token-url.mp3',
      playbackType: 'full'
    });

    controller.setRecoveryResolver(resolver);
    await controller.playTrack(expiredTrack);

    // Simulate playback progressed to 45 seconds
    (controller as any).state.currentPositionMs = 45000;

    // Simulate browser media element firing an error (e.g. token expired, HTTP 403)
    await (controller as any).handleError('Audio format or stream URL is not supported by this browser');

    // Resolver was called to refresh stream
    expect(resolver).toHaveBeenCalled();
    // Track stream URI was updated to the fresh token
    expect(controller.getState().currentTrack?.streamUri).toBe('https://cdn.example.com/fresh-token-url.mp3');
  });

  // 3. Bounded retries: does not enter infinite loop if refreshed stream also fails
  it('3. bounds retries to avoid infinite loops on permanently broken streams', async () => {
    const brokenTrack: Track = {
      id: 'jiosaavn:dead',
      provider: 'jiosaavn',
      title: 'Permanently Broken Stream',
      artist: 'Band',
      album: 'Album',
      durationMs: 180000,
      streamUri: 'https://cdn.example.com/dead.mp3'
    };

    const resolver = vi.fn().mockResolvedValue({
      ...brokenTrack,
      streamUri: 'https://cdn.example.com/still-dead.mp3'
    });

    controller.setRecoveryResolver(resolver);
    await controller.playTrack(brokenTrack);

    // First error: attempts recovery
    await (controller as any).handleError('Media error');
    expect(resolver).toHaveBeenCalledTimes(1);

    // Second consecutive error on the same track: must NOT retry again
    await (controller as any).handleError('Media error again');
    expect(resolver).toHaveBeenCalledTimes(1);
    expect(controller.getState().status).toBe('error');
    expect(controller.getState().error).toBe('Media error again');
  });

  // 4. Preserves queue integrity and current playback when removing track
  it('4. preserves current playback when current track or queue items are modified', async () => {
    await controller.playTrack(mockTrack1, [mockTrack1, mockTrack2, mockTrack3]);
    expect(controller.getState().currentTrack?.id).toBe(mockTrack1.id);
    expect(controller.getQueue().length).toBe(2);

    // Remove first upcoming track from queue
    controller.removeFromQueue(0);
    expect(controller.getQueue().length).toBe(1);
    expect(controller.getQueue()[0].id).toBe(mockTrack3.id);
    // Current playing track is intact
    expect(controller.getState().currentTrack?.id).toBe(mockTrack1.id);
  });

  // 5. Clearing queue during active playback
  it('5. clearing the queue leaves the currently playing track active with an empty upcoming list', async () => {
    await controller.playTrack(mockTrack1, [mockTrack1, mockTrack2, mockTrack3]);
    expect(controller.getQueue().length).toBe(2);

    controller.clearQueue();
    expect(controller.getQueue().length).toBe(0);
    expect(controller.getState().currentTrack?.id).toBe(mockTrack1.id);
    expect(controller.getState().status).toBe('playing');
  });

  // 6. Rapid next/previous race condition protection
  it('6. ignores stale asynchronous resolutions when user rapidly skips tracks', async () => {
    let resolveTrack1: (t: Track) => void;
    const p1 = new Promise<Track>((res) => { resolveTrack1 = res; });

    const resolver = vi.fn().mockImplementation(async (track: Track) => {
      if (track.id === 'track:slow') {
        return p1;
      }
      return track;
    });

    controller.setTrackResolver(resolver);

    const slowTrack: Track = { id: 'track:slow', title: 'Slow', artist: 'Band', album: 'Album', durationMs: 180000 };
    const fastTrack: Track = { id: 'track:fast', title: 'Fast', artist: 'Band', album: 'Album', durationMs: 180000, streamUri: 'https://fast.mp3' };

    // User starts slow track, then immediately skips to fast track
    const slowPromise = controller.playTrack(slowTrack);
    const fastPromise = controller.playTrack(fastTrack);

    await fastPromise;
    expect(controller.getState().currentTrack?.id).toBe('track:fast');

    // Now slow track finishes resolving in background
    resolveTrack1!({ ...slowTrack, streamUri: 'https://slow.mp3' });
    await slowPromise;

    // Fast track MUST remain the active track (stale resolution discarded)
    expect(controller.getState().currentTrack?.id).toBe('track:fast');
  });

  // 7. Repeat Mode Transitions
  it('7. repeat mode cycles and governs track loop behavior cleanly', async () => {
    await controller.playTrack(mockTrack1, [mockTrack1]);

    // Repeat mode 'off': cycle transitions
    controller.cycleRepeatMode(); // off -> all
    expect(controller.getState().repeatMode).toBe('all');
    controller.cycleRepeatMode(); // all -> one
    expect(controller.getState().repeatMode).toBe('one');
    controller.cycleRepeatMode(); // one -> off
    expect(controller.getState().repeatMode).toBe('off');
  });

  // 8. Shuffle Toggle Restores Queue Order
  it('8. toggling shuffle randomizes upcoming queue and toggling off restores original sequence', async () => {
    const list = [mockTrack1, mockTrack2, mockTrack3];
    await controller.playTrack(mockTrack1, list);

    const initialUpcomingIds = controller.getQueue().map(t => t.id);
    expect(initialUpcomingIds).toEqual(['track:2', 'track:3']);

    controller.toggleShuffle();
    expect(controller.getState().shuffle).toBe(true);

    controller.toggleShuffle();
    expect(controller.getState().shuffle).toBe(false);
    expect(controller.getQueue().map(t => t.id)).toEqual(initialUpcomingIds);
  });
});
