import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { PlaybackController } from '../services/player/PlaybackController';
import { Track } from '../types';

describe('PlaybackLifecycle & Reliability', () => {
  let controller: PlaybackController;
  let docListeners: Record<string, EventListener[]> = {};

  const trackA: Track = {
    id: 'track:A',
    title: 'Song Alpha',
    artist: 'Artist One',
    album: 'Album A',
    durationMs: 200000,
    streamUri: 'https://example.com/streamA.mp3'
  };

  const trackB: Track = {
    id: 'track:B',
    title: 'Song Beta',
    artist: 'Artist Two',
    album: 'Album B',
    durationMs: 250000,
    streamUri: 'https://example.com/streamB.mp3'
  };

  beforeEach(() => {
    vi.restoreAllMocks();
    docListeners = {};

    // Mock document for Node environment
    (globalThis as any).document = {
      visibilityState: 'visible',
      addEventListener: (type: string, listener: EventListener) => {
        if (!docListeners[type]) docListeners[type] = [];
        docListeners[type].push(listener);
      },
      removeEventListener: (type: string, listener: EventListener) => {
        if (!docListeners[type]) return;
        docListeners[type] = docListeners[type].filter(l => l !== listener);
      },
      dispatchEvent: (e: any) => {
        const list = docListeners[e.type] || [];
        list.forEach(fn => fn(e));
        return true;
      }
    };

    controller = new PlaybackController([trackA, trackB], 0);
  });

  afterEach(() => {
    controller.destroy();
    delete (globalThis as any).document;
  });

  it('prevents stale async load from overwriting state during rapid track switching', async () => {
    const audioEngine = (controller as any).audioEngine;

    // Simulate slow network on track A
    let resolveTrackA: any;
    const slowLoadPromise = new Promise<void>((resolve) => {
      resolveTrackA = resolve;
    });

    vi.spyOn(audioEngine, 'load').mockImplementation(async (...args: any[]) => {
      const url = args[0] as string;
      if (url && url.includes('streamA')) {
        await slowLoadPromise;
      }
    });

    // Start playing track A (slow)
    const playA = controller.playTrack(trackA);

    // Rapidly switch to track B (fast)
    const playB = controller.playTrack(trackB);

    // Track B completes
    await playB;
    expect(controller.getState().currentTrack?.id).toBe('track:B');

    // Track A finishes afterwards
    resolveTrackA();
    await playA;

    // Controller must remain on track B and not regress to track A!
    expect(controller.getState().currentTrack?.id).toBe('track:B');
  });

  it('reactivates audio context when document becomes visible during active playback', () => {
    const audioEngine = (controller as any).audioEngine;
    const ensureSpy = vi.spyOn(audioEngine, 'ensureAudioContextActive').mockImplementation(() => {});

    // Set playing state
    vi.spyOn(controller, 'getState').mockReturnValue({
      ...controller.getState(),
      isPlaying: true
    });

    (globalThis as any).document.visibilityState = 'visible';

    // Trigger visibilitychange event
    (globalThis as any).document.dispatchEvent({ type: 'visibilitychange' });

    expect(ensureSpy).toHaveBeenCalled();
  });

  it('cleans up event listeners and audio engine resources on destroy()', () => {
    const audioEngine = (controller as any).audioEngine;
    const destroySpy = vi.spyOn(audioEngine, 'destroy');

    controller.destroy();

    expect(destroySpy).toHaveBeenCalled();
    // Verify visibilitychange listener was removed
    expect(docListeners['visibilitychange']?.length || 0).toBe(0);
  });

  it('preloads upcoming track N+1 without fading volume or inserting artificial gaps', async () => {
    const audioEngine = (controller as any).audioEngine;
    const preloadSpy = vi.spyOn(audioEngine, 'preloadTrack').mockImplementation(() => {});
    const fadeSpy = vi.spyOn(audioEngine, 'fadeVolume');
    const loadSpy = vi.spyOn(audioEngine, 'load').mockResolvedValue(undefined);

    // Simulate playback of track A approaching end (remaining 8000ms <= 10000ms)
    (controller as any).handleDurationChange(200000);
    (controller as any).handleTimeUpdate(192000);

    // Preload should be invoked for track B
    expect(preloadSpy).toHaveBeenCalledWith('https://example.com/streamB.mp3');

    // Crossfade/fadeVolume MUST NOT be invoked (genuine gapless, non-overlapping)
    expect(fadeSpy).not.toHaveBeenCalled();

    // Trigger track end
    await (controller as any).handleEnded();

    // Handoff to track B must execute load immediately
    expect(loadSpy).toHaveBeenCalledWith('https://example.com/streamB.mp3', true);
    expect(controller.getState().currentTrack?.id).toBe('track:B');
  });

  it('initializes with null currentTrack on fresh launch without saved session', () => {
    const freshController = new PlaybackController([]);
    expect(freshController.getState().currentTrack).toBeNull();
    freshController.destroy();
  });

  it('recovery cannot interfere with a subsequent track', async () => {
    const jioA: Track = {
      id: 'jiosaavn:A',
      provider: 'jiosaavn',
      providerTrackId: 'A',
      title: 'Song Alpha',
      artist: 'Artist One',
      album: 'Album A',
      durationMs: 200000,
      streamUri: 'https://example.com/streamA.mp3'
    };
    const jioB: Track = {
      id: 'jiosaavn:B',
      provider: 'jiosaavn',
      providerTrackId: 'B',
      title: 'Song Beta',
      artist: 'Artist Two',
      album: 'Album B',
      durationMs: 250000,
      streamUri: 'https://example.com/streamB.mp3'
    };

    let resolveRecovery: (t: Track) => void;
    const recoveryPromise = new Promise<Track>((res) => { resolveRecovery = res; });
    const mockResolver = vi.fn().mockReturnValue(recoveryPromise);
    controller.setRecoveryResolver(mockResolver);

    await controller.playTrack(jioA);
    const errorPromise = (controller as any).handleError('Audio format or stream URL is not supported by this browser');

    // User switches to track B before recovery resolves
    await controller.playTrack(jioB);
    expect(controller.getState().currentTrack?.id).toBe('jiosaavn:B');

    // Late recovery resolves for track A
    resolveRecovery!({
      ...jioA,
      streamUri: 'https://example.com/fresh-A.mp3'
    });
    await errorPromise;

    // Track B must remain playing, track A recovery ignored
    expect(controller.getState().currentTrack?.id).toBe('jiosaavn:B');
  });

  it('queue and controller state remain synchronized after recovery', async () => {
    const jioA: Track = {
      id: 'jiosaavn:A',
      provider: 'jiosaavn',
      providerTrackId: 'A',
      title: 'Song Alpha',
      artist: 'Artist One',
      album: 'Album A',
      durationMs: 200000,
      streamUri: 'https://example.com/streamA.mp3'
    };
    const refreshedA = {
      ...jioA,
      streamUri: 'https://example.com/refreshedA.mp3'
    };
    controller.setRecoveryResolver(vi.fn().mockResolvedValue(refreshedA));

    await controller.playTrack(jioA, [jioA, trackB]);
    await (controller as any).handleError('Audio format or stream URL is not supported by this browser');

    // Both controller state and QueueManager must be updated to refreshed stream
    expect(controller.getState().currentTrack?.streamUri).toBe('https://example.com/refreshedA.mp3');
    expect((controller as any).queueManager.getCurrentTrack()?.streamUri).toBe('https://example.com/refreshedA.mp3');
  });

  it('background preload results cannot overwrite a newer selection', async () => {
    const audioEngine = (controller as any).audioEngine;
    const preloadSpy = vi.spyOn(audioEngine, 'preloadTrack');

    let resolvePreloadTrackB: (t: Track) => void;
    const slowPreloadPromise = new Promise<Track>((res) => { resolvePreloadTrackB = res; });

    const slowResolver = vi.fn().mockImplementation((track: Track) => {
      if (track.id === 'track:B') return slowPreloadPromise;
      return Promise.resolve(track);
    });

    const trackC: Track = {
      id: 'track:C',
      title: 'Song Gamma',
      artist: 'Artist Three',
      album: 'Album C',
      durationMs: 180000,
      streamUri: 'https://example.com/streamC.mp3'
    };

    controller.setTrackResolver(slowResolver);

    // Track B without streamUri so preload triggers slowResolver
    const trackBNoStream = { ...trackB };
    delete trackBNoStream.streamUri;

    await controller.playTrack(trackA, [trackA, trackBNoStream, trackC]);

    // Fast-forward user actions: user skips to Track C before Track B finishes preloading
    await controller.playTrack(trackC, [trackC]);
    preloadSpy.mockClear();

    // Now slow preload for track B resolves in background
    resolvePreloadTrackB!({ ...trackBNoStream, streamUri: 'https://example.com/resolvedB.mp3' });
    await new Promise(r => setTimeout(r, 10));

    // Must NOT have preloaded the stale track B stream
    expect(preloadSpy).not.toHaveBeenCalledWith('https://example.com/resolvedB.mp3');
  });
});
